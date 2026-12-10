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

package dev.quiblo.player.ui

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import dev.quiblo.core.model.Profile
import dev.quiblo.designsystem.offeredFaceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * The phone's "who is watching" is the television's screen (`FEAT-042`).
 *
 * Round tiles for everybody, then Add profile, then Guest; adding is a step of its own that offers
 * the twelve generated faces the television offers for the same name, rather than eight Material
 * symbols. Drawn at the width of a narrow phone, because that is where the old screen's buttons
 * ran out of room.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [ROBOLECTRIC_SDK], application = Application::class, qualifiers = "w360dp-h740dp")
// Native graphics: real fonts measure real text. The legacy mode measures every string as if it
// had no width, so a label squeezed to a letter a line would pass as one line.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileChooserTest {

    @get:Rule
    val compose = createComposeRule()

    private val sam = Profile(id = 1L, name = "Sam")
    private val alex = Profile(id = 2L, name = "Alex")

    private val selected = mutableListOf<Profile>()
    private val added = mutableListOf<Pair<String, String>>()
    private val edited = mutableListOf<Profile>()
    private var guests = 0

    private fun show(profiles: List<Profile> = listOf(sam, alex)) = compose.setContent {
        ProfileChooserContent(
            profiles = profiles,
            isFirstRun = profiles.none { !it.isGuest },
            onSelect = { selected += it },
            onAdd = { name, avatar -> added += name to avatar },
            onGuest = { guests++ },
            onEdit = { edited += it },
        )
    }

    @Test
    fun `everybody, then Add profile, then Guest, each a tile with its name on one line`() {
        show()

        listOf("Sam", "Alex", "Add profile", "Guest").forEach { label ->
            compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            assertEquals("lines in $label", 1, compose.lines(label))
        }
        compose.onNodeWithText("Who is watching?").assertIsDisplayed()
    }

    @Test
    fun `a first run says welcome, and still offers Add profile and Guest`() {
        show(profiles = emptyList())

        compose.onNodeWithText("Welcome to Quiblo").assertIsDisplayed()
        compose.onNodeWithText("Add profile").assertIsDisplayed()
        compose.onNodeWithText("Guest").assertIsDisplayed()
    }

    @Test
    fun `tapping a tile chooses that profile, and Guest starts a session`() {
        show()

        compose.onNodeWithText("Alex").performClick()
        compose.onNodeWithText("Guest").performClick()

        assertEquals(listOf(alex), selected)
        assertEquals(1, guests)
    }

    @Test
    fun `holding a profile opens its editor`() {
        show()

        compose.onNodeWithText("Sam").performTouchInput { longClick() }

        assertEquals(listOf(sam), edited)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `adding offers the television's twelve faces, and saves the one tapped`() {
        show()

        compose.onNodeWithText("Add profile").performClick()
        compose.onNodeWithText("Pick a face").assertIsDisplayed()
        repeat(FACES) { index ->
            compose.onNodeWithContentDescription("Face ${index + 1} of $FACES").assertExists()
        }

        compose.onNode(hasSetTextAction()).performTextInput("Robin")
        compose.onNodeWithContentDescription("Face 3 of $FACES").performScrollTo().performClick()
        compose.onNodeWithText("Save").performScrollTo().performClick()

        assertEquals(listOf("Robin" to offeredFaceKey("Robin", 2)), added)
    }

    @Test
    fun `a profile with no name cannot be saved, and cancel goes back to the tiles`() {
        show()

        compose.onNodeWithText("Add profile").performClick()
        compose.onNodeWithText("Save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()

        compose.onNodeWithText("Sam").assertIsDisplayed()
        assertTrue(added.isEmpty())
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.lines(label: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single().lineCount
    }

    private companion object {
        const val FACES = 12
    }
}
