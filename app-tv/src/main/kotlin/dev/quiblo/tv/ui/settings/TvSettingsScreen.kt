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

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.common.TitleScript
import dev.quiblo.core.data.MetadataScanState
import dev.quiblo.core.data.ScanRefusal
import dev.quiblo.core.data.diagnostics.Diagnosis
import dev.quiblo.core.data.progressFraction
import dev.quiblo.core.model.AppTab
import dev.quiblo.core.model.AutoNextDelay
import dev.quiblo.core.model.BufferMode
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.MaxBitrateCap
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.SeekInterval
import dev.quiblo.designsystem.TMDB_API_KEY_URL
import dev.quiblo.designsystem.openLink
import dev.quiblo.feature.browse.labelRes
import dev.quiblo.feature.player.headline
import dev.quiblo.feature.player.icon
import dev.quiblo.feature.player.labelRes
import dev.quiblo.feature.settings.BackupUiState
import dev.quiblo.feature.settings.PlaybackLogViewModel
import dev.quiblo.feature.settings.ProfilesViewModel
import dev.quiblo.feature.settings.SettingsViewModel
import dev.quiblo.feature.settings.THIRD_PARTY_LICENSES
import dev.quiblo.feature.settings.ThirdPartyLicense
import dev.quiblo.feature.settings.TmdbCheck
import dev.quiblo.tv.BuildConfig
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.common.TvChip
import dev.quiblo.tv.ui.common.TvTextField
import dev.quiblo.tv.ui.common.downLandsOn
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.tv.ui.common.tryRequestFocus
import dev.quiblo.tv.ui.profiles.TvEditProfile
import org.koin.androidx.compose.koinViewModel
import java.text.DateFormat
import java.util.Date

/**
 * Settings, on a remote.
 *
 * Reuses `SettingsViewModel` whole — every control here writes through the same store the
 * phone writes through, so a setting means the same thing on both and can only be wrong in
 * one place. The gear in the top bar used to be focusable with no `onClick` at all, which
 * is what #004 was: not a missing screen so much as a control wired to nothing.
 *
 * **Two phone settings are deliberately absent: theme mode and dynamic colour.** The
 * television theme is always dark and says so in its own documentation — a television is
 * watched at a distance in a dim room, and it has no wallpaper for a dynamic palette to be
 * drawn from. Putting the controls here would mean shipping two switches that change
 * nothing on screen, which is the exact shape of the "hollow feature" this project has
 * already had to delete once.
 */
