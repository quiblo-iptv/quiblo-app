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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/** How a day is written: short while it can only mean one day, and with its year when it cannot. */
class WatchedDatesTest {

    private val newYearsDay = LocalDate.of(2027, 1, 1)

    @Test
    fun `last week needs no year, even across New Year`() {
        assertEquals("28 December", day("2026-12-28T12:00:00Z"))
        assertEquals("December", monthLabel(YearMonth.of(2026, 12), newYearsDay))
    }

    @Test
    fun `the same month a year ago does`() {
        assertEquals("28 January 2026", day("2026-01-28T12:00:00Z"))
        assertEquals("January 2026", monthLabel(YearMonth.of(2026, 1), newYearsDay))
        assertEquals("28 February", day("2026-02-28T12:00:00Z"))
    }

    /** The caller has a word for it: the line says "Watched today", and a tile says "Today". */
    @Test
    fun `today has no date, and it is today where the viewer is`() {
        assertNull(day("2027-01-01T23:00:00Z"))
        assertEquals("2 January", day("2027-01-01T23:00:00Z", zone = ZoneId.of("Africa/Cairo")))
    }

    private fun day(at: String, zone: ZoneId = ZoneOffset.UTC) =
        dayLabel(Instant.parse(at).toEpochMilli(), newYearsDay, zone)
}
