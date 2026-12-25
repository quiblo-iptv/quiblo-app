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
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import dev.quiblo.core.data.SourceRepository
import dev.quiblo.feature.settings.SettingsViewModel
import dev.quiblo.feature.sources.SourcesViewModel
import dev.quiblo.tv.di.tvModules
import dev.quiblo.tv.ui.sources.TvSourcesScreen
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The newest Android Robolectric 4.16 ships an image for. See `TvBrowseScrollStabilityTest`. */
private const val ROBOLECTRIC_SDK = 34

/** BUG-126: Settings and the playlists opened with the remote on nothing, and the first press was lost finding it. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [ROBOLECTRIC_SDK],
    qualifiers = "sw960dp-w960dp-h540dp-land-television-xhdpi",
    application = Application::class,
)
class TvSettingsOpensWithTheRemoteTest {

    @get:Rule
    val compose = createComposeRule()

    @After
    fun tearDown() = stopKoin()

    @Test
    fun `settings open with the remote on the half that is showing`() {
        showSettings()

        compose.onNodeWithText(PROFILE).assertIsFocused()
    }

    @Test
    fun `back from the playlists, the remote is on what opened them`() {
        showSettings(cameFrom = TvSettingsDoor.SOURCES)

        compose.onNodeWithText(MANAGE).assertIsFocused()
    }

    @Test
    fun `back from Quiblo Remote, the remote is on what opened it`() {
        showSettings(cameFrom = TvSettingsDoor.REMOTE)

        compose.onNodeWithText(OPEN).assertIsFocused()
    }

    @Test
    fun `the playlists open with the remote on the first control`() {
        val repository = mockk<SourceRepository> { every { observeSources() } returns flowOf(emptyList()) }
        val viewModel = SourcesViewModel(repository)
        val settings = mockk<SettingsViewModel>(relaxed = true)

        compose.setContent { TvSourcesScreen(onBack = {}, viewModel = viewModel, settingsViewModel = settings) }
        compose.waitForIdle()

        compose.onNodeWithText(FROM_PHONE).assertIsFocused()
    }

    /** `BUG-129`: this row said *Vod*, which is what the code calls a film. */
    @Test
    fun `the categories of films are offered as Movies`() {
        showSettings()

        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(CATEGORIES_FOR))

        compose.onNodeWithText("Movies").assertExists()
        compose.onNodeWithText("Vod").assertDoesNotExist()
    }

    /** With the app's own graph, because the screen asks it for four ViewModels. */
    private fun showSettings(cameFrom: TvSettingsDoor? = null) {
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(tvModules)
        }
        compose.setContent {
            TvSettingsScreen(
                onBack = {},
                onOpenSources = {},
                activeProfileName = null,
                onSwitchProfile = {},
                cameFrom = cameFrom,
            )
        }
        compose.waitForIdle()
    }

    private companion object {
        /** From `tv_settings_section_profile`. */
        const val PROFILE = "Profile"

        /** From `tv_settings_category_kind`. */
        const val CATEGORIES_FOR = "Editing categories for"

        /** From `tv_settings_sources_manage`. */
        const val MANAGE = "Manage"

        /** From `tv_remote_open`. */
        const val OPEN = "Open"

        /** From `tv_sources_add_phone`. */
        const val FROM_PHONE = "Add one from your phone"
    }
}
