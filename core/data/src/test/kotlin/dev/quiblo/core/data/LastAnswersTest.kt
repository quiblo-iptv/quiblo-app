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

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What a tab is given while the database is still being asked. */
class LastAnswersTest {

    private val answers = LastAnswers<String, List<Int>>(limit = 2)

    @Test
    fun `somebody who comes back is given the last answer first, and then the new one`() = runTest {
        answers.before("films", flowOf(listOf(1), listOf(1, 2))).toList()

        val seen = answers.before("films", flowOf(listOf(1, 2, 3))).toList()

        assertEquals(listOf(listOf(1, 2), listOf(1, 2, 3)), seen)
    }

    @Test
    fun `nothing is said twice when nothing has changed`() = runTest {
        answers.before("films", flowOf(listOf(1))).toList()

        assertEquals(listOf(listOf(1)), answers.before("films", flowOf(listOf(1))).toList())
    }

    @Test
    fun `one question is not answered with another's answer`() = runTest {
        answers.before("films", flowOf(listOf(1))).toList()

        assertEquals(emptyList<List<Int>>(), answers.before("series", emptyFlow()).toList())
    }

    /** It is a screen's worth of each, and not a copy of the catalogue. */
    @Test
    fun `the answer unused the longest is the one that goes`() = runTest {
        answers.before("films", flowOf(listOf(1))).toList()
        answers.before("series", flowOf(listOf(2))).toList()
        answers.before("films", emptyFlow()).toList()
        answers.before("live", flowOf(listOf(3))).toList()

        assertEquals(listOf(listOf(1)), answers.before("films", emptyFlow()).toList())
        assertEquals(emptyList<List<Int>>(), answers.before("series", emptyFlow()).toList())
    }

    @Test
    fun `what changes while it is being listened to is remembered as well`() = runTest {
        val rows = MutableStateFlow(listOf(1))
        answers.before("films", rows).take(1).toList()
        rows.value = listOf(1, 2)
        answers.before("films", rows).take(2).toList()

        assertEquals(listOf(listOf(1, 2)), answers.before("films", emptyFlow()).toList())
    }
}
