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

package dev.quiblo.core.common

import java.time.Year

/**
 * The year a title came out, when its provider wrote it, or null.
 *
 * **Not every year in a title is that one** (`BUG-082`). `Blade Runner 2049`, `1917` and `2001: A Space
 * Odyssey` carry a year that is part of the name, and reading it as a date asked the film database for
 * a film of 2049, and took the name off the screen. Three things tell the two apart:
 *
 * - A bracket that opens with a year is the date, whatever else the title holds: `1917 (2019)`.
 * - Otherwise it is the last year written, and something of the title comes before it.
 * - It has happened, or is about to.
 *
 * `Wonder Woman 1984` still reads as a film of 1984. Nothing in it says otherwise.
 */
fun String.releaseYear(currentYear: Int = Year.now().value): Int? =
    bracketedYear(currentYear) ?: bareYear(currentYear)?.value?.toInt()

/**
 * This title without its bracketed groups and without its release year.
 *
 * A bare year goes only when no bracket gives one: in `Wonder Woman 1984 (2020)` the other is the name.
 */
internal fun String.withoutReleaseYear(currentYear: Int = Year.now().value): String {
    val body = replace(ANY_BRACKETED, " ")
    val bare = if (bracketedYear(currentYear) == null) body.bareYear(currentYear) else null
    return if (bare == null) body else body.removeRange(bare.range)
}

private fun String.bracketedYear(currentYear: Int): Int? =
    BRACKETED_YEAR.findAll(this).map { it.groupValues[1].toInt() }.lastOrNull { it <= currentYear + 1 }

private fun String.bareYear(currentYear: Int): MatchResult? = YEAR.findAll(this).lastOrNull { year ->
    year.value.toInt() <= currentYear + 1 && startsBefore(year)
}

/** Whether anything of the title comes before [year]: a word, and not only the language it is in. */
private fun String.startsBefore(year: MatchResult): Boolean {
    val upToYear = substring(0, year.range.last + 1).replace(ANY_BRACKETED, " ").withoutLanguageTag()
    return !upToYear.trimStart { !it.isLetterOrDigit() }.startsWith(year.value)
}

/** Any bracketed group anywhere in the string. */
internal val ANY_BRACKETED = Regex("""[\[({][^\[\](){}]*[])}]""")

/** A group that opens with a year: `(2014)`, `[2014 HD]`, and `(2008-2013)` for its first. */
private val BRACKETED_YEAR = Regex("""[\[({]\s*(19\d{2}|20\d{2})\b[^\[\](){}]*[])}]""")

private val YEAR = Regex("""\b(19\d{2}|20\d{2})\b""")