@Composable
@Suppress("CyclomaticComplexMethod")
fun TvSettingsScreen(
    onBack: () -> Unit,
    /**
     * Opens the playlists and accounts.
     *
     * Sources used to be a tab of its own, which put a thing done once — typing a URL and a
     * password on a remote — beside the four things done every evening. It is configuration,
     * and this is where configuration lives.
     */
    onOpenSources: () -> Unit,
    /** The name on screen, so settings says whose favourites the app is currently keeping. */
    activeProfileName: String?,
    onSwitchProfile: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the page of the phone app Quiblo Remote. */
    onOpenRemote: () -> Unit = {},
    /** What the viewer is coming back from, and should find the remote on. */
    cameFrom: TvSettingsDoor? = null,
    viewModel: SettingsViewModel = koinViewModel(key = "tv-settings"),
) {
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val channelLogosEnabled by viewModel.channelLogosEnabled.collectAsStateWithLifecycle()
    val tmdbApiKey by viewModel.tmdbApiKey.collectAsStateWithLifecycle()
    val tmdbCheck by viewModel.tmdbCheck.collectAsStateWithLifecycle()
    val categoryKind by viewModel.selectedCategoryKind.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val scanState by viewModel.metadataScan.collectAsStateWithLifecycle()
    val cachedTitles by viewModel.cachedTitleCount.collectAsStateWithLifecycle()
    val hiddenScripts by viewModel.hiddenScripts.collectAsStateWithLifecycle()
    val showLiveInSearch by viewModel.showLiveInSearch.collectAsStateWithLifecycle()
    val mergeDuplicateTitles by viewModel.mergeDuplicateTitles.collectAsStateWithLifecycle()
    val mergeCategories by viewModel.mergeCategories.collectAsStateWithLifecycle()
    val hiddenTabs by viewModel.hiddenTabs.collectAsStateWithLifecycle()
    val checkUpdatesOnLaunch by viewModel.checkUpdatesOnLaunch.collectAsStateWithLifecycle()
    val ambientPlayer by viewModel.ambientPlayer.collectAsStateWithLifecycle()
    val matchFrameRate by viewModel.matchFrameRate.collectAsStateWithLifecycle()
    val playbackLog by koinViewModel<PlaybackLogViewModel>().entries.collectAsStateWithLifecycle()

    /*
     * Which half of the screen is showing (`029` #6).
     *
     * **The split is the fix, not a tidy-up.** Everything on this screen used to be app-wide while
     * favourites, resume points and hidden shelves were per profile, and nothing on screen said
     * which was which — so a household had two people with their own lists and one shared theme,
     * one shared set of hidden writing systems, one shared idea of which shelves existed. Now
     * everything a person chooses is filed under that person and sits behind **Profile**; what is
     * left on **App** is the television itself.
     *
     * `rememberSaveable`, so opening a document picker for a backup and coming back does not land
     * the viewer on the other half.
     */
    var section by rememberSaveable {
        mutableStateOf(if (cameFrom != null) TvSettingsSection.APP else TvSettingsSection.PROFILE)
    }

    // Nothing here had the remote until the first press, and that press went on finding something (`BUG-126`).
    val landing = remember { FocusRequester() }
    LaunchedEffect(Unit) { landing.insistOnFocus() }

    // Collapsed by default: twelve components are an obligation to make available, not
    // twelve rows to walk past on the way to anything else.
    var licensesShown by remember { mutableStateOf(false) }

    // Settings → Manage profiles (`FEAT-039`): open or shut, and which profile is being edited.
    val profilesViewModel: ProfilesViewModel = koinViewModel(key = "tv-profiles")
    val profilesState by profilesViewModel.uiState.collectAsStateWithLifecycle()
    var managingProfiles by remember { mutableStateOf(false) }
    var editingProfileId by remember { mutableStateOf<Long?>(null) }

    BackHandler(onBack = onBack)

    // SAF, so the file lands wherever the viewer chooses and the app needs no storage
    // permission at all (AC-DATA-01, AC-TV-07). The same contracts the phone uses — a
    // television's document picker is the system's problem, not this screen's.
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE),
    ) { uri: Uri? ->
        if (uri == null) {
            viewModel.dismiss()
        } else {
            viewModel.export { contents ->
                context.contentResolver.openOutputStream(uri)?.use { it.write(contents.toByteArray()) }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            viewModel.dismiss()
        } else {
            val contents = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            viewModel.import(contents)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Text(
                text = stringResource(R.string.tv_settings),
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 18.dp),
            )
        }

        // Whose settings these partly are. First, because a viewer who finds somebody else's
        // favourites is looking for this and nothing else on the screen.
        item {
            SectionTabs(
                selected = section,
                onSelect = { section = it },
                landing = landing.takeIf { cameFrom == null },
            )
        }

        if (section == TvSettingsSection.PROFILE) {
            item { SectionHeading(stringResource(R.string.tv_settings_profile)) }

            item {
                ActionRow(
                    label = activeProfileName ?: stringResource(R.string.tv_profile_guest),
                    description = stringResource(R.string.tv_settings_profile_detail),
                    action = stringResource(R.string.tv_settings_profile_switch),
                    onClick = onSwitchProfile,
                )
            }

            manageProfiles(
                profiles = profilesState.profiles,
                isOpen = managingProfiles,
                onToggle = { managingProfiles = !managingProfiles },
                editingId = editingProfileId,
                onEdit = { editingProfileId = it?.id },
                profilesViewModel = profilesViewModel,
            )

            item { SectionHeading(stringResource(R.string.tv_settings_tabs)) }

            item { Attribution(stringResource(R.string.tv_settings_tabs_detail)) }

            item {
                TabVisibilityRow(
                    hidden = hiddenTabs,
                    onToggle = { tab -> viewModel.setTabHidden(tab, tab !in hiddenTabs) },
                )
            }

            item { SectionHeading(stringResource(R.string.tv_settings_playback)) }

            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_seek_interval),
                    options = SeekInterval.entries,
                    selected = playerSettings.seekInterval,
                    labelFor = { stringResource(R.string.tv_settings_seconds, it.seconds) },
                    onSelect = viewModel::setSeekInterval,
                )
            }

            // Directly under the seek interval, because both answer "what happens without me".
            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_auto_next),
                    description = stringResource(R.string.tv_settings_auto_next_detail),
                    options = AutoNextDelay.entries,
                    selected = playerSettings.autoNextDelay,
                    labelFor = { delay ->
                        if (delay == AutoNextDelay.OFF) {
                            stringResource(R.string.tv_settings_off)
                        } else {
                            stringResource(R.string.tv_settings_seconds, delay.seconds)
                        }
                    },
                    onSelect = viewModel::setAutoNextDelay,
                )
            }

            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_buffer),
                    options = BufferMode.entries,
                    selected = playerSettings.bufferMode,
                    labelFor = { stringResource(it.labelRes()) },
                    onSelect = viewModel::setBufferMode,
                )
            }

            // On by default, and here rather than buried: it changes what the screen looks like
            // for the whole length of a film, and a viewer who does not want it should not have to
            // guess whether the app has one.
            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_ambient),
                    description = stringResource(R.string.tv_settings_ambient_detail),
                    options = listOf(true, false),
                    selected = ambientPlayer,
                    labelFor = {
                        stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off)
                    },
                    onSelect = viewModel::setAmbientPlayer,
                )
            }

            // On by default, beside the other switch that changes how a film looks (`FEAT-041`).
            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_match_frame_rate),
                    description = stringResource(R.string.tv_settings_match_frame_rate_detail),
                    options = listOf(true, false),
                    selected = matchFrameRate,
                    labelFor = {
                        stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off)
                    },
                    onSelect = viewModel::setMatchFrameRate,
                )
            }

            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_bitrate),
                    options = MaxBitrateCap.entries,
                    selected = playerSettings.maxBitrate,
                    labelFor = { cap ->
                        cap.bitsPerSecond
                            ?.let { stringResource(R.string.tv_settings_mbps, it / MBPS) }
                            ?: stringResource(R.string.tv_settings_unlimited)
                    },
                    onSelect = viewModel::setMaxBitrate,
                )
            }

            item { SectionHeading(stringResource(R.string.tv_settings_artwork)) }

            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_channel_logos),
                    description = stringResource(R.string.tv_settings_channel_logos_detail),
                    options = listOf(false, true),
                    selected = channelLogosEnabled,
                    labelFor = {
                        stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off)
                    },
                    onSelect = viewModel::setChannelLogosEnabled,
                )
            }

            /*
             * Attribution for the reference list, which is a condition of using it rather than a
             * courtesy.
             *
             * Shown beside the control that turns it on, rather than collected somewhere tidier. A
             * viewer deciding whether to enable a service is the one moment the sentence is worth
             * reading — which is also why it stays on this half of the screen while the key that
             * enables the *other* service moved to App.
             */
            item { Attribution(stringResource(R.string.tv_settings_channel_logos_attribution)) }

            item { SectionHeading(stringResource(R.string.tv_settings_scripts)) }

            item {
                ScriptRow(
                    hidden = hiddenScripts,
                    onToggle = { script -> viewModel.setScriptHidden(script, script !in hiddenScripts) },
                )
            }

            if (hiddenScripts.isNotEmpty()) {
                item {
                    ActionRow(
                        label = stringResource(R.string.tv_settings_scripts_show_all),
                        description = stringResource(
                            R.string.tv_settings_scripts_hidden_count,
                            hiddenScripts.size,
                        ),
                        action = stringResource(R.string.tv_settings_scripts_show_all_action),
                        onClick = viewModel::showEveryScript,
                    )
                }
            }

            catalogueSettings(
                showLiveInSearch = showLiveInSearch,
                onShowLiveInSearch = viewModel::setShowLiveInSearch,
                mergeDuplicateTitles = mergeDuplicateTitles,
                onMergeDuplicateTitles = viewModel::setMergeDuplicateTitles,
                mergeCategories = mergeCategories,
                onMergeCategories = viewModel::setMergeCategories,
            )

            item { SectionHeading(stringResource(R.string.tv_settings_categories)) }

            // Whose list this is. Said on the screen because a viewer hiding a shelf has no other
            // way of knowing whether they are hiding it from the household or from themselves.
            item { Attribution(stringResource(R.string.tv_settings_category_whose)) }

            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_category_kind),
                    options = listOf(MediaKind.LIVE, MediaKind.VOD, MediaKind.SERIES),
                    selected = categoryKind,
                    labelFor = { stringResource(it.labelRes) },
                    onSelect = viewModel::selectCategoryKind,
                )
            }

            item {
                CategoryBox(
                    categories = categories,
                    kind = categoryKind,
                    onToggleHidden = { viewModel.setCategoryHidden(it, !it.isHidden) },
                    onRename = { category, name -> viewModel.renameCategory(category, name) },
                    onMove = { category, by -> viewModel.moveCategory(category, by) },
                )
            }
        } else {
            item { SectionHeading(stringResource(R.string.tv_settings_sources)) }

            item {
                ActionRow(
                    label = stringResource(R.string.tv_settings_sources_label),
                    description = stringResource(R.string.tv_settings_sources_detail),
                    action = stringResource(R.string.tv_settings_sources_manage),
                    onClick = onOpenSources,
                    landing = landing.takeIf { cameFrom == TvSettingsDoor.SOURCES },
                )
            }

            item { SectionHeading(stringResource(R.string.tv_settings_remote)) }

            item {
                ActionRow(
                    label = stringResource(R.string.tv_remote_app),
                    description = stringResource(R.string.tv_remote_app_detail),
                    action = stringResource(R.string.tv_remote_open),
                    onClick = onOpenRemote,
                    landing = landing.takeIf { cameFrom == TvSettingsDoor.REMOTE },
                )
            }

            item { SectionHeading(stringResource(R.string.tv_settings_metadata)) }

            item {
                TmdbKeyRow(
                    currentKey = tmdbApiKey,
                    check = tmdbCheck,
                    onSave = viewModel::saveTmdbKey,
                    onClear = viewModel::clearTmdbKey,
                )
            }

            // TMDB's terms require this sentence, close to verbatim, wherever their data appears.
            item { Attribution(stringResource(R.string.tv_settings_tmdb_attribution)) }

            // Only with a key, because without one there is nothing to ask and the control would
            // be the sort of button that does nothing this project has already deleted nine of.
            if (!tmdbApiKey.isNullOrBlank()) {
                item {
                    MetadataScanRow(
                        state = scanState,
                        cachedTitles = cachedTitles,
                        onStart = viewModel::startMetadataScan,
                        onCancel = viewModel::cancelMetadataScan,
                        onDismiss = viewModel::dismissMetadataScan,
                    )
                }
            }

            item { SectionHeading(stringResource(R.string.tv_settings_backup)) }

            item {
                BackupRow(
                    state = backupState,
                    onExport = { exportLauncher.launch(BACKUP_FILE_NAME) },
                    onImport = { importLauncher.launch(arrayOf(BACKUP_MIME_TYPE, ANY_MIME_TYPE)) },
                )
            }

            item { SectionHeading(stringResource(R.string.tv_settings_updates)) }

            item {
                OptionRow(
                    label = stringResource(R.string.tv_settings_update_on_launch),
                    description = stringResource(R.string.tv_settings_update_on_launch_detail),
                    options = listOf(false, true),
                    selected = checkUpdatesOnLaunch,
                    labelFor = {
                        stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off)
                    },
                    onSelect = viewModel::setCheckUpdatesOnLaunch,
                )
            }

            playbackLogSection(playbackLog)

            aboutSection(
                licensesShown = licensesShown,
                onToggleLicenses = { licensesShown = !licensesShown },
                updateRow = { TvUpdateRow() },
            )
        }
    }
}

