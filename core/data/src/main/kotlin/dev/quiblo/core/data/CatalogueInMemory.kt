/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package dev.quiblo.core.data

import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.core.database.dao.ChannelTitle
import dev.quiblo.core.database.dao.TitleMetadataDao
import dev.quiblo.core.model.Category
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.lang.ref.SoftReference

/**
 * The films and series of the playlist that is open, and what is known of each, held in memory.
 *
 * Suggestions and Pick for me used to read all of it out of the database for every question, descriptions included:
 * seconds of a television's processor for each hand of cards, and again every time Home was come back to. It is
 * read once now, and again only when something in it has changed.
 *
 * Read on a scope of its own, so that leaving the screen that asked first does not throw half the work away, and
 * once however many ask at the same time. Held softly: a box with no room left takes it back before anything fails,
 * and it is read again the next time somebody asks.
 */
class CatalogueInMemory(
    private val channelDao: ChannelDao,
    private val titleMetadataDao: TitleMetadataDao,
    private val profiles: ProfileRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {

    /** Whose catalogue: the playlist, less what this viewer has hidden of it. */
    private data class Whose(val sourceId: Long, val hidden: List<String>)

    private data class Question(val whose: Whose, val newestId: Long, val described: Int)

    private class Held(val of: Question, val pool: CandidatePool)

    private val lock = Mutex()

    @Volatile
    private var reading: Pair<Question, Deferred<Held?>>? = null

    @Volatile
    private var held = SoftReference<Held>(null)

    /** All of it, waiting for it to be read if it has to be. Null when nothing in it has been described yet. */
    suspend fun pool(sourceId: Long): CandidatePool? {
        val asked = question(sourceId)
        val now = heldFor(asked)
        if (now == null || now.of.newestId != asked.newestId) return read(asked).await()?.pool
        if (now.isBehind(asked)) read(asked)
        return now.pool
    }

    /**
     * What is in memory already, for a screen that would rather begin without it than wait.
     *
     * Null when nothing is. Either way it is being read by the time this returns, if it needs to be.
     */
    suspend fun poolIfHeld(sourceId: Long): CandidatePool? {
        val asked = question(sourceId)
        val now = heldFor(asked)
        if (now == null || now.isBehind(asked)) read(asked)
        return now?.pool
    }

    private fun heldFor(asked: Question): Held? = held.get()?.takeIf { it.of.whose == asked.whose }

    /** Three questions an index answers, whatever the size of the catalogue. */
    private suspend fun question(sourceId: Long) = Question(
        whose = Whose(sourceId, channelDao.hiddenCategories(profiles.activeProfileId)),
        newestId = channelDao.newestId(sourceId) ?: 0L,
        described = titleMetadataDao.count(),
    )

    /**
     * Titles have arrived, or enough has been found out about them since. Descriptions come in one at a time while
     * the catalogue is being looked up, and a few more are not worth reading everything again for.
     */
    private fun Held.isBehind(asked: Question): Boolean =
        of.newestId != asked.newestId ||
            asked.described - of.described > maxOf(of.described / WORTH_A_TENTH, WORTH_READING_AGAIN)

    private suspend fun read(asked: Question): Deferred<Held?> = lock.withLock {
        reading?.takeIf { (question, work) -> question == asked && work.isActive }?.second
            ?: scope.async { readAll(asked).also(::keep) }.also { work ->
                reading = asked to work
                // Finished work holds on to what it found.
                work.invokeOnCompletion { reading = reading?.takeIf { (_, latest) -> latest !== work } }
            }
    }

    private fun keep(found: Held?) {
        if (found != null) held = SoftReference(found)
    }

    private suspend fun readAll(asked: Question): Held? {
        val rows = titleMetadataDao.allFactRows()
        if (rows.isEmpty()) return null
        val titles = channelDao.titlesForMetadata(
            sourceId = asked.whose.sourceId,
            includeHidden = false,
            profileId = profiles.activeProfileId,
        )
        val facts = KnownFacts(rows)
        // One of each film, and not one for every quality it is listed in.
        val seen = HashSet<TitleKey>(titles.size)
        return Held(asked, CandidatePool(titles.asSequence().mapNotNull { it.toCandidateOrNull(facts, seen) }))
    }

    private fun ChannelTitle.toCandidateOrNull(facts: KnownFacts, seen: MutableSet<TitleKey>): CandidateTitle? {
        val kind = kind.toMediaKindOrNull() ?: return null
        val key = key(kind)
        if (!seen.add(key)) return null
        return CandidateTitle(
            channelId = id,
            kind = kind,
            title = key.name,
            facts = facts.of(key),
            year = key.year,
            // A playlist that files nothing anywhere has one shelf, and being on it says nothing.
            category = groupTitle.takeIf { it.isNotBlank() && it != Category.UNGROUPED_TITLE },
            scriptMask = scriptMask,
        )
    }

    private companion object {
        const val WORTH_A_TENTH = 10
        const val WORTH_READING_AGAIN = 200
    }
}
