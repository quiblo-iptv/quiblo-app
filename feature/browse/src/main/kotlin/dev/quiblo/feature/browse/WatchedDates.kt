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

package dev.quiblo.feature.browse

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The page's own line about a title somebody has seen: "Watched today", "Watched 28 December". */
@Composable
fun watchedLine(atEpochMillis: Long): String =
    dayOf(atEpochMillis)?.let { stringResource(R.string.watched_on, it) } ?: stringResource(R.string.watched_today)

/** What the same thing says under a tile, where the list has already said that it is about what was watched. */
@Composable
fun watchedNote(atEpochMillis: Long): String = dayOf(atEpochMillis) ?: stringResource(R.string.watched_note_today)

/** What a group of My List is headed with. */
@Composable
fun MyListHeading.label(): String = when (this) {
    is MyListHeading.OfKind -> stringResource(kind.labelRes)
    is MyListHeading.InMonth -> monthLabel(month, LocalDate.now())
}

private fun dayOf(atEpochMillis: Long): String? = dayLabel(atEpochMillis, LocalDate.now(), ZoneId.systemDefault())

/** The day, or null for today, which has a word of its own. */
internal fun dayLabel(atEpochMillis: Long, today: LocalDate, zone: ZoneId): String? {
    val day = Instant.ofEpochMilli(atEpochMillis).atZone(zone).toLocalDate()
    return when {
        day == today -> null
        YearMonth.from(day).isPlainFrom(today) -> DAY.format(day)
        else -> DAY_AND_YEAR.format(day)
    }
}

internal fun monthLabel(month: YearMonth, today: LocalDate): String =
    (if (month.isPlainFrom(today)) MONTH else MONTH_AND_YEAR).format(month)

/** Whether a month's name can only mean this one. In January, last December needs no year. */
private fun YearMonth.isPlainFrom(today: LocalDate): Boolean =
    this >= YearMonth.from(today).minusMonths(MONTHS_WITH_ONE_MEANING)

private const val MONTHS_WITH_ONE_MEANING = 11L

/** English, as every word beside them is. The device's own language would put one foreign word in each line. */
private val DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
private val DAY_AND_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
private val MONTH = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
private val MONTH_AND_YEAR = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