/**
 * The two halves of the settings screen. See the note on `section` in [TvSettingsScreen].
 */
internal enum class TvSettingsSection(@param:StringRes val labelRes: Int) {
    PROFILE(R.string.tv_settings_section_profile),
    APP(R.string.tv_settings_section_app),
}

/** The pages that open over the settings. */
enum class TvSettingsDoor { SOURCES, REMOTE }

/**
 * The two halves, as a row of chips at the top of the list.
 *
 * Chips rather than a tab bar, because this screen has no bar and a remote already knows what a
 * row of chips does here — every setting below it is chosen the same way. They are the first
 * focusable in the list, so opening Settings and pressing right walks between the halves before
 * anything else, and pressing down enters whichever one is showing.
 */
@Composable
private fun SectionTabs(
    selected: TvSettingsSection,
    onSelect: (TvSettingsSection) -> Unit,
    landing: FocusRequester?,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(bottom = 6.dp),
    ) {
        TvSettingsSection.entries.forEach { entry ->
            TvChip(
                label = stringResource(entry.labelRes),
                isSelected = entry == selected,
                onClick = { onSelect(entry) },
                modifier = if (landing != null && entry == selected) Modifier.focusRequester(landing) else Modifier,
            )
        }
    }
}

/**
 * Which tabs stay in the bar (`029` #5).
 *
 * Drawn as what is *on* rather than what is hidden, for the reason the phone's card gives: a
 * screen offering "hide Live" would show every chip unselected in a bar where everything is on,
 * which reads as a screen that has not loaded.
 *
 * The last visible tab cannot be turned off — the repository refuses it, and the chip simply does
 * not change. That is a clamp rather than a disabled chip because which one is last changes as the
 * others are switched, and a control that greys out under the remote is worse than one that will
 * not go.
 */
@Composable
private fun TabVisibilityRow(hidden: Set<AppTab>, onToggle: (AppTab) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppTab.entries.forEach { tab ->
            TvChip(
                label = stringResource(tab.labelRes()),
                isSelected = tab !in hidden,
                onClick = { onToggle(tab) },
            )
        }
    }
}

@StringRes
private fun BufferMode.labelRes(): Int = when (this) {
    BufferMode.LOW -> R.string.tv_settings_buffer_low
    BufferMode.BALANCED -> R.string.tv_settings_buffer_balanced
    BufferMode.HIGH -> R.string.tv_settings_buffer_high
}

/** The television's own word for a switchable tab. The same four the bar draws. */
@StringRes
private fun AppTab.labelRes(): Int = when (this) {
    AppTab.LIVE -> R.string.tv_tab_live
    AppTab.MOVIES -> R.string.tv_tab_movies
    AppTab.SERIES -> R.string.tv_tab_series
    AppTab.FAVOURITES -> R.string.tv_tab_favourites
}

/**
 * Attribution, which is an obligation rather than a nicety — and which build this is.
 *
 * Every third-party component here is Apache-2.0, and that licence requires its notices to
 * travel with the binary. The phone has shown them since it had a settings screen; the
 * television links the same libraries and showed nothing, so `AC-LEGAL-03` was passing on one
 * of the two apps this project ships.
 *
 * Last on the screen, because nobody comes to settings for this. The version is here for the
 * opposite reason: it is the first question anybody is asked about a fault, and a television
 * has no app-info screen worth reaching with a remote.
 *
 * A function on the list rather than inline, so the test drives the same rows a viewer does.
 */
internal fun LazyListScope.aboutSection(
    licensesShown: Boolean,
    onToggleLicenses: () -> Unit,
    /**
     * The update check, directly under the version it is checking.
     *
     * Passed in rather than composed here because it needs a ViewModel out of Koin, and the
     * licence test drives this same function without a graph. A section that could only be
     * tested with the whole application started is a section that stops being tested.
     */
    updateRow: (@Composable () -> Unit)? = null,
) {
    item { SectionHeading(stringResource(R.string.tv_settings_about)) }

    item { VersionRow() }

    if (updateRow != null) item { updateRow() }

    item {
        ActionRow(
            label = stringResource(R.string.tv_settings_licenses_label),
            description = stringResource(R.string.tv_settings_licenses_detail),
            action = stringResource(
                if (licensesShown) {
                    R.string.tv_settings_licenses_hide
                } else {
                    R.string.tv_settings_licenses_show
                },
            ),
            onClick = onToggleLicenses,
        )
    }

    /*
     * Expanded into this list rather than pushed onto a screen of its own.
     *
     * A second scrolling surface is the shape that traps a remote — a scrollable inside a
     * scrollable has to hand focus back at its edges, or the viewer cannot get out of it. These
     * are items of the list that is already here, so the D-pad walks through them and off the
     * end exactly as it does everything above.
     *
     * Keyed by coordinates: without a key, twelve items appearing and disappearing at a fixed
     * index let the list reuse composables across different entries.
     */
    if (licensesShown) {
        items(THIRD_PARTY_LICENSES, key = { it.coordinates }) { entry ->
            LicenseRow(entry)
        }
    }
}

