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

package dev.quiblo.player.navigation

import dev.quiblo.core.model.AppTab
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The phone's bottom bar: which tabs it has, in what order, and which can be switched off.
 *
 * The same guard as the television's `TvTabOrderTest`, for the same reason: the shell routes on
 * these entries and falls back to the first one, so a tab inserted in the wrong place repoints
 * where the app opens and where a hidden tab sends the viewer.
 */
class TopLevelDestinationTest {

    @Test
    fun `the bar reads home, live, movies, series, favourites, sources`() {
        assertEquals(
            listOf(
                TopLevelDestination.HOME,
                TopLevelDestination.LIVE,
                TopLevelDestination.VOD,
                TopLevelDestination.SERIES,
                TopLevelDestination.FAVORITES,
                TopLevelDestination.SOURCES,
            ),
            TopLevelDestination.entries,
        )
    }

    @Test
    fun `home is first, and it is where the app opens`() {
        assertEquals(TopLevelDestination.HOME, TopLevelDestination.visible(emptySet()).first())
        assertEquals(HomeRoute, TopLevelDestination.HOME.route)
    }

    @Test
    fun `home cannot be switched off, any more than sources can`() {
        assertNull(TopLevelDestination.HOME.tab)
        assertNull(TopLevelDestination.SOURCES.tab)
    }

    /**
     * The shell sends a viewer standing on a hidden tab to the first visible one. With every
     * switchable tab off, that must still be somewhere — and it is Home, not Sources.
     */
    @Test
    fun `hiding every tab that can be hidden leaves home first and sources last`() {
        assertEquals(
            listOf(TopLevelDestination.HOME, TopLevelDestination.SOURCES),
            TopLevelDestination.visible(AppTab.entries.toSet()),
        )
    }

    @Test
    fun `hiding one tab removes that tab and nothing else`() {
        assertEquals(
            listOf(
                TopLevelDestination.HOME,
                TopLevelDestination.VOD,
                TopLevelDestination.SERIES,
                TopLevelDestination.FAVORITES,
                TopLevelDestination.SOURCES,
            ),
            TopLevelDestination.visible(setOf(AppTab.LIVE)),
        )
    }
}
