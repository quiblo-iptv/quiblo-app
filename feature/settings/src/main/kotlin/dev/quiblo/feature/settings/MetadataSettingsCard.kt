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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.quiblo.core.data.MetadataScanState
import dev.quiblo.core.data.ScanRefusal
import dev.quiblo.core.data.progressFraction
import dev.quiblo.designsystem.TMDB_API_KEY_URL
import dev.quiblo.designsystem.openLink

/**
 * Optional film information from The Movie Database.
 *
 * Off unless the user pastes their own key, and off is the default. Quiblo ships no key:
 * one bundled into an open-source app is a shared credential anybody can extract, it would
 * be rate-limited across every install at once, and it would make every copy of the app
 * contact a third party whether its owner wanted that or not.
 *
 * The key is stored encrypted, alongside playlist passwords rather than beside the playback
 * preferences, because that is what it is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MetadataSettingsCard(
    savedKey: String?,
    check: TmdbCheck,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    scan: MetadataScanState,
    /** How many titles are cached, or null before the count has been made. */
    cachedTitles: Int?,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onDismissScan: () -> Unit,
) {
    var draft by remember(savedKey) { mutableStateOf(savedKey.orEmpty()) }
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.settings_metadata_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.settings_metadata_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                label = { Text(stringResource(R.string.settings_metadata_key)) },
                // Masked like any other credential. It identifies its owner to TMDB and is
                // rate-limited against them, so it does not belong on screen in a room.
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )

            // A flow, not a row. Three buttons side by side are wider than a phone's card, and a
            // row hands whatever is left to the last one — which drew *Get a key* one letter to a
            // line down the right edge. A button that does not fit goes to the next line whole.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Button(
                    onClick = { onSave(draft) },
                    enabled = check != TmdbCheck.Checking && draft.isNotBlank(),
                ) {
                    Text(stringResource(R.string.settings_metadata_save))
                }
                if (!savedKey.isNullOrBlank()) {
                    OutlinedButton(onClick = onClear) {
                        Text(stringResource(R.string.settings_metadata_clear))
                    }
                }
                // A field for a key nobody has is a dead end, and the page that makes one is
                // three clicks into a site nothing here links to. Nothing depends on it opening
                // — see [openLink] — and the summary above names the address in words.
                TextButton(onClick = { openLink(context, TMDB_API_KEY_URL) }) {
                    Text(stringResource(R.string.settings_metadata_get_key))
                }
            }

            CheckStatus(check = check, hasSavedKey = !savedKey.isNullOrBlank())

            // Only with a key. Without one there is nothing to ask, and a button that cannot
            // work is worse than an absent one.
            if (!savedKey.isNullOrBlank()) {
                CatalogueScan(
                    state = scan,
                    cachedTitles = cachedTitles,
                    onStart = onStartScan,
                    onCancel = onCancelScan,
                    onDismiss = onDismissScan,
                )
            }

            // TMDB's terms require this wording wherever their data is used.
            Text(
                text = stringResource(R.string.settings_metadata_attribution),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
}

/**
 * Looking up the whole catalogue at once, rather than a poster at a time as somebody browses.
 *
 * A progress bar and a count, because on a large playlist this is the better part of an hour
 * and a spinner for an hour says nothing. The scan does not belong to this screen — leaving
 * and coming back finds it where it is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogueScan(
    state: MetadataScanState,
    cachedTitles: Int?,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isWorking = state is MetadataScanState.Preparing || state is MetadataScanState.Running

    Column(modifier = Modifier.padding(top = 14.dp)) {
        Text(
            text = stringResource(R.string.settings_metadata_scan_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.settings_metadata_scan_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )

        // What the cache is holding, in one number. It answers the only question a viewer whose
        // scan appeared to vanish can otherwise not answer: whether it vanished.
        cachedTitles?.let { count ->
            Text(
                text = stringResource(R.string.settings_metadata_cached, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        // Indeterminate until the work list exists, because until then there is no
        // denominator and a bar at either end would be a claim rather than a wait. A stopped
        // scan keeps its bar where it stopped: that is the picture of what resuming skips.
        val barModifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)

        if (state is MetadataScanState.Preparing) {
            LinearProgressIndicator(modifier = barModifier)
        } else {
            state.progressFraction?.let { fraction ->
                LinearProgressIndicator(progress = { fraction }, modifier = barModifier)
            }
        }

        scanMessage(state)?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (state is MetadataScanState.Stopped) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            if (isWorking) {
                OutlinedButton(onClick = onCancel) {
                    Text(stringResource(R.string.settings_metadata_scan_stop))
                }
            } else {
                Button(onClick = onStart) {
                    Text(stringResource(R.string.settings_metadata_scan_start))
                }
                if (state !is MetadataScanState.Idle) {
                    OutlinedButton(onClick = onDismiss) {
                        Text(stringResource(R.string.settings_metadata_scan_dismiss))
                    }
                }
            }
        }
    }
}

@Composable
private fun scanMessage(state: MetadataScanState): String? = when (state) {
    MetadataScanState.Idle -> null
    MetadataScanState.Preparing -> stringResource(R.string.settings_metadata_scan_preparing)
    is MetadataScanState.Running ->
        stringResource(R.string.settings_metadata_scan_progress, state.done, state.total, state.found)

    is MetadataScanState.Finished ->
        stringResource(R.string.settings_metadata_scan_finished, state.found, state.missing)

    is MetadataScanState.Cancelled ->
        stringResource(R.string.settings_metadata_scan_cancelled, state.found)

    is MetadataScanState.Stopped -> stringResource(
        when (state.reason) {
            ScanRefusal.RATE_LIMITED -> R.string.settings_metadata_scan_rate_limited
            ScanRefusal.KEY_REJECTED -> R.string.settings_metadata_scan_key_rejected
            ScanRefusal.UNAVAILABLE -> R.string.settings_metadata_scan_unavailable
        },
        state.found,
    )
}

@Composable
private fun CheckStatus(check: TmdbCheck, hasSavedKey: Boolean) {
    val message = when (check) {
        TmdbCheck.Checking -> stringResource(R.string.settings_metadata_checking)
        TmdbCheck.Accepted -> stringResource(R.string.settings_metadata_accepted)
        TmdbCheck.Rejected -> stringResource(R.string.settings_metadata_rejected)
        TmdbCheck.Cleared -> stringResource(R.string.settings_metadata_cleared)
        TmdbCheck.Idle -> if (hasSavedKey) {
            stringResource(R.string.settings_metadata_on)
        } else {
            stringResource(R.string.settings_metadata_off)
        }
    }

    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = if (check == TmdbCheck.Rejected) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.padding(top = 10.dp),
    )
}
