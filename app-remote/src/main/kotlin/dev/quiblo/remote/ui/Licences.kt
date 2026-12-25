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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.quiblo.designsystem.THIRD_PARTY_LICENSES
import dev.quiblo.designsystem.openLink
import dev.quiblo.remote.BuildConfig
import dev.quiblo.remote.R

/** What this app is under, and what it is built with (AC-LEGAL-03). */
@Composable
internal fun Licences() {
    val context = LocalContext.current
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Paragraph(stringResource(R.string.licences_body, BuildConfig.VERSION_NAME)) }
        item {
            OutlinedButton(onClick = { openLink(context, SOURCE_CODE) }) {
                Text(stringResource(R.string.licences_source))
            }
            Quiet(SOURCE_CODE)
        }
        item { Text(stringResource(R.string.licences_others), style = MaterialTheme.typography.titleMedium) }
        items(THIRD_PARTY_LICENSES, key = { it.coordinates }) { entry ->
            Column {
                Text(entry.name, style = MaterialTheme.typography.titleSmall)
                Quiet("${entry.coordinates}\n${entry.license}\n${entry.url}")
            }
        }
    }
}

private const val SOURCE_CODE = "https://github.com/quiblo-iptv/quiblo-app"
