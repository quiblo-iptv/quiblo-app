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

package dev.quiblo.remote.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.quiblo.remote.link.Step
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ComparePageTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the number is written as on the television, and a yes here waits for the one there`() {
        var step by mutableStateOf(Step.Comparing("Living room", "048213"))
        val done = mutableListOf<String>()
        compose.setContent { ComparePage(step, onYes = { done += "yes" }, onNo = { done += "no" }) }
        compose.onNodeWithText("048 213").assertIsDisplayed()

        compose.onNodeWithText("Yes, the same number").performClick()
        step = step.copy(isConfirmed = true)
        compose.waitForIdle()

        compose.onNodeWithText("Now say yes on Living room.").assertIsDisplayed()
        compose.onNodeWithText("Yes, the same number").assertDoesNotExist()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(listOf("yes", "no"), done)
    }
}
