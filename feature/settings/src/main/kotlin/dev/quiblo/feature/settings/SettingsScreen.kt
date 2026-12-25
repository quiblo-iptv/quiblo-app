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

package dev.quiblo.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.designsystem.THIRD_PARTY_LICENSES
import org.koin.androidx.compose.koinViewModel

/**
 * Settings, in two halves (`029` #6).
 *
 * **The split is the fix, not a tidy-up.** Every setting on this screen used to be app-wide while
 * favourites, resume points and hidden shelves were per profile — so a household had two people
 * who each had their own list and one shared theme, one shared set of hidden writing systems and
 * one shared idea of which shelves existed. Nothing on screen said which was which, and the answer
 * changed with the setting. Now everything a person chooses is filed under that person and sits
 * behind **Profile**; what is left on **App** is the television itself — the sources, the metadata
 * key, the backup file and whether this device asks about updates.
 *
 * Everything here does something. The screen previously offered theme, buffer, bitrate and
 * seek pickers that were wired to nothing at all; they are gone, and what replaces them is
 * backup (AC-DATA-01 → 04) and the licence list (AC-LEGAL-03).
 */
@Composable
fun SettingsScreen(
    onOpenRemote: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    val playerSettings by viewModel.playerSettings.collectAsStateWithLifecycle()
    val tmdbKey by viewModel.tmdbApiKey.collectAsStateWithLifecycle()
    val tmdbCheck by viewModel.tmdbCheck.collectAsStateWithLifecycle()
    val metadataScan by viewModel.metadataScan.collectAsStateWithLifecycle()
    val cachedTitles by viewModel.cachedTitleCount.collectAsStateWithLifecycle()
    val profilesViewModel: ProfilesViewModel = koinViewModel()
    val profilesState by profilesViewModel.uiState.collectAsStateWithLifecycle()
    val categoryKind by viewModel.selectedCategoryKind.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val hiddenScripts by viewModel.hiddenScripts.collectAsStateWithLifecycle()
    val channelLogosEnabled by viewModel.channelLogosEnabled.collectAsStateWithLifecycle()
    val mergeDuplicateTitles by viewModel.mergeDuplicateTitles.collectAsStateWithLifecycle()
    val mergeCategories by viewModel.mergeCategories.collectAsStateWithLifecycle()
    val hiddenTabs by viewModel.hiddenTabs.collectAsStateWithLifecycle()
    val checkUpdatesOnLaunch by viewModel.checkUpdatesOnLaunch.collectAsStateWithLifecycle()
    val playbackLogViewModel: PlaybackLogViewModel = koinViewModel()
    val playbackLog by playbackLogViewModel.entries.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // SAF, so the file lands wherever the user chooses and the app needs no storage
    // permission at all (AC-DATA-01).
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

    // Read through stringResource rather than context.getString so it re-resolves on a
    // locale or configuration change like every other string on the screen.
    val defaultFilename = stringResource(R.string.settings_backup_default_filename)

    /*
     * Which half is showing.
     *
     * `rememberSaveable`, so opening a file picker and coming back does not land the viewer on the
     * other tab. It is screen state rather than a setting: nobody's stored preferences include
     * which tab of the settings screen they last looked at.
     */
    var section by rememberSaveable { mutableStateOf(SettingsSection.PROFILE) }

    // Rename, change face, delete (`FEAT-039`). Screen state: nobody's preferences include an open dialog.
    var managingProfiles by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = section.ordinal) {
            SettingsSection.entries.forEach { entry ->
                Tab(
                    selected = entry == section,
                    onClick = { section = entry },
                    text = { Text(text = stringResource(entry.labelRes)) },
                )
            }
        }

        when (section) {
            SettingsSection.PROFILE -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            ) {
                // No title here: the host screen's app bar already shows one, and repeating it
                // reads as a rendering fault.
                cardItem {
                    ProfileCard(
                        name = profilesState.active?.name,
                        isGuest = profilesState.active?.isGuest == true,
                        onSwitch = profilesViewModel::switchProfile,
                        onManage = { managingProfiles = true }.takeIf { profilesState.profiles.any { !it.isGuest } },
                    )
                }

                cardItem {
                    AppearanceSettingsCard(
                        appearance = appearance,
                        onThemeMode = viewModel::setThemeMode,
                        onDynamicColor = viewModel::setDynamicColor,
                    )
                }

                cardItem {
                    TabVisibilitySettingsCard(
                        hidden = hiddenTabs,
                        onSetHidden = viewModel::setTabHidden,
                    )
                }

                cardItem {
                    PlaybackSettingsCard(
                        settings = playerSettings,
                        onSeekInterval = viewModel::setSeekInterval,
                        onBufferMode = viewModel::setBufferMode,
                        onMaxBitrate = viewModel::setMaxBitrate,
                    )
                }

                cardItem {
                    ScriptSettingsCard(
                        hidden = hiddenScripts,
                        onSetHidden = viewModel::setScriptHidden,
                        onShowEverything = viewModel::showEveryScript,
                    )
                }

                cardItem {
                    CategorySettingsCard(
                        selectedKind = categoryKind,
                        categories = categories,
                        onSelectKind = viewModel::selectCategoryKind,
                        onSetHidden = viewModel::setCategoryHidden,
                        onRename = viewModel::renameCategory,
                        onMove = viewModel::moveCategory,
                    )
                }

                cardItem {
                    DuplicateTitlesSettingsCard(
                        isEnabled = mergeDuplicateTitles,
                        onToggle = viewModel::setMergeDuplicateTitles,
                        isCategoriesMerged = mergeCategories,
                        onToggleCategories = viewModel::setMergeCategories,
                    )
                }

                cardItem {
                    ChannelLogoSettingsCard(
                        isEnabled = channelLogosEnabled,
                        onToggle = viewModel::setChannelLogosEnabled,
                    )
                }
            }

            SettingsSection.APP -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
            ) {
                cardItem { RemoteSettingsCard(onOpen = onOpenRemote) }

                cardItem {
                    BackupCard(
                        isWorking = backupState is BackupUiState.Working,
                        onExport = { exportLauncher.launch(defaultFilename) },
                        onImport = { importLauncher.launch(arrayOf(BACKUP_MIME_TYPE, ANY_MIME_TYPE)) },
                    )
                }

                cardItem {
                    MetadataSettingsCard(
                        savedKey = tmdbKey,
                        check = tmdbCheck,
                        onSave = viewModel::saveTmdbKey,
                        onClear = viewModel::clearTmdbKey,
                        scan = metadataScan,
                        cachedTitles = cachedTitles,
                        onStartScan = viewModel::startMetadataScan,
                        onCancelScan = viewModel::cancelMetadataScan,
                        onDismissScan = viewModel::dismissMetadataScan,
                    )
                }

                cardItem {
                    UpdateSettingsCard(
                        isEnabled = checkUpdatesOnLaunch,
                        onToggle = viewModel::setCheckUpdatesOnLaunch,
                    )
                }

                // The device section, because it is about this device: what failed on it, and why.
                cardItem {
                    PlaybackLogCard(
                        entries = playbackLog,
                        reportText = playbackLogViewModel::reportText,
                    )
                }

                cardItem {
                    LicensesCard()
                }
            }
        }
    }

    BackupResultDialog(state = backupState, onDismiss = viewModel::dismiss)

    if (managingProfiles) {
        ManageProfilesDialog(
            profiles = profilesState.profiles,
            onRename = profilesViewModel::rename,
            onSetAvatar = profilesViewModel::setAvatar,
            onDelete = profilesViewModel::delete,
            onDismiss = { managingProfiles = false },
        )
    }
}

