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

import dev.quiblo.core.model.MediaKind
import kotlin.math.ln

/**
 * Everything that could be suggested, turned round: from a word or a genre to the titles that have it.
 *
 * [Recommender] used to hold each watched title against all sixty thousand others, one set of words against
 * another. Nearly all of them share nothing. Asked this way round, the ones that do are all that is looked at, and
 * the answer is the same.
 *
 * Built once and read by every question after it, from any thread. What a description says is kept only here, as
 * the numbers of the titles that say it: the words themselves, title by title, are most of what a catalogue weighs.
 */
class CandidatePool(titles: Sequence<CandidateTitle>) {

    /** By their number. Without their keywords, which are in [saying]. */
    val candidates: List<CandidateTitle>

    private val byWord: Map<String, IntArray>
    private val byGenre: Map<String, IntArray>
    private val byTitle: Map<Pair<MediaKind, String>, IntArray>

    /** Only those that nothing describes: the rest are never matched by where they are filed. */
    private val undescribedByShelf: Map<Pair<MediaKind, String>, IntArray>

    init {
        val words = Numbers<String>()
        val genres = Numbers<String>()
        val names = Numbers<Pair<MediaKind, String>>()
        val shelves = Numbers<Pair<MediaKind, String>>()
        candidates = titles.mapIndexedTo(ArrayList()) { number, title ->
            title.facts.keywords.forEach { words.add(it, number) }
            title.facts.sharedGenres.forEach { genres.add(it, number) }
            names.add(title.kind to title.key.name, number)
            if (title.facts.genres.isEmpty() && !title.category.isNullOrBlank()) {
                shelves.add(title.kind to title.category, number)
            }
            val slim = title.copy(facts = title.facts.copy(keywords = emptySet()))
            // Worked out here, by one thread, because both are remembered by the title and neither is guarded.
            slim.facts.sharedGenres
            slim.facts.form(slim.kind)
            slim
        }
        byWord = words.done()
        byGenre = genres.done()
        byTitle = names.done()
        undescribedByShelf = shelves.done()
    }

    val size: Int get() = candidates.size

    /** The titles whose description has [word] in it. */
    internal fun saying(word: String): IntArray = byWord[word] ?: NONE

    /**
     * What sharing [word] is worth: how rare it is, as inverse document frequency.
     *
     * "the", "story" and "life" are shared by half a catalogue and say nothing; "pirate", "assassin" and "ninja"
     * are shared by a handful and say almost everything. It is the difference between One Piece answering with
     * another pirate story and answering with any adventure. Counted over the catalogue in front of us rather
     * than taken from a list, so it describes *this* provider.
     */
    internal fun rarityOf(word: String): Double {
        val count = saying(word).size
        return if (count == 0) 0.0 else ln(size.toDouble() / count)
    }

    /** The titles of [genre], as [TitleFacts.sharedGenres] spells it. */
    internal fun about(genre: String): IntArray = byGenre[genre] ?: NONE

    internal fun undescribedOn(kind: MediaKind, category: String?): IntArray =
        category?.let { undescribedByShelf[kind to it] } ?: NONE

    /** Every listing that may be the same work as [key]: another quality of it, or the same name without a year. */
    internal fun copiesOf(key: TitleKey): List<Int> =
        byTitle[key.kind to key.name]?.filter { candidates[it].key.mayBe(key) }.orEmpty()

    /** Where the provider files the title that goes by [name], or null when it is not listed. */
    internal fun shelfOf(kind: MediaKind, name: String): String? =
        byTitle[kind to name]?.firstOrNull()?.let { candidates[it].category }

    /** Lists of numbers that grow, without a box for each number. */
    private class Numbers<K : Any> {
        private val lists = HashMap<K, Growing>()

        fun add(key: K, number: Int) = lists.getOrPut(key) { Growing() }.add(number)

        fun done(): Map<K, IntArray> = lists.mapValuesTo(HashMap(lists.size * 2)) { (_, list) -> list.done() }
    }

    private class Growing {
        private var numbers = IntArray(FIRST_ROOM)
        private var size = 0

        fun add(number: Int) {
            if (size == numbers.size) numbers = numbers.copyOf(size * 2)
            numbers[size++] = number
        }

        fun done(): IntArray = numbers.copyOf(size)
    }

    private companion object {
        val NONE = IntArray(0)
        const val FIRST_ROOM = 2
    }
}
