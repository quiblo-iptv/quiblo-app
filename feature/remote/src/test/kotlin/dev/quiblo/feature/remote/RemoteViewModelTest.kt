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

package dev.quiblo.feature.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteViewModelTest {

    private val link = FakeTelevisionLink()
    private val viewModel = RemoteViewModel(link)

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a text that was sent leaves the field`() {
        var isEmptied = false

        viewModel.type("example.invalid") { isEmptied = true }

        assertEquals(listOf("example.invalid"), link.typed)
        assertTrue(isEmptied)
        assertFalse(viewModel.isUntypable.value)
    }

    @Test
    fun `a text no keyboard can type stays, and says why`() {
        var isEmptied = false

        viewModel.type("قناة") { isEmptied = true }

        assertTrue(link.typed.isEmpty())
        assertFalse(isEmptied)
        assertTrue(viewModel.isUntypable.value)
    }

    @Test
    fun `the complaint goes once something has been sent`() {
        viewModel.type("é") {}
        viewModel.type("e") {}

        assertFalse(viewModel.isUntypable.value)
    }

    @Test
    fun `keys go to the set in the order they were pressed`() {
        viewModel.press(RemoteKey.DOWN)
        viewModel.press(RemoteKey.OK)

        assertEquals(listOf(RemoteKey.DOWN, RemoteKey.OK), link.pressed)
    }
}
