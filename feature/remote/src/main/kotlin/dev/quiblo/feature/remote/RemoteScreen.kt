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

package dev.quiblo.feature.remote

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel

/**
 * This phone as the television's remote and keyboard, over Bluetooth (`FREEZE.md` Amendment 16).
 *
 * The one screen that asks for a Bluetooth permission, and it asks when its button is pressed rather than when it
 * opens, so that what the permission is for has been read first (AC-REMOTE-05).
 */
@Composable
fun RemoteScreen(modifier: Modifier = Modifier, viewModel: RemoteViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isUntypable by viewModel.isUntypable.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(context.mayUseBluetooth()) }
    var wasRefused by rememberSaveable { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        isAllowed = context.mayUseBluetooth()
        wasRefused = !isAllowed
    }
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.mayUseBluetooth()) viewModel.open()
    }
    LifecycleStartEffect(isAllowed) {
        isAllowed = context.mayUseBluetooth()
        if (isAllowed) viewModel.open()
        onStopOrDispose { viewModel.close() }
    }

    val page = modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(20.dp)
    if (!isAllowed) {
        AskForBluetooth(
            wasRefused = wasRefused,
            onAllow = { permission.launch(BLUETOOTH_PERMISSIONS) },
            onOpenSettings = { system.launch(context.appSettings()) },
            modifier = page,
        )
        return
    }
    when (val current = state) {
        is LinkState.Connected -> RemotePad(
            name = current.television.name,
            isUntypable = isUntypable,
            onPress = viewModel::press,
            onType = viewModel::type,
            modifier = page,
        )
        else -> Connect(
            state = current,
            onTurnOn = { system.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
            onBeFound = {
                system.launch(
                    Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                        .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, FOUND_SECONDS),
                )
            },
            onConnect = viewModel::connect,
            modifier = page,
        )
    }
}

@Composable
internal fun AskForBluetooth(
    wasRefused: Boolean,
    onAllow: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Paragraph(stringResource(R.string.remote_intro))
        Paragraph(stringResource(R.string.remote_permission))
        // Android stops asking after the second refusal and answers no by itself, so there has to be another way.
        if (wasRefused) {
            Paragraph(stringResource(R.string.remote_permission_refused))
            OutlinedButton(onClick = onOpenSettings) { Text(stringResource(R.string.remote_open_settings)) }
        }
        Button(onClick = onAllow) { Text(stringResource(R.string.remote_allow)) }
    }
}

@Composable
internal fun Connect(
    state: LinkState,
    onTurnOn: () -> Unit,
    onBeFound: () -> Unit,
    onConnect: (Television) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (state) {
            LinkState.Unsupported -> Paragraph(stringResource(R.string.remote_unsupported))
            LinkState.BluetoothOff -> {
                Paragraph(stringResource(R.string.remote_off))
                Button(onClick = onTurnOn) { Text(stringResource(R.string.remote_turn_on)) }
            }
            is LinkState.Waiting -> Waiting(state.known, onBeFound, onConnect)
            is LinkState.Connecting -> Wait(stringResource(R.string.remote_connecting, state.television.name))
            LinkState.Closed, is LinkState.Connected -> Wait(stringResource(R.string.remote_starting))
        }
    }
}

@Composable
private fun Waiting(known: List<Television>, onBeFound: () -> Unit, onConnect: (Television) -> Unit) {
    if (known.isNotEmpty()) {
        Heading(stringResource(R.string.remote_known))
        known.forEach { television ->
            OutlinedButton(onClick = { onConnect(television) }, modifier = Modifier.fillMaxWidth()) {
                Text(television.name)
            }
        }
    }
    Heading(stringResource(R.string.remote_new))
    Paragraph(stringResource(R.string.remote_step_one))
    Button(onClick = onBeFound) { Text(stringResource(R.string.remote_be_found)) }
    Paragraph(stringResource(R.string.remote_step_two))
    Paragraph(stringResource(R.string.remote_step_three))
}

@Composable
private fun Wait(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CircularProgressIndicator()
        Paragraph(text)
    }
}

@Composable
private fun Heading(text: String) = Text(text = text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Paragraph(text: String) = Text(text = text, style = MaterialTheme.typography.bodyLarge)

/** Long enough to find the Bluetooth page of a television with its own remote. */
private const val FOUND_SECONDS = 300

/** Before Android 12 there was nothing to ask for: declaring it was enough. */
private val BLUETOOTH_PERMISSIONS: Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
} else {
    emptyArray()
}

private fun Context.mayUseBluetooth(): Boolean =
    BLUETOOTH_PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

private fun Context.appSettings() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
