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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import dev.quiblo.core.remote.RemoteButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The remote itself (FEAT-052). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class PadPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()

    @Test
    fun `a tap goes down and up, once`() {
        show()

        compose.onNodeWithContentDescription("OK").performClick()
        compose.onNodeWithContentDescription("Left").performClick()

        compose.waitForIdle()
        assertEquals(listOf("OK DOWN", "OK UP", "LEFT DOWN", "LEFT UP"), done)
    }

    @Test
    fun `a key that is held says so until it is let go of`() {
        show()

        compose.onNodeWithContentDescription("Down").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            up()
        }

        compose.waitForIdle()
        assertEquals("DOWN DOWN", done.first())
        assertEquals("DOWN UP", done.last())
        assertTrue("$done", done.count { it == "DOWN REPEAT" } in 3..6)
    }

    @Test
    fun `a screen reader can press too`() {
        show()

        compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf("BACK DOWN", "BACK UP"), done)
    }

    @Test
    fun `what is typed goes at once, and only what changed`() {
        show()
        val field = compose.onNode(hasSetTextAction())

        field.performTextInput("قنا")
        field.performTextInput("ة")
        field.performTextReplacement("قنوات")

        compose.waitForIdle()
        assertEquals(listOf("قنا", "ة", "ERASE DOWN", "ERASE UP", "ERASE DOWN", "ERASE UP", "وات"), done)
    }

    @Test
    fun `the erase key takes a letter from both`() {
        show()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("ab")

        compose.onNodeWithContentDescription("Erase a letter").performClick()

        compose.waitForIdle()
        field.assert(hasText("a"))
        assertEquals(listOf("ab", "ERASE DOWN", "ERASE UP"), done)
    }

    @Test
    fun `an arrow leaves the field, so what was typed there is not taken back from the next one`() {
        show()
        compose.onNode(hasSetTextAction()).performTextInput("ab")

        compose.onNodeWithContentDescription("Volume up").performClick()
        compose.onAllNodesWithText("ab").assertCountEquals(1)
        compose.onNodeWithContentDescription("Down").performClick()

        compose.waitForIdle()
        compose.onAllNodesWithText("ab").assertCountEquals(0)
        assertEquals(listOf("ab", "VOLUME_UP DOWN", "VOLUME_UP UP", "DOWN DOWN", "DOWN UP"), done)
    }

    @Test
    fun `what cannot be pressed over there is not here`() {
        show(RemoteButton.entries.toSet() - setOf(RemoteButton.VOLUME_UP, RemoteButton.VOLUME_DOWN, RemoteButton.MUTE))

        compose.onNodeWithContentDescription("Volume up").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mute").assertDoesNotExist()
        compose.onNodeWithContentDescription("Next channel").assertIsDisplayed()
    }

    @Test
    fun `every key is on a small phone`() {
        show()

        listOf("Up", "Down", "Left", "Right", "OK", "Back", "Rewind", "Play or pause", "Fast forward", "Mute")
            .plus(listOf("Volume down", "Volume up", "Previous channel", "Next channel", "Erase a letter"))
            .forEach { compose.onNodeWithContentDescription(it).assertIsDisplayed() }
    }

    private fun show(buttons: Set<RemoteButton> = RemoteButton.entries.toSet()) {
        compose.setContent {
            PadPage(
                name = "On the wall",
                buttons = buttons,
                onPress = { button, state -> done += "$button $state" },
                onType = { done += it },
                onLeave = { done += "leave" },
            )
        }
        compose.waitForIdle()
    }
}
