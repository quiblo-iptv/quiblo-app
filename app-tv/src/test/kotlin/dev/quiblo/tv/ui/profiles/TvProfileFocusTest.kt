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

package dev.quiblo.tv.ui.profiles

import android.app.Application
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.quiblo.core.model.Profile
import dev.quiblo.feature.settings.ProfilesUiState
import dev.quiblo.feature.settings.ProfilesViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** BUG-121: on a new television the remote was on nothing until an arrow was pressed. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvProfileFocusTest {

    @get:Rule
    val compose = createComposeRule()

    private val state = MutableStateFlow(ProfilesUiState())

    @Test
    fun `with nobody there yet the remote is on adding somebody`() {
        show()

        compose.onNode(focusedTile("Add profile")).assertIsDisplayed()
    }

    @Test
    fun `it moves to the first person when they arrive`() {
        show()

        state.value = ProfilesUiState(listOf(Profile(id = 1, name = "Sara"), Profile(id = 2, name = "Omar")))
        compose.waitForIdle()

        compose.onNode(focusedTile("Sara")).assertIsDisplayed()
    }

    /** Guest has a second line, and centred in the row its circle stood higher than the others. */
    @Test
    fun `the tiles stand on one line`() {
        // Somebody for the remote to be on: the tile it is on is drawn larger.
        state.value = ProfilesUiState(profiles = listOf(Profile(id = 1, name = "Sara")))
        show()

        assertEquals(top("Add profile"), top("Guest"), 0.5f)
    }

    private fun top(name: String): Float =
        compose.onNode(hasText(name), useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y

    private fun focusedTile(name: String): SemanticsMatcher =
        isFocused() and (hasText(name) or hasAnyDescendant(hasText(name)))

    private fun show() {
        val viewModel = mockk<ProfilesViewModel>(relaxed = true) { every { uiState } returns state }
        compose.setContent { TvProfileScreen(viewModel = viewModel) }
        compose.waitForIdle()
    }
}
