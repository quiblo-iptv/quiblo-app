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

import androidx.annotation.StringRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The keys, and a field for what is long to spell with arrows. */
@Composable
internal fun RemotePad(
    name: String,
    isUntypable: Boolean,
    onPress: (RemoteKey) -> Unit,
    onType: (String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            text = stringResource(R.string.remote_connected, name),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Writing(isUntypable = isUntypable, onType = onType, onErase = { onPress(RemoteKey.ERASE) })
        // A remote is not mirrored for a language that is read from the right: left is to the left on every set.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Keys(onPress) }
    }
}

@Composable
private fun Keys(onPress: (RemoteKey) -> Unit) {
    Arrow(RemoteKey.UP, R.string.remote_up, onPress)
    KeyRow {
        Arrow(RemoteKey.LEFT, R.string.remote_left, onPress)
        Button(onClick = { onPress(RemoteKey.OK) }, shape = CircleShape, modifier = Modifier.size(OK_SIZE)) {
            Text(stringResource(R.string.remote_ok))
        }
        Arrow(RemoteKey.RIGHT, R.string.remote_right, onPress)
    }
    Arrow(RemoteKey.DOWN, R.string.remote_down, onPress)
    KeyRow {
        Key(Icons.AutoMirrored.Filled.ArrowBack, R.string.remote_back) { onPress(RemoteKey.BACK) }
        Key(Icons.Filled.Home, R.string.remote_home) { onPress(RemoteKey.HOME) }
        FilledTonalButton(onClick = { onPress(RemoteKey.ESCAPE) }) { Text(stringResource(R.string.remote_escape)) }
    }
    KeyRow {
        Key(Icons.Filled.FastRewind, R.string.remote_rewind) { onPress(RemoteKey.REWIND) }
        Key(Icons.Filled.PlayArrow, R.string.remote_play_pause) { onPress(RemoteKey.PLAY_PAUSE) }
        Key(Icons.Filled.FastForward, R.string.remote_forward) { onPress(RemoteKey.FORWARD) }
    }
    KeyRow {
        Key(Icons.AutoMirrored.Filled.VolumeOff, R.string.remote_mute) { onPress(RemoteKey.MUTE) }
        Key(Icons.AutoMirrored.Filled.VolumeDown, R.string.remote_volume_down) { onPress(RemoteKey.VOLUME_DOWN) }
        Key(Icons.AutoMirrored.Filled.VolumeUp, R.string.remote_volume_up) { onPress(RemoteKey.VOLUME_UP) }
    }
    Text(
        text = stringResource(R.string.remote_escape_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** Nothing typed here is kept: it goes to the set and out of the field, and it may have been a password. */
@Composable
private fun Writing(isUntypable: Boolean, onType: (String, () -> Unit) -> Unit, onErase: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val send = { if (text.isNotEmpty()) onType(text) { text = "" } }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.remote_type)) },
        supportingText = {
            Text(stringResource(if (isUntypable) R.string.remote_untypable else R.string.remote_type_hint))
        },
        isError = isUntypable,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Send,
        ),
        keyboardActions = KeyboardActions(onSend = { send() }),
        modifier = Modifier.fillMaxWidth(),
    )
    KeyRow {
        Button(onClick = { send() }) { Text(stringResource(R.string.remote_send)) }
        Key(Icons.AutoMirrored.Filled.Backspace, R.string.remote_erase, onPress = onErase)
    }
}

@Composable
private fun KeyRow(content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = { content() },
    )
}

@Composable
private fun Arrow(key: RemoteKey, @StringRes label: Int, onPress: (RemoteKey) -> Unit) = Key(
    icon = if (key == RemoteKey.UP) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
    label = label,
    size = ARROW_SIZE,
    turned = when (key) {
        RemoteKey.LEFT -> QUARTER_TURN
        RemoteKey.RIGHT -> -QUARTER_TURN
        else -> 0f
    },
) { onPress(key) }

/** One press for a tap, and one after another for as long as it is held, as on the remote it stands in for. */
@Composable
private fun Key(
    icon: ImageVector,
    @StringRes label: Int,
    size: Dp = KEY_SIZE,
    turned: Float = 0f,
    onPress: () -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    val isHeld by touches.collectIsPressedAsState()
    val press by rememberUpdatedState(onPress)
    var hasRepeated by remember { mutableStateOf(false) }
    LaunchedEffect(isHeld) {
        if (!isHeld) return@LaunchedEffect
        hasRepeated = false
        delay(HOLD_MILLIS)
        hasRepeated = true
        while (true) {
            press()
            delay(REPEAT_MILLIS)
        }
    }
    FilledTonalIconButton(
        onClick = { if (hasRepeated) hasRepeated = false else press() },
        interactionSource = touches,
        modifier = Modifier.size(size),
    ) {
        Icon(imageVector = icon, contentDescription = stringResource(label), modifier = Modifier.rotate(turned))
    }
}

private val OK_SIZE = 84.dp
private val ARROW_SIZE = 72.dp
private val KEY_SIZE = 56.dp
private const val QUARTER_TURN = 90f
private const val HOLD_MILLIS = 450L
private const val REPEAT_MILLIS = 120L