/**
 * Which build this is, in the one place a viewer can reach it with a remote.
 *
 * Read from `BuildConfig` rather than from the package manager: it is the same string the
 * release lane writes into the tag, so an answer to "which version are you on" matches a
 * release page without anybody translating between the two.
 */
@Composable
private fun VersionRow() {
    Column(modifier = Modifier.padding(vertical = 10.dp)) {
        Text(
            text = stringResource(R.string.tv_settings_version_label),
            color = Color.White,
            fontSize = 17.sp,
            lineHeight = 22.sp,
        )
        Text(
            text = stringResource(R.string.tv_settings_version_detail, BuildConfig.VERSION_NAME),
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/**
 * One component's attribution: what it is, what it does here, and where it came from.
 *
 * **Focusable, though there is nothing to press.** The first version of this was not, on the
 * reasoning that a URL cannot be followed on a television so a focus stop buys nothing — and a
 * test walking the list with a D-pad could not reach the twelfth entry. On a television,
 * **moving focus is how a list scrolls**: a row that never takes focus is a row the remote
 * cannot bring on screen, so twelve entries would have been eleven entries and a promise.
 *
 * Focus is drawn as a wash rather than the chips' border, because these are text being read
 * rather than controls being chosen, and a control-shaped highlight on something that does
 * nothing when pressed is its own small lie.
 */
@Composable
private fun LicenseRow(entry: ThirdPartyLicense) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (isFocused) Color.White.copy(alpha = 0.10f) else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text = entry.name, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp)
        Text(
            text = entry.notes,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = "${entry.coordinates}\n${entry.license}\n${entry.url}",
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * The metadata key, which is the one setting on this screen that has to be typed.
 *
 * Held locally until Save rather than written per keystroke: a key is meaningless
 * half-entered, and writing one would clear the cached metadata on every character.
 *
 * **Get a key is beside Save because a field for a key nobody has is a dead end.** The address
 * is in the line above it as well: a television box often has no browser, and the likely way
 * anybody makes one of these is on the phone in their hand — see [openLink].
 */
@Composable
internal fun TmdbKeyRow(
    currentKey: String?,
    check: TmdbCheck,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
) {
    var draft by remember(currentKey) { mutableStateOf(currentKey.orEmpty()) }
    val save = remember { FocusRequester() }
    val context = LocalContext.current

    /*
     * Laid out as `OptionRow` lays out every other row on this screen, because #022 was that it
     * was not: this row had no [COLUMN_GAP] between the names column and its control, so the
     * field began 40dp to the left of every chip above and below it, and it centred itself
     * against its label where the others align to the top. One row out of line down a column
     * the remote walks in a straight line is the sort of thing that reads as unfinished long
     * before anybody works out what is wrong with it.
     */
    Column(modifier = Modifier.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.width(LABEL_WIDTH)) {
                Text(
                    text = stringResource(R.string.tv_settings_tmdb),
                    color = Color.White,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                )
                Text(
                    text = stringResource(R.string.tv_settings_tmdb_detail),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }

            Spacer(modifier = Modifier.width(COLUMN_GAP))

            TvTextField(
                value = draft,
                onValueChange = { draft = it },
                label = stringResource(R.string.tv_settings_tmdb_field),
                modifier = Modifier.width(FIELD_WIDTH),
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            // The same indent the field now has, so the buttons sit under it rather than under
            // the gap beside it.
            modifier = Modifier
                .padding(start = LABEL_WIDTH + COLUMN_GAP, top = 8.dp)
                .downLandsOn(save),
        ) {
            TvChip(
                label = stringResource(R.string.tv_settings_save),
                isSelected = false,
                modifier = Modifier.focusRequester(save),
                onClick = { onSave(draft) },
            )
            TvChip(
                label = stringResource(R.string.tv_settings_clear),
                isSelected = false,
                onClick = onClear,
            )
            TvChip(
                label = stringResource(R.string.tv_settings_tmdb_open),
                isSelected = false,
                onClick = { openLink(context, TMDB_API_KEY_URL) },
            )

            // The service is the only thing that can say whether a key works, so the answer
            // is reported rather than guessed at from its shape.
            val message = when (check) {
                TmdbCheck.Checking -> R.string.tv_settings_tmdb_checking
                TmdbCheck.Accepted -> R.string.tv_settings_tmdb_accepted
                TmdbCheck.Rejected -> R.string.tv_settings_tmdb_rejected
                TmdbCheck.Cleared -> R.string.tv_settings_tmdb_cleared
                TmdbCheck.Idle -> null
            }
            message?.let {
                Text(
                    text = stringResource(it),
                    color = if (check == TmdbCheck.Rejected) {
                        MaterialTheme.colorScheme.error
                    } else {
                        Color.White.copy(alpha = 0.75f)
                    },
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/**
 * The catalogue scan: one control, and a running count of what it has learned.
 *
 * The count is on screen rather than a spinner because this takes the better part of an hour
 * on a large account, and an hour of spinner is indistinguishable from an hour of nothing
 * happening. It is also what tells a viewer they can leave — the numbers keep moving when
 * they come back, because the scan does not belong to this screen.
 */
@Composable
private fun MetadataScanRow(
    state: MetadataScanState,
    cachedTitles: Int?,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.width(LABEL_WIDTH)) {
            Text(
                text = stringResource(R.string.tv_settings_scan),
                color = Color.White,
                fontSize = 17.sp,
                lineHeight = 22.sp,
            )
            Text(
                text = stringResource(R.string.tv_settings_scan_detail),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }

        Spacer(modifier = Modifier.width(COLUMN_GAP))

        Column {
            val isWorking = state is MetadataScanState.Preparing || state is MetadataScanState.Running
            TvChip(
                label = stringResource(
                    if (isWorking) R.string.tv_settings_scan_stop else R.string.tv_settings_scan_start,
                ),
                isSelected = isWorking,
                onClick = {
                    when {
                        isWorking -> onCancel()
                        // A report has to be put away before the control offers a new scan,
                        // so a finished count is not replaced by a fresh zero on a stray
                        // press — on a remote, a stray press is the normal kind.
                        state !is MetadataScanState.Idle -> onDismiss()
                        else -> onStart()
                    }
                },
            )

            ScanProgressBar(state)

            scanMessage(state)?.let {
                Text(
                    text = it,
                    color = if (state is MetadataScanState.Stopped) {
                        MaterialTheme.colorScheme.error
                    } else {
                        Color.White.copy(alpha = 0.75f)
                    },
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // What is held right now, which is the number to read before switching the
            // television off and again after switching it back on.
            cachedTitles?.let { count ->
                Text(
                    text = stringResource(R.string.tv_settings_cached_titles, count),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/**
 * The bar, which is what a viewer across a room actually reads.
 *
 * The counts stay underneath it — from the sofa a bar says "how much longer" at a glance and
 * cannot say "61 of these matched nothing", and both are worth knowing. Indeterminate while
 * the work list is being built, because until it exists there is no denominator and a bar
 * pinned at either end would be a claim rather than a wait.
 *
 * A stopped or cancelled scan keeps its bar where it stopped: that is the picture of what
 * starting again will skip.
 */
@Composable
private fun ScanProgressBar(state: MetadataScanState) {
    val shape = RoundedCornerShape(4.dp)
    val barModifier = Modifier
        .padding(top = 12.dp)
        .width(BAR_WIDTH)
        .height(BAR_HEIGHT)
        .clip(shape)

    when {
        state is MetadataScanState.Preparing -> LinearProgressIndicator(
            modifier = barModifier,
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.20f),
        )

        else -> state.progressFraction?.let { fraction ->
            LinearProgressIndicator(
                progress = { fraction },
                modifier = barModifier,
                color = if (state is MetadataScanState.Stopped) {
                    MaterialTheme.colorScheme.error
                } else {
                    Color.White
                },
                trackColor = Color.White.copy(alpha = 0.20f),
                // No gap and no stop mark: at three metres they read as flecks of dirt on
                // the panel rather than as parts of a control.
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun scanMessage(state: MetadataScanState): String? = when (state) {
    MetadataScanState.Idle -> null
    MetadataScanState.Preparing -> stringResource(R.string.tv_settings_scan_preparing)
    is MetadataScanState.Running ->
        stringResource(R.string.tv_settings_scan_progress, state.done, state.total, state.found)

    is MetadataScanState.Finished ->
        stringResource(R.string.tv_settings_scan_finished, state.found, state.missing)

    is MetadataScanState.Cancelled ->
        stringResource(R.string.tv_settings_scan_cancelled, state.found)

    // Named rather than vague, because the three refusals need three different responses
    // from the viewer: wait, fix the key, or check the network.
    is MetadataScanState.Stopped -> stringResource(
        when (state.reason) {
            ScanRefusal.RATE_LIMITED -> R.string.tv_settings_scan_rate_limited
            ScanRefusal.KEY_REJECTED -> R.string.tv_settings_scan_key_rejected
            ScanRefusal.UNAVAILABLE -> R.string.tv_settings_scan_unavailable
        },
        state.found,
    )
}

/**
 * One category, with the two edits the phone offers: hide it, or rename it.
 *
 * The rename is local and the provider's own title stays the key, so the edit reattaches
 * after every refresh rather than being lost with the ids.
 */
/**
 * The category editor: a room you enter, not a list you walk through.
 *
 * It was a scrollable box among the settings rows, and the report was that walking past it cost
 * as many presses as it had categories — two hundred on a real panel — for a viewer on their way
 * to the row underneath. A region that has to be traversed to be left is a region that charges
 * everybody for what only one of them wanted.
 *
 * So it is shut by default and says what it holds. One press opens it, one Back closes it, and
 * a viewer who is not editing categories passes it in a single press like every other row.
 *
 * **A scrollable region inside a scrollable screen must hand focus back at its edges** or the
 * remote is stuck inside it forever — the worst failure this app can have, since a viewer's only
 * way out is to kill it. There are two ways out of this one: Back, which is a [BackHandler]
 * rather than a key interception because the dispatcher gives the most recently registered
 * handler the key first — exactly the precedence wanted over the one closing the screen — and
 * simply walking off either end, which shuts the box behind you.
 *
 * **Measured rather than argued**: `TvCategoryBoxFocusEscapeTest` drives this shape and asserts
 * both that the shut box is left in one press and that the open one keeps focus inside, with
 * three hundred categories where the list has not composed the rows past the viewport. Four
 * previous television focus questions in this project were answered by confident reasoning and
 * all four were wrong.
 */
@Composable
internal fun CategoryBox(
    categories: List<Category>,
    kind: MediaKind,
    onToggleHidden: (Category) -> Unit,
    onRename: (Category, String?) -> Unit,
    onMove: (Category, Int) -> Unit,
) {
    // Switching kind closes the box. The list underneath is a different list, and reopening is
    // one press — cheaper than landing focus somewhere in a list that has just been replaced.
    var isOpen by remember(kind) { mutableStateOf(false) }

    /*
     * Two ways out, and they want different things done with the focus.
     *
     * Back is a viewer saying "I am finished here", and focus belongs back on the box — a screen
     * with nothing focused is a screen a remote cannot move on. Walking off the end is a viewer
     * already on their way somewhere, and grabbing them back would be the box refusing to be
     * left. So the flag records which happened, and the effect below only pulls focus for the
     * first.
     */
    var focusReturns by remember { mutableStateOf(false) }
    var focusIsInside by remember { mutableStateOf(false) }

    val shape = RoundedCornerShape(8.dp)
    val rows = remember { FocusRequester() }
    val summary = remember { FocusRequester() }

    BackHandler(enabled = isOpen) {
        focusReturns = true
        isOpen = false
    }

    // Whichever stage has just appeared takes the focus. Without this the node focus was on has
    // left the composition and the remote is holding a screen with nothing focused on it.
    //
    // A frame is waited for first, and it is load-bearing: a `LaunchedEffect` runs when the
    // composition is applied, which is before the lazy list has laid out a single row. Asking for
    // focus at that point is asking for a node that does not exist yet, and `tryRequestFocus`
    // swallows the failure — so the box opened and focus stayed on the settings row underneath.
    // Measured by `TvCategoryBoxFocusEscapeTest`.
    LaunchedEffect(isOpen) {
        withFrameNanos { }
        when {
            isOpen -> rows.tryRequestFocus()
            focusReturns -> {
                summary.tryRequestFocus()
                focusReturns = false
            }
        }
    }

    if (!isOpen) {
        CategorySummary(
            categories = categories,
            shape = shape,
            onOpen = { isOpen = true },
            modifier = Modifier.focusRequester(summary),
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BOX_MIN_HEIGHT, max = BOX_MAX_HEIGHT)
            .border(2.dp, Color.White.copy(alpha = 0.55f), shape)
            .clip(shape)
            /*
             * Walking off the end shuts the box behind you.
             *
             * Trapping focus inside it was tried first and is what `FocusProperties.onExit`
             * exists for. It did not hold in a lazy list, and it was the wrong thing to want
             * anyway: a region the D-pad enters and cannot leave is the worst failure this app
             * can have, and one held shut by an experimental API is a bad bet on top of that.
             *
             * So the box is left the way every other region is left — by walking out of it — and
             * it closes itself when that happens rather than standing open behind a viewer who
             * has moved on. Back closes it too, and that one puts focus back on the box.
             *
             * The `focusIsInside` latch is what stops it closing the instant it opens: at that
             * moment focus has not arrived yet, and `hasFocus` is legitimately false.
             */
            .onFocusChanged { state ->
                if (state.hasFocus) {
                    focusIsInside = true
                } else if (focusIsInside) {
                    focusIsInside = false
                    isOpen = false
                }
            }
            .focusGroup()
            .padding(horizontal = BOX_PADDING_HORIZONTAL, vertical = BOX_PADDING_VERTICAL),
    ) {
        item {
            Text(
                text = stringResource(R.string.tv_settings_category_leave),
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        itemsIndexed(
            items = categories,
            // not display text: a lazy-list key, so switching kind cannot reuse a row's state.
            key = { _, category -> "${kind.name}-${category.title}" },
        ) { index, category ->
            CategoryEditRow(
                category = category,
                onToggleHidden = { onToggleHidden(category) },
                onRename = { onRename(category, it) },
                onMoveUp = { onMove(category, -1) }.takeIf { index > 0 },
                onMoveDown = { onMove(category, 1) }.takeIf { index < categories.lastIndex },
                firstControl = rows.takeIf { index == 0 },
                modifier = Modifier.staysInSight(index),
            )
        }
    }
}

/** What the shut box says: how many categories there are, how many are hidden, and how to edit. */
@Composable
private fun CategorySummary(
    categories: List<Category>,
    shape: RoundedCornerShape,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val hidden = categories.count { it.isHidden }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SUMMARY_HEIGHT)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = Color.White.copy(alpha = if (isFocused) 1f else 0.18f),
                shape = shape,
            )
            .clip(shape)
            // `clickable` is the focus target as well as the press target. An explicit
            // `focusable()` in front of it makes a second one, and then the node a remote
            // focuses is the outer of the two while the key handling sits on the inner — so the
            // box takes focus and centre does nothing. Measured, by this file.
            .clickable(interactionSource = interactionSource, indication = null, onClick = onOpen)
            .padding(horizontal = BOX_PADDING_HORIZONTAL, vertical = BOX_PADDING_VERTICAL),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (categories.isEmpty()) {
                stringResource(R.string.tv_settings_category_empty)
            } else {
                stringResource(R.string.tv_settings_category_summary, categories.size, hidden)
            },
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 16.sp,
            modifier = Modifier.width(LABEL_WIDTH),
        )

        Spacer(modifier = Modifier.width(COLUMN_GAP))

        // Not a chip. The whole row is the target, so a second focusable inside it would be a
        // second press for nothing — and the box is opened by pressing what is focused.
        Text(
            text = stringResource(R.string.tv_settings_category_enter),
            color = Color.White.copy(alpha = if (isFocused) 0.9f else 0.5f),
            fontSize = 14.sp,
        )
    }
}

@Composable
@Suppress("LongParameterList")
private fun CategoryEditRow(
    category: Category,
    onToggleHidden: () -> Unit,
    onRename: (String?) -> Unit,
    /** Null at the top of the list, where there is nowhere to go. */
    onMoveUp: (() -> Unit)?,
    /** Null at the bottom, likewise. */
    onMoveDown: (() -> Unit)?,
    /**
     * Put on the pencil, which is the first thing a remote can land on in this row.
     *
     * The box asks the *first row* for focus when it opens, and it has to be a real focusable
     * that is asked. A requester on the list itself, or on this row's `Column`, addresses a focus
     * group — and a group asked to take focus before its lazy children have been laid out
     * searches an empty subtree and quietly does nothing.
     */
    firstControl: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    // Editing is opened, not always present.
    //
    // Every category used to carry its own text field, so a source with two hundred
    // categories was two hundred input boxes stacked down the screen — visually heavy, and
    // slow to walk past with a remote when all you wanted was to hide one. The pencil is a
    // single focusable that reveals the field when you press it.
    var isEditing by remember(category.title) { mutableStateOf(false) }
    var draft by remember(category.title) { mutableStateOf(category.customName.orEmpty()) }

    Column(modifier = modifier.padding(vertical = ROW_SPACING)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.width(LABEL_WIDTH)) {
                Text(
                    text = category.displayTitle,
                    color = Color.White.copy(alpha = if (category.isHidden) 0.4f else 0.9f),
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // Only when a rename is in force, so the row stays one line for the many
                // categories nobody has touched.
                if (category.customName != null) {
                    Text(
                        text = category.title,
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.width(COLUMN_GAP))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconChip(
                    icon = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.tv_settings_rename_field),
                    isActive = isEditing,
                    onClick = { isEditing = !isEditing },
                    modifier = firstControl?.let { Modifier.focusRequester(it) } ?: Modifier,
                )
                TvChip(
                    label = stringResource(
                        if (category.isHidden) R.string.tv_settings_show else R.string.tv_settings_hide,
                    ),
                    isSelected = category.isHidden,
                    onClick = onToggleHidden,
                )

                MoveArrows(onMoveUp = onMoveUp, onMoveDown = onMoveDown)
            }
        }

        if (isEditing) {
            Row(
                modifier = Modifier.padding(start = LABEL_WIDTH + COLUMN_GAP, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TvTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = stringResource(R.string.tv_settings_rename_field),
                    isLast = true,
                    modifier = Modifier.width(RENAME_WIDTH),
                )
                TvChip(
                    label = stringResource(R.string.tv_settings_apply),
                    isSelected = false,
                    // A blank rename means "use the provider name", which is also how the
                    // override row is removed rather than left saying nothing.
                    onClick = {
                        onRename(draft.ifBlank { null })
                        isEditing = false
                    },
                )
            }
        }
    }
}

/**
 * Scrolls the box after a row that is moved while it has the remote (`BUG-133`).
 *
 * A list scrolls to what the remote goes to, and here the remote stays where it is and the row goes. Past the edge of
 * the box it was moved on by presses that nothing on the screen answered.
 */
@Composable
private fun Modifier.staysInSight(index: Int): Modifier {
    val row = remember { BringIntoViewRequester() }
    var hasRemote by remember { mutableStateOf(false) }

    LaunchedEffect(index) {
        // The list is laid out in its new order first.
        withFrameNanos { }
        if (hasRemote) row.bringIntoView()
    }
    return bringIntoViewRequester(row).onFocusChanged { hasRemote = it.hasFocus }
}

/**
 * The arrows that move a category, which move themselves with it.
 *
 * Drawn only where there is somewhere to go. A control that takes a press and does nothing is worse on a remote than a
 * control that is not there: the viewer cannot see it is disabled from three metres, so they press it twice.
 *
 * **The one that has the remote stays until the other has it** (`BUG-133`). A category that has just been moved to the
 * top has no way up any more, and an arrow that went with the remote on it took the remote out of the box, which shut.
 */
@Composable
private fun MoveArrows(onMoveUp: (() -> Unit)?, onMoveDown: (() -> Unit)?) {
    val up = remember { FocusRequester() }
    val down = remember { FocusRequester() }
    var upHasRemote by remember { mutableStateOf(false) }
    var downHasRemote by remember { mutableStateOf(false) }

    LaunchedEffect(onMoveUp == null, onMoveDown == null) {
        if (onMoveUp == null && upHasRemote) down.insistOnFocus()
        if (onMoveDown == null && downHasRemote) up.insistOnFocus()
    }

    if (onMoveUp != null || upHasRemote) {
        IconChip(
            icon = Icons.Filled.KeyboardArrowUp,
            contentDescription = stringResource(R.string.tv_settings_move_up),
            isActive = false,
            onClick = { onMoveUp?.invoke() },
            modifier = Modifier.focusRequester(up).onFocusChanged { upHasRemote = it.isFocused },
        )
    }
    if (onMoveDown != null || downHasRemote) {
        IconChip(
            icon = Icons.Filled.KeyboardArrowDown,
            contentDescription = stringResource(R.string.tv_settings_move_down),
            isActive = false,
            onClick = { onMoveDown?.invoke() },
            modifier = Modifier.focusRequester(down).onFocusChanged { downHasRemote = it.isFocused },
        )
    }
}

/** A square control carrying an icon rather than a word. Same focus treatment as a chip. */
@Composable
private fun IconChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Box(
        modifier = modifier
            .size(38.dp)
            .background(
                color = if (isActive) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (isFocused || isActive) 1f else 0.6f),
            modifier = Modifier.size(19.dp),
        )
    }
}

/** Export and import, and whatever the last attempt had to say about itself. */
@Composable
private fun BackupRow(state: BackupUiState, onExport: () -> Unit, onImport: () -> Unit) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.width(LABEL_WIDTH)) {
                Text(
                    text = stringResource(R.string.tv_settings_backup_label),
                    color = Color.White,
                    fontSize = 17.sp,
                )
                Text(
                    text = stringResource(R.string.tv_settings_backup_detail),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvChip(
                    label = stringResource(R.string.tv_settings_export),
                    isSelected = false,
                    onClick = onExport,
                )
                TvChip(
                    label = stringResource(R.string.tv_settings_import),
                    isSelected = false,
                    onClick = onImport,
                )
            }
        }

        backupMessage(state)?.let {
            Text(
                text = it,
                color = if (state is BackupUiState.Failed || state is BackupUiState.ImportRejected) {
                    MaterialTheme.colorScheme.error
                } else {
                    Color.White.copy(alpha = 0.75f)
                },
                fontSize = 14.sp,
                modifier = Modifier.padding(start = LABEL_WIDTH, top = 8.dp),
            )
        }
    }
}

@Composable
private fun backupMessage(state: BackupUiState): String? = when (state) {
    BackupUiState.Idle -> null
    BackupUiState.Working -> stringResource(R.string.tv_settings_backup_working)
    is BackupUiState.Exported -> stringResource(R.string.tv_settings_backup_exported, state.byteCount)
    is BackupUiState.Imported -> stringResource(
        R.string.tv_settings_backup_imported,
        state.sourcesRestored,
        state.favoritesRestored,
    )
    // Names both versions rather than failing vaguely, as the phone's wording does — a
    // viewer who is told only "wrong format" has nothing to act on.
    is BackupUiState.ImportRejected -> stringResource(
        R.string.tv_settings_backup_rejected,
        state.fileVersion,
        state.supportedVersion,
    )
    BackupUiState.Failed -> stringResource(R.string.tv_settings_backup_failed)
}

/**
 * The two switches that decide what the catalogue *is* rather than how it looks.
 *
 * Its own function because `TvSettingsScreen` is one long `LazyColumn` and detekt counts every
 * branch in it: two more rows was the press that took it over the complexity threshold. The
 * boundary is a real one — everything here changes what a query returns.
 */
@Suppress("LongParameterList")
private fun LazyListScope.catalogueSettings(
    showLiveInSearch: Boolean,
    onShowLiveInSearch: (Boolean) -> Unit,
    mergeDuplicateTitles: Boolean,
    onMergeDuplicateTitles: (Boolean) -> Unit,
    mergeCategories: Boolean,
    onMergeCategories: (Boolean) -> Unit,
) {
    item { SectionHeading(stringResource(R.string.tv_settings_search)) }

    item {
        OptionRow(
            label = stringResource(R.string.tv_settings_search_live),
            description = stringResource(R.string.tv_settings_search_live_detail),
            options = listOf(false, true),
            selected = showLiveInSearch,
            labelFor = { stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off) },
            onSelect = onShowLiveInSearch,
        )
    }

    item {
        OptionRow(
            label = stringResource(R.string.tv_settings_merge_titles),
            description = stringResource(R.string.tv_settings_merge_titles_detail),
            options = listOf(false, true),
            selected = mergeDuplicateTitles,
            labelFor = { stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off) },
            onSelect = onMergeDuplicateTitles,
        )
    }

    /*
     * Absent rather than disabled while merging is off (`029` #3).
     *
     * Collapsing the shelves without merging the copies gives one grid in which every film appears
     * four times in a row, which is the worst of both settings — so the row only exists once the
     * setting it depends on is on. A chip that is drawn and does nothing is the sort of control
     * this project has deleted nine of.
     */
    if (mergeDuplicateTitles) {
        item {
            OptionRow(
                label = stringResource(R.string.tv_settings_merge_categories),
                description = stringResource(R.string.tv_settings_merge_categories_detail),
                options = listOf(false, true),
                selected = mergeCategories,
                labelFor = { stringResource(if (it) R.string.tv_settings_on else R.string.tv_settings_off) },
                onSelect = onMergeCategories,
            )
        }
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text.uppercase(),
        color = Color.White.copy(alpha = 0.45f),
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.6.sp,
        modifier = Modifier.padding(top = 26.dp, bottom = 10.dp),
    )
}

/**
 * One setting: a name on the left, its choices as a row of chips on the right.
 *
 * Every choice is on screen rather than behind a dialog, because a remote opening a dialog
 * to pick one of four values is three presses where one will do, and because seeing the
 * alternatives is most of how a viewer understands what a setting means. Up and down move
 * between settings; left and right move between the values of one.
 */
@Composable
private fun <T> OptionRow(
    label: String,
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    description: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        // Top, not centre. A two-line description used to centre itself against the chips,
        // so the chips landed beside the middle of the sentence and read as part of it.
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.width(LABEL_WIDTH)) {
            Text(text = label, color = Color.White, fontSize = 17.sp, lineHeight = 22.sp)
            description?.let {
                Text(
                    text = it,
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(COLUMN_GAP))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.focusGroup(),
        ) {
            options.forEach { option ->
                TvChip(
                    label = labelFor(option),
                    isSelected = option == selected,
                    onClick = { onSelect(option) },
                )
            }
        }
    }
}

/**
 * The writing systems a viewer does not read (INC-F14).
 *
 * Every script on screen at once, like [OptionRow], and for the same reason — but several
 * can be on rather than one, so these are toggles rather than a choice. They wrap onto a
 * second line because ten chips do not fit across a television beside a label, and the
 * D-pad walks the grid the wrapping makes.
 *
 * Phrased as a subtraction: nothing is hidden until the viewer hides it, and favourites are
 * never filtered. A viewer who cannot find something gets one control that undoes all of it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptRow(hidden: Set<TitleScript>, onToggle: (TitleScript) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.width(LABEL_WIDTH)) {
            Text(
                text = stringResource(R.string.tv_settings_scripts),
                color = Color.White,
                fontSize = 17.sp,
                lineHeight = 22.sp,
            )
            Text(
                text = stringResource(R.string.tv_settings_scripts_description),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }

        Spacer(modifier = Modifier.width(COLUMN_GAP))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.focusGroup(),
        ) {
            TitleScript.offered.forEach { script ->
                TvChip(
                    label = stringResource(script.labelRes()),
                    isSelected = script in hidden,
                    onClick = { onToggle(script) },
                )
            }
        }
    }
}

/** Named for what a viewer calls it, not for the Unicode block. */
private fun TitleScript.labelRes(): Int = when (this) {
    TitleScript.Latin -> R.string.tv_settings_script_latin
    TitleScript.Arabic -> R.string.tv_settings_script_arabic
    TitleScript.Hebrew -> R.string.tv_settings_script_hebrew
    TitleScript.Cyrillic -> R.string.tv_settings_script_cyrillic
    TitleScript.Greek -> R.string.tv_settings_script_greek
    TitleScript.Han -> R.string.tv_settings_script_han
    TitleScript.Kana -> R.string.tv_settings_script_kana
    TitleScript.Hangul -> R.string.tv_settings_script_hangul
    TitleScript.Devanagari -> R.string.tv_settings_script_devanagari
    TitleScript.Thai -> R.string.tv_settings_script_thai
}

/**
 * A row that leads somewhere rather than setting a value.
 *
 * Laid out exactly like [OptionRow] — the same names column, the same gap, the same chip — so
 * that "go here" and "choose this" read as one list to a viewer walking down it with a
 * remote, rather than as two kinds of thing that happen to share a screen.
 */
@Composable
internal fun ActionRow(
    label: String,
    description: String,
    action: String,
    onClick: () -> Unit,
    landing: FocusRequester? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.width(LABEL_WIDTH)) {
            Text(text = label, color = Color.White, fontSize = 17.sp, lineHeight = 22.sp)
            Text(
                text = description,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }

        Spacer(modifier = Modifier.width(COLUMN_GAP))

        TvChip(
            label = action,
            isSelected = false,
            onClick = onClick,
            modifier = if (landing != null) Modifier.focusRequester(landing) else Modifier,
        )
    }
}

/**
 * A required sentence about a service, under the control that switches it on.
 *
 * Dimmer than a description and not focusable: it is a condition of use rather than something
 * to act on, and a focus stop on unactionable text costs a press every time somebody walks past
 * it. That is the opposite call from the licence rows, and for the opposite reason — those are
 * below the fold and unreachable without focus, and this is a single line that is already on
 * screen next to what it describes.
 */
@Composable
private fun Attribution(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.45f),
        fontSize = 12.sp,
        lineHeight = 17.sp,
        modifier = Modifier.width(LABEL_WIDTH).padding(bottom = 6.dp),
    )
}

/** The names column. Wide enough for a two-line description without crowding it. */
internal val LABEL_WIDTH = 400.dp

/** Air between the names and their controls. Without it the two columns read as one. */
internal val COLUMN_GAP = 40.dp
private val FIELD_WIDTH = 460.dp

/** As wide as the chips it sits under, so the two read as one control rather than two. */
private val BAR_WIDTH = 420.dp

/** Thick enough to read from a sofa. A 4dp bar is a hairline at three metres. */
private val BAR_HEIGHT = 10.dp
private val RENAME_WIDTH = 320.dp

/** Tall enough to be worth opening, short enough that the open box still has a screen behind it. */
private val BOX_MIN_HEIGHT = 220.dp
private val BOX_MAX_HEIGHT = 420.dp

/** The shut box is one row of the settings list and is sized like one. */
private val SUMMARY_HEIGHT = 64.dp

/**
 * Air inside the box's border.
 *
 * There was none: a category's name started at the border and its chips ended on it, which on a
 * panel with overscan put both within a few pixels of the screen edge.
 */
private val BOX_PADDING_HORIZONTAL = 16.dp
private val BOX_PADDING_VERTICAL = 12.dp

/** Between one category and the next. At 2dp the rows read as a single block of text. */
private val ROW_SPACING = 6.dp

private const val MBPS = 1_000_000
private const val BACKUP_MIME_TYPE = "application/json"
private const val BACKUP_FILE_NAME = "quiblo-backup.json"
private const val ANY_MIME_TYPE = "*/*"

/**
 * The last playback failures on this television, and whose side each was on (`FEAT-035`).
 *
 * The television's error screen has no **Copy details** — there is nowhere on it to paste — so
 * this is where a viewer reads the evidence back, or photographs it for whoever they report it to.
 * Memory only, like the phone's.
 */
private fun LazyListScope.playbackLogSection(entries: List<Diagnosis>) {
    item { SectionHeading(stringResource(R.string.tv_settings_playback_log)) }
    item { Attribution(stringResource(R.string.tv_settings_playback_log_detail)) }

    if (entries.isEmpty()) {
        item { PlaybackLogRow(entry = null) }
    } else {
        items(entries, key = { it.atEpochMillis }) { PlaybackLogRow(entry = it) }
    }
}

/**
 * One failure, or the sentence saying there are none.
 *
 * Focusable for the reason [LicenseRow] is: on a television, moving focus is how a list scrolls,
 * and a row that never takes it is a row the remote cannot bring on screen.
 */
@Composable
private fun PlaybackLogRow(entry: Diagnosis?) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (isFocused) Color.White.copy(alpha = 0.10f) else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
            )
            .focusable(interactionSource = interactionSource)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (entry == null) {
            Text(
                text = stringResource(R.string.tv_settings_playback_log_empty),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 15.sp,
            )
            return@Column
        }
        Text(
            text = formatLogTime(entry.atEpochMillis) + " · " + entry.title,
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Icon(
                imageVector = entry.verdict.side.icon(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(entry.verdict.side.labelRes()) + " — " + entry.headline(),
                color = Color.White,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            text = entry.details,
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun formatLogTime(epochMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochMillis))

/**
 * Settings → Manage profiles (`FEAT-039`): everybody with a profile, to rename, re-face or delete.
 *
 * Expanded into this list, like the licences, rather than pushed onto a screen of its own — a
 * second scrolling surface is the shape that traps a remote. The profile being edited becomes the
 * chooser's own editor in place, so there is one editor and one set of words on the television.
 *
 * Guest is not listed: it is a session rather than somebody, and it ends by leaving.
 */
@Suppress("LongParameterList")
private fun LazyListScope.manageProfiles(
    profiles: List<Profile>,
    isOpen: Boolean,
    onToggle: () -> Unit,
    editingId: Long?,
    onEdit: (Profile?) -> Unit,
    profilesViewModel: ProfilesViewModel,
) {
    val named = profiles.filterNot { it.isGuest }
    if (named.isEmpty()) return

    item {
        ActionRow(
            label = stringResource(R.string.tv_settings_profiles_manage),
            description = stringResource(R.string.tv_settings_profiles_manage_detail),
            action = stringResource(
                if (isOpen) R.string.tv_settings_profiles_hide else R.string.tv_settings_profiles_show,
            ),
            onClick = onToggle,
        )
    }

    if (!isOpen) return

    items(named, key = { "profile-${it.id}" }) { profile ->
        if (profile.id == editingId) {
            Box(modifier = Modifier.padding(vertical = 12.dp)) {
                TvEditProfile(
                    profile = profile,
                    onSave = { name, avatar ->
                        if (name.trim() != profile.name) profilesViewModel.rename(profile, name)
                        if (avatar != profile.avatar) profilesViewModel.setAvatar(profile, avatar)
                        onEdit(null)
                    },
                    onDelete = {
                        profilesViewModel.delete(profile)
                        onEdit(null)
                    },
                    onCancel = { onEdit(null) },
                )
            }
        } else {
            ActionRow(
                label = profile.name,
                description = stringResource(R.string.tv_profile_manage_hint),
                action = stringResource(R.string.tv_settings_profiles_edit),
                onClick = { onEdit(profile) },
            )
        }
    }
}
