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
import dev.quiblo.source.tmdb.NO_YEAR
import dev.quiblo.source.tmdb.titleIdentity

/**
 * Which film or series a listing is, whatever the provider called it and wherever it is filed.
 *
 * The cleaned name, the year and the kind: what the merged catalogue groups on and the metadata cache is keyed
 * by. A name that cleans away to nothing goes by itself, as an opinion does (`BUG-081`), so that one Arabic
 * film is not every Arabic film.
 */
data class TitleKey(val kind: MediaKind, val name: String, val year: Int = NO_YEAR) {

    /**
     * Whether the two may be one work.
     *
     * Looser than equality in one place: a year that nobody wrote matches any. That is the safe direction for
     * the one question asked with it, which is what **not** to suggest. `Dune` with no year may be the film the
     * viewer saw in 1984, and offering it again is the mistake. Two years that differ are two films.
     */
    fun mayBe(other: TitleKey): Boolean =
        kind == other.kind && name == other.name &&
            (year == other.year || year == NO_YEAR || other.year == NO_YEAR)
}

/** Titles that have been answered for, to ask "is it one of these?" of sixty thousand others. */
class SettledTitles(keys: Collection<TitleKey>) {

    private val byName = keys.groupBy { it.kind to it.name }

    operator fun contains(key: TitleKey): Boolean = byName[key.kind to key.name]?.any { it.mayBe(key) } == true
}

/** The key of a provider's own title. */
fun titleKeyOf(kind: MediaKind, title: String): TitleKey {
    val identity = title.titleIdentity()
    return TitleKey(kind, identity.searchTitle.ifBlank { title.nameItself() }, identity.year)
}

/** What a title is called when cleaning leaves nothing of it: a name written outside Latin. */
internal fun String.nameItself(): String = trim().lowercase()
