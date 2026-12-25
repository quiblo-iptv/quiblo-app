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

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.feature.remote.RemoteScreen
import dev.quiblo.remote.R
import dev.quiblo.remote.link.NEARBY_PERMISSIONS
import dev.quiblo.remote.link.RemoteLink
import dev.quiblo.remote.link.Step
import dev.quiblo.remote.link.mayUseBluetooth
import org.koin.compose.koinInject

private enum class Page { QUIBLOS, KEYBOARD, LICENCES }

/** The whole app: what is near, then the remote of the one that was chosen. */
@Composable
internal fun RemoteApp(link: RemoteLink = koinInject()) {
    var page by rememberSaveable { mutableStateOf(Page.QUIBLOS) }
    BackHandler(enabled = page != Page.QUIBLOS) { page = Page.QUIBLOS }
    val screen = Modifier
        .fillMaxSize()
        .safeDrawingPadding()
    when (page) {
        Page.QUIBLOS -> Quiblos(
            link = link,
            onAsk = { page = if (it == Ask.KEYBOARD) Page.KEYBOARD else Page.LICENCES },
            modifier = screen,
        )
        // The other kind of Bluetooth, and the two are never on at once.
        Page.KEYBOARD -> TitledPage(stringResource(R.string.keyboard_title), { page = Page.QUIBLOS }, screen) {
            RemoteScreen()
        }
        Page.LICENCES -> TitledPage(stringResource(R.string.licences_title), { page = Page.QUIBLOS }, screen) {
            Licences()
        }
    }
}

@Composable
private fun Quiblos(link: RemoteLink, onAsk: (Ask) -> Unit, modifier: Modifier) {
    val state by link.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var wasRefused by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        wasRefused = !context.mayUseBluetooth()
        link.restart()
    }
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    LifecycleStartEffect(link) {
        link.open()
        onStopOrDispose { link.close() }
    }
    BackHandler(enabled = state.step !is Step.Looking) { link.leave() }

    val page = modifier.padding(horizontal = 20.dp, vertical = 12.dp)
    when (val step = state.step) {
        is Step.Looking -> FindPage(
            state = state,
            wasRefused = wasRefused,
            onAsk = {
                when (it) {
                    Ask.PERMISSION -> permission.launch(NEARBY_PERMISSIONS)
                    Ask.SYSTEM_SETTINGS -> system.launch(context.appSettings())
                    Ask.BLUETOOTH -> system.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    Ask.KEYBOARD, Ask.LICENCES -> onAsk(it)
                }
            },
            onChoose = link::choose,
            onForget = link::forget,
            modifier = page,
        )
        is Step.Connecting -> ConnectingPage(step.name, onCancel = link::leave, modifier = page)
        is Step.Comparing -> ComparePage(step, onYes = link::confirm, onNo = link::leave, modifier = page)
        is Step.Connected -> PadPage(
            name = step.name,
            buttons = step.buttons,
            onPress = link::press,
            onType = link::type,
            onLeave = link::leave,
            modifier = page,
        )
    }
}

private fun Context.appSettings() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
