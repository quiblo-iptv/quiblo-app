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

import dev.quiblo.core.common.SCRIPT_MASK_UNKNOWN
import dev.quiblo.core.common.scriptMask
import dev.quiblo.core.database.TransactionRunner
import dev.quiblo.core.database.dao.ChannelDao
import dev.quiblo.source.tmdb.titleIdentity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Fills in the cleaned identity and script mask of rows written before schema 19.
 *
 * `MIGRATION_18_19` adds the three columns and reads nothing, because a migration runs on the
 * first access to the database with every screen waiting behind it. This runs on the splash
 * screen before browse screens open, committing each batch in a single transaction so sixty-seven
 * thousand rows finish in a few seconds instead of tens of thousands of individual disk syncs
 * contending with live queries.
 *
 * **Nothing depends on it having finished.** A row still carrying [SCRIPT_MASK_UNKNOWN] is
 * filtered in Kotlin by exactly the code that filtered every row before this column existed, so a
 * catalogue halfway through hides what it always hid. That is the whole reason "unknown" is a
 * third value rather than an empty mask: the alternative is a window in which a hidden writing
 * system quietly stops hiding, and the release before this one was spent fixing precisely that.
 *
 * **Run once per launch and then not at all.** After the first pass the query that finds work
 * returns nothing, which costs one indexed count. A fresh install never has work here: rows
 * written by `Channel.toEntity` arrive with their identity already computed.
 */
class CatalogueIdentityBackfill(
    private val channelDao: ChannelDao,
    /**
     * Where the cleaning happens.
     *
     * `Default` and not `IO`: this is eight regex passes and a codepoint walk per row, which is
     * processor work interleaved with short database writes. Putting it on the IO pool would
     * occupy threads sized for blocking with something that never blocks.
     */
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val transactions: TransactionRunner = TransactionRunner.Direct,
) {

    /**
     * Fills every waiting row, a batch at a time, and returns how many it wrote.
     *
     * Each batch is computed in memory and committed in one transaction — one fsync and one
     * Room invalidation per [BATCH_SIZE] rows instead of one per row.
     */
    suspend fun run(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Int = withContext(dispatcher) {
        var batch = channelDao.titlesWithoutIdentity(SCRIPT_MASK_UNKNOWN, BATCH_SIZE)
        if (batch.isEmpty()) return@withContext 0

        val total = channelDao.countWithoutIdentity(SCRIPT_MASK_UNKNOWN).coerceAtLeast(batch.size)
        var written = 0
        onProgress(0, total)

        while (batch.isNotEmpty()) {
            val updates = batch.map { row ->
                currentCoroutineContext().ensureActive()
                val identity = row.name.titleIdentity()
                IdentityUpdate(
                    id = row.id,
                    searchTitle = identity.searchTitle,
                    identityYear = identity.year,
                    scriptMask = row.name.scriptMask(),
                )
            }
            transactions.inTransaction {
                updates.forEach { update ->
                    channelDao.setIdentity(
                        id = update.id,
                        searchTitle = update.searchTitle,
                        identityYear = update.identityYear,
                        scriptMask = update.scriptMask,
                    )
                }
            }
            written += updates.size
            onProgress(written.coerceAtMost(total), total)
            batch = channelDao.titlesWithoutIdentity(SCRIPT_MASK_UNKNOWN, BATCH_SIZE)
        }
        written
    }

    /** Whether anything is still waiting. Used by tests and by nothing on a hot path. */
    suspend fun remaining(): Int = channelDao.countWithoutIdentity(SCRIPT_MASK_UNKNOWN)

    private data class IdentityUpdate(
        val id: Long,
        val searchTitle: String,
        val identityYear: Int,
        val scriptMask: Int,
    )

    private companion object {
        /**
         * How many rows are cleaned between cancellation checks and database transactions.
         *
         * Five hundred is a few milliseconds of work and a few hundred kilobytes of strings —
         * small enough that cancelling is prompt and that nothing here ever holds a catalogue in
         * memory, large enough that transaction overhead vanishes.
         */
        const val BATCH_SIZE = 500
    }
}
