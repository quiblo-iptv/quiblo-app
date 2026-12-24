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

package dev.quiblo.feature.sources

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.data.HomeNetwork
import org.koin.compose.koinInject

/** Asks Android 17's question for whichever source is waiting for it. Once in each app, around everything. */
@Composable
fun AskForHomeNetwork(homeNetwork: HomeNetwork = koinInject()) {
    val isAsking by homeNetwork.isAsking.collectAsStateWithLifecycle()
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        homeNetwork.onAnswer()
    }
    LaunchedEffect(isAsking) {
        if (isAsking) question.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
}
