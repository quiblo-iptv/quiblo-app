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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.quiblo.remote.link.ListedQuiblo
import dev.quiblo.remote.link.Notice
import dev.quiblo.remote.link.RadioState
import dev.quiblo.remote.link.RemoteState
import dev.quiblo.remote.link.Step
import dev.quiblo.remote.link.Way
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What there is before there is a remote (FEAT-052). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class FindPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()

    @Test
    fun `the permission is asked for only when it is pressed`() {
        show(RemoteState(near(bluetooth = RadioState.NOT_ALLOWED)))
        assertEquals(emptyList<String>(), done)

        compose.onNodeWithText("Allow nearby devices").performClick()

        assertEquals(listOf("PERMISSION"), done)
        compose.onNodeWithText("Open settings").assertDoesNotExist()
    }

    @Test
    fun `after a no there is another way`() {
        show(RemoteState(near(home = RadioState.NOT_ALLOWED)), wasRefused = true)

        compose.onNodeWithText("Open settings").performClick()

        assertEquals(listOf("SYSTEM_SETTINGS"), done)
    }

    @Test
    fun `it says where each one is, and a tap chooses it`() {
        show(
            RemoteState(
                near(),
                listOf(
                    ListedQuiblo("1", "Living room", isKnown = true, isNear = false, isAwaited = true),
                    ListedQuiblo("2", "Bedroom", isKnown = true, isNear = false),
                    ListedQuiblo("3", "Desk", isKnown = false, isNear = true),
                ),
            ),
        )
        compose.onNodeWithText("Looking for it…").assertIsDisplayed()
        compose.onNodeWithText("Not near, or Quiblo is not open there").assertIsDisplayed()
        compose.onNodeWithContentDescription("Forget Desk").assertDoesNotExist()

        compose.onNodeWithText("Desk").performClick()

        assertEquals(listOf("choose 3"), done)
    }

    @Test
    fun `forgetting is asked about first`() {
        val quiblo = ListedQuiblo("1", "Living room", isKnown = true, isNear = true)
        show(RemoteState(near(), listOf(quiblo)))

        compose.onNodeWithContentDescription("Forget Living room").performClick()
        assertEquals(emptyList<String>(), done)
        compose.onNodeWithText("Forget").performClick()

        assertEquals(listOf("forget 1"), done)
    }

    @Test
    fun `it says what went wrong, and what to do about it`() {
        val notice = Notice(Notice.Reason.NOT_WAITING, "Living room")
        show(RemoteState(near(), step = Step.Looking(notice)))

        compose
            .onNodeWithText("Living room does not know this phone.", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `a television that cannot hear it has the other way, also with Bluetooth off`() {
        show(RemoteState(near(bluetooth = RadioState.OFF, home = RadioState.OFF)))

        compose.onNodeWithText("Looking for Quiblo…").assertDoesNotExist()
        compose.onNodeWithText("Turn on Bluetooth").performClick()
        compose.onNodeWithText("Samsung, or no Quiblo at all").performScrollTo().performClick()

        assertEquals(listOf("BLUETOOTH", "KEYBOARD"), done)
    }

    @Test
    fun `what is found over one of the two is there while the other is off, and both are said`() {
        val set = ListedQuiblo("1", "LG", isKnown = false, isNear = true)
        show(RemoteState(near(bluetooth = RadioState.OFF), listOf(set)))

        compose.onNodeWithText("LG").assertIsDisplayed()
        compose.onNodeWithText("Bluetooth is off.", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("This phone is on no Wi-Fi.", substring = true).assertDoesNotExist()
    }

    @Test
    fun `without Wi-Fi it says which televisions are not found`() {
        show(RemoteState(near(home = RadioState.OFF)))

        compose.onNodeWithText("Looking for Quiblo…").assertIsDisplayed()
        compose.onNodeWithText("This phone is on no Wi-Fi.", substring = true).performScrollTo().assertIsDisplayed()
    }

    private fun near(bluetooth: RadioState = RadioState.ON, home: RadioState = RadioState.ON) =
        mapOf(Way.BLUETOOTH to bluetooth, Way.HOME_NETWORK to home)

    private fun show(state: RemoteState, wasRefused: Boolean = false) {
        compose.setContent {
            FindPage(
                state = state,
                wasRefused = wasRefused,
                onAsk = { done += it.name },
                onChoose = { done += "choose $it" },
                onForget = { done += "forget $it" },
            )
        }
    }
}