/**
 * A settings card, with the gap that used to be a Spacer between it and the next one.
 *
 * The spacing is per card rather than `verticalArrangement` on the list. It was written when
 * the category rows were items of this same list and a uniform gap would have spaced several
 * hundred of them apart; they are back inside their own card now, so the two would agree —
 * but per-card spacing is still what says "this gap belongs between cards" rather than
 * "everything in this list is 16dp apart", and the next thing added at the top level will be
 * glad of the difference.
 */
private fun LazyListScope.cardItem(content: @Composable () -> Unit) = item {
    Box(modifier = Modifier.padding(bottom = 16.dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BackupCard(
    isWorking: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.settings_backup_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.settings_backup_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(onClick = onExport, enabled = !isWorking) {
                    Text(text = stringResource(R.string.settings_backup_export))
                }
                OutlinedButton(onClick = onImport, enabled = !isWorking) {
                    Text(text = stringResource(R.string.settings_backup_import))
                }
            }

            if (isWorking) {
                Text(
                    text = stringResource(R.string.settings_backup_working),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun LicensesCard() {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.settings_licenses_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.settings_licenses_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            OutlinedButton(onClick = { expanded = !expanded }) {
                Text(
                    text = stringResource(
                        if (expanded) R.string.settings_licenses_hide else R.string.settings_licenses_show,
                    ),
                )
            }

            if (expanded) {
                THIRD_PARTY_LICENSES.forEach { entry ->
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${entry.coordinates}\n${entry.license}\n${entry.url}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * Reports what an export or import actually did.
 *
 * An import that restores nothing gets its own message rather than a success count of
 * zero, because "0 sources restored" reads as a failure when it usually means the file
 * was already applied.
 */
@Composable
private fun BackupResultDialog(state: BackupUiState, onDismiss: () -> Unit) {
    val message = when (state) {
        BackupUiState.Idle, BackupUiState.Working -> return

        is BackupUiState.Exported -> stringResource(R.string.settings_backup_exported)

        BackupUiState.Failed -> stringResource(R.string.settings_backup_failed)

        is BackupUiState.ImportRejected -> stringResource(
            R.string.settings_backup_rejected,
            state.fileVersion,
            state.supportedVersion,
        )

        is BackupUiState.Imported -> importedMessage(state)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text = message) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.settings_backup_dismiss))
            }
        },
    )
}

@Composable
private fun importedMessage(state: BackupUiState.Imported): String {
    if (state.sourcesRestored == 0 && state.favoritesRestored == 0) {
        return stringResource(R.string.settings_backup_nothing_restored)
    }

    val sources = pluralStringResource(
        R.plurals.settings_backup_sources_restored,
        state.sourcesRestored,
        state.sourcesRestored,
    )
    val favorites = pluralStringResource(
        R.plurals.settings_backup_favorites_restored,
        state.favoritesRestored,
        state.favoritesRestored,
    )
    val credentials = if (state.credentialsNeeded.isEmpty()) {
        ""
    } else {
        "\n" + stringResource(
            R.string.settings_backup_credentials_needed,
            state.credentialsNeeded.joinToString(", "),
        )
    }

    return "$sources $favorites$credentials"
}

private const val BACKUP_MIME_TYPE = "application/json"

/** Some file pickers will not surface a .json written by another app under its own type. */
private const val ANY_MIME_TYPE = "*/*"
