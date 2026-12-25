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

package dev.quiblo.tv.ui.sources

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import dev.quiblo.core.data.mayReachTheHome
import dev.quiblo.tv.R
import dev.quiblo.tv.setup.SetupForm
import dev.quiblo.tv.setup.SetupKey
import dev.quiblo.tv.setup.SetupServer
import dev.quiblo.tv.setup.homeAddress
import dev.quiblo.tv.setup.setupPage
import dev.quiblo.tv.ui.common.TvChip
import java.io.IOException
import java.net.InetAddress

/** What the code's place on the screen is showing. */
private sealed interface PhoneLink {

    data object Preparing : PhoneLink

    data class Ready(val link: String) : PhoneLink

    /** No home network, or none that a phone could follow to this television. */
    data object NoNetwork : PhoneLink

    /** Android 17 asks before an app may be reached from the same network, and the answer was no. */
    data object NotAllowed : PhoneLink
}

/**
 * Fill the form in on a phone, by way of a QR code (`FREEZE.md` Amendment 14).
 *
 * The server behind the code lives exactly as long as this is on the screen and the app is in front. Leaving
 * by any road ends it: Back, the other button, Home, or the form arriving.
 */
@Composable
internal fun TvPhoneSetup(
    focusRequester: FocusRequester,
    onForm: (SetupForm) -> Unit,
    onTypeInstead: () -> Unit,
    modifier: Modifier = Modifier,
    address: () -> InetAddress? = ::homeAddress,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val link = rememberPhoneLink(attempt, address, onForm)

    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        QrPanel((link as? PhoneLink.Ready)?.link)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.width(QR_TEXT_WIDTH)) {
            when (link) {
                PhoneLink.NoNetwork -> Line(stringResource(R.string.tv_setup_no_network))
                PhoneLink.NotAllowed -> Line(stringResource(R.string.tv_setup_not_allowed))
                else -> {
                    Line(stringResource(R.string.tv_setup_step_network))
                    Line(stringResource(R.string.tv_setup_step_scan))
                    Line(stringResource(R.string.tv_setup_step_save))
                    Line(stringResource(R.string.tv_setup_private), isQuiet = true)
                    // Android 17 and iOS keep a browser off the home network, and the browser does not say so.
                    Line(stringResource(R.string.tv_setup_page_blocked), isQuiet = true)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                TvChip(
                    label = stringResource(R.string.tv_setup_type_instead),
                    isSelected = true,
                    onClick = onTypeInstead,
                    modifier = Modifier.focusRequester(focusRequester),
                )
                if (link == PhoneLink.NoNetwork || link == PhoneLink.NotAllowed) {
                    TvChip(
                        label = stringResource(R.string.tv_consent_playlist_retry),
                        isSelected = false,
                        onClick = { attempt++ },
                    )
                }
            }
        }
    }
}

/** Runs the server while anybody is looking at the code, and hands on the form it receives. */
@Composable
private fun rememberPhoneLink(
    attempt: Int,
    addressOf: () -> InetAddress?,
    onForm: (SetupForm) -> Unit,
): PhoneLink {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val deliver by rememberUpdatedState(onForm)
    var link by remember { mutableStateOf<PhoneLink>(PhoneLink.Preparing) }
    var isAllowed by remember { mutableStateOf(context.mayReachTheHome()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        isAllowed = granted
        if (!granted) link = PhoneLink.NotAllowed
    }

    LaunchedEffect(attempt, isAllowed) {
        if (!isAllowed) {
            ask.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            return@LaunchedEffect
        }
        // One key for as long as the code is up, so an app switch does not lock out a page already open.
        val key = SetupKey.random()
        val page = setupPage(context.resources)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            link = PhoneLink.Preparing
            val address = addressOf()
            if (address == null) {
                link = PhoneLink.NoNetwork
                return@repeatOnLifecycle
            }
            try {
                deliver(SetupServer(page, key, address).receive { link = PhoneLink.Ready(it) })
            } catch (_: IOException) {
                // The network went while the server was starting or waiting.
                link = PhoneLink.NoNetwork
            }
        }
    }
    return link
}

/** The code for [text], or [instead] in its place while there is none. */
@Composable
internal fun QrPanel(text: String?, instead: String? = null) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(QR_SIZE)
            .background(
                color = if (text != null) Color.White else Color.White.copy(alpha = 0.06f),
                shape = RoundedCornerShape(12.dp),
            ),
    ) {
        if (text != null) {
            val description = stringResource(R.string.tv_setup_code_description)
            QrCode(
                text = text,
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = description },
            )
        } else if (instead != null) {
            Text(text = instead, color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Black on white whatever the theme: a camera reads the other way round only sometimes. */
@Composable
private fun QrCode(text: String, modifier: Modifier = Modifier) {
    val modules = remember(text) { qrModules(text) }
    Canvas(modifier = modifier.aspectRatio(1f)) {
        // Four modules of white on every side, which the standard asks for and cameras rely on.
        val module = size.width / (modules.width + 2 * QUIET_MODULES)
        for (y in 0 until modules.height) {
            for (x in 0 until modules.width) {
                if (modules.get(x, y).toInt() == 1) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset((x + QUIET_MODULES) * module, (y + QUIET_MODULES) * module),
                        // A hair over, or the seams between modules show as grey lines.
                        size = Size(module + 0.5f, module + 0.5f),
                    )
                }
            }
        }
    }
}

internal fun qrModules(text: String): ByteMatrix = Encoder.encode(text, ErrorCorrectionLevel.M).matrix

@Composable
internal fun Line(text: String, isQuiet: Boolean = false) {
    Text(
        text = text,
        color = Color.White.copy(alpha = if (isQuiet) 0.5f else 0.8f),
        fontSize = if (isQuiet) 14.sp else 17.sp,
        lineHeight = if (isQuiet) 20.sp else 26.sp,
    )
}

private const val QUIET_MODULES = 4
private val QR_SIZE = 264.dp
internal val QR_TEXT_WIDTH = 424.dp
