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

package dev.quiblo.tv.ui.settings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/**
 * BUG-133: a category moved to the top or the bottom took its arrow with it and the remote with that, and the box shut.
 *
 * Putting the shelf one watches first is what the arrows are mostly for.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvMovedCategoryKeepsTheRemoteTest {

    @get:Rule
    val compose = createComposeRule()

    private var categories by mutableStateOf(emptyList<Category>())

    @Test
    fun `moved to the top, the remote is on the way back down`() {
        open("News", "Sport", "Films")
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 2)
        focused().assertContentDescriptionEquals(UP)

        press(Key.DirectionCenter)

        assertEquals(listOf("Sport", "News", "Films"), categories.map { it.title })
        focused().assertContentDescriptionEquals(DOWN)
    }

    @Test
    fun `moved to the bottom, the remote is on the way back up`() {
        open("News", "Sport")
        press(Key.DirectionRight, times = 2)
        focused().assertContentDescriptionEquals(DOWN)

        press(Key.DirectionCenter)
        focused().assertContentDescriptionEquals(UP)

        press(Key.DirectionCenter)
        assertEquals(listOf("News", "Sport"), categories.map { it.title })
        focused().assertContentDescriptionEquals(DOWN)
    }

    @Test
    fun `moved past the edge of the box, it is still in sight`() {
        open(*Array(CATEGORIES) { "Category $it" })
        press(Key.DirectionRight, times = 2)

        press(Key.DirectionCenter, times = CATEGORIES - 2)

        assertEquals("Category 0", categories[CATEGORIES - 2].title)
        focused().assertContentDescriptionEquals(DOWN)
        compose.onNodeWithText("Category 0").assertIsDisplayed()
    }

    private fun open(vararg titles: String) {
        categories = titles.mapIndexed { at, title -> Category(id = at.toLong(), sourceId = 1L, title = title) }
        compose.setContent {
            CategoryBox(
                categories = categories,
                kind = MediaKind.LIVE,
                onToggleHidden = {},
                onRename = { _, _ -> },
                onMove = ::move,
            )
        }
        compose.onNodeWithText(SUMMARY).requestFocus()
        press(Key.DirectionCenter)
    }

    private fun move(category: Category, by: Int) {
        val from = categories.indexOf(category)
        categories = categories.toMutableList().apply { add(from + by, removeAt(from)) }
    }

    private fun focused(): SemanticsNodeInteraction = compose.onNode(isFocused())

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        focused().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private companion object {
        const val CATEGORIES = 30

        /** From `tv_settings_category_enter`. */
        const val SUMMARY = "Press to edit"

        /** From `tv_settings_move_up` and `tv_settings_move_down`. */
        const val UP = "Move up"
        const val DOWN = "Move down"
    }
}
