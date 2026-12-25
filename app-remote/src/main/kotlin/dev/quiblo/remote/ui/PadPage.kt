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

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.quiblo.core.remote.ButtonState
import dev.quiblo.core.remote.RemoteButton
import dev.quiblo.remote.R

/**
 * The remote, with a field for what is long to spell with arrows.
 *
 * Nothing here scrolls: in a page that does, a press waits until it is sure that it is not the beginning of a swipe.
 */
@Composable
internal fun PadPage(
    name: String,
    buttons: Set<RemoteButton>,
    onPress: (RemoteButton, ButtonState) -> Unit,
    onType: (String) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val writing = rememberWriting(onType = onType, onErase = { onPress(RemoteButton.ERASE, it) })
    val focus = LocalFocusManager.current
    val pad = Pad(buttons) { button, state ->
        // The remote may be on another field by then, and what is in this one was for the last. The keyboard goes with
        // it, because half of the keys are under it.
        if (button !in STAYS_IN_THE_FIELD) {
            writing.clear()
            focus.clearFocus()
        }
        onPress(button, state)
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth > maxHeight
        if (isWide) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                // A remote is not mirrored for a language that is read from the right.
                Straight { pad.Arrows(Modifier.fillMaxHeight()) }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Title(name, onLeave)
                    Writing(writing)
                    Straight { pad.Keys() }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Title(name, onLeave)
                Writing(writing)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Straight { pad.Arrows() } }
                Straight { pad.Keys() }
            }
        }
    }
}

@Composable
private fun Straight(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
private fun Title(name: String, onLeave: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        IconButton(onClick = onLeave) { Icon(Icons.Filled.Tv, stringResource(R.string.pad_others)) }
    }
}

/** What there is to press on the other side is all that is here. */
private class Pad(val buttons: Set<RemoteButton>, val onPress: (RemoteButton, ButtonState) -> Unit) {

    @Composable
    fun Arrows(modifier: Modifier = Modifier) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier
                .sizeIn(maxWidth = 320.dp, maxHeight = 320.dp)
                .aspectRatio(1f),
        ) {
            Box(Modifier.padding(10.dp)) {
                Arrow(RemoteButton.UP, R.string.pad_up, Modifier.align(Alignment.TopCenter), turned = 0f)
                Arrow(RemoteButton.DOWN, R.string.pad_down, Modifier.align(Alignment.BottomCenter), turned = 180f)
                Arrow(RemoteButton.LEFT, R.string.pad_left, Modifier.align(Alignment.CenterStart), turned = 270f)
                Arrow(RemoteButton.RIGHT, R.string.pad_right, Modifier.align(Alignment.CenterEnd), turned = 90f)
                HeldKey(
                    label = stringResource(R.string.pad_ok),
                    onPress = { onPress(RemoteButton.OK, it) },
                    colour = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxSize(OK_SHARE),
                ) { Text(stringResource(R.string.pad_ok), style = MaterialTheme.typography.titleLarge) }
            }
        }
    }

    @Composable
    private fun Arrow(button: RemoteButton, @StringRes label: Int, modifier: Modifier, turned: Float) = HeldKey(
        label = stringResource(label),
        onPress = { onPress(button, it) },
        modifier = modifier.fillMaxSize(ARROW_SHARE),
    ) { Icon(Icons.Filled.KeyboardArrowUp, null, Modifier.size(40.dp).rotate(turned)) }

    @Composable
    fun Keys() {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KeyRow {
                Key(RemoteButton.BACK, Icons.AutoMirrored.Filled.ArrowBack, R.string.pad_back)
                Key(RemoteButton.REWIND, Icons.Filled.FastRewind, R.string.pad_rewind)
                Key(RemoteButton.PLAY_PAUSE, Icons.Filled.PlayArrow, R.string.pad_play_pause)
                Key(RemoteButton.FORWARD, Icons.Filled.FastForward, R.string.pad_forward)
            }
            KeyRow {
                Both(
                    name = R.string.pad_volume,
                    down = RemoteButton.VOLUME_DOWN to Look(Icons.Filled.Remove, R.string.pad_volume_down),
                    up = RemoteButton.VOLUME_UP to Look(Icons.Filled.Add, R.string.pad_volume_up),
                )
                Key(RemoteButton.MUTE, Icons.AutoMirrored.Filled.VolumeOff, R.string.pad_mute)
                Both(
                    name = R.string.pad_channel,
                    down = RemoteButton.CHANNEL_DOWN to Look(Icons.Filled.KeyboardArrowDown, R.string.pad_channel_down),
                    up = RemoteButton.CHANNEL_UP to Look(Icons.Filled.KeyboardArrowUp, R.string.pad_channel_up),
                )
            }
        }
    }

    @Composable
    private fun Key(button: RemoteButton, icon: ImageVector, @StringRes label: Int, size: Dp = KEY_SIZE) {
        if (button !in buttons) return
        HeldKey(
            label = stringResource(label),
            onPress = { onPress(button, it) },
            colour = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(size),
        ) { Icon(icon, contentDescription = null) }
    }

    /** Two that are one thing going down and up, with its name between them. */
    @Composable
    private fun Both(@StringRes name: Int, down: Pair<RemoteButton, Look>, up: Pair<RemoteButton, Look>) {
        if (down.first !in buttons || up.first !in buttons) return
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(KEY_SIZE)) {
                Key(down.first, down.second.icon, down.second.label, PAIRED_SIZE)
                Text(stringResource(name), style = MaterialTheme.typography.labelLarge)
                Key(up.first, up.second.icon, up.second.label, PAIRED_SIZE)
            }
        }
    }

    private class Look(val icon: ImageVector, @param:StringRes val label: Int)
}

@Composable
private fun KeyRow(content: @Composable () -> Unit) = Row(
    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
    content = { content() },
)

private val KEY_SIZE = 56.dp
private val PAIRED_SIZE = 48.dp
private const val OK_SHARE = 0.36f
private const val ARROW_SHARE = 0.32f

/** What does not take the remote anywhere else over there. */
private val STAYS_IN_THE_FIELD = setOf(RemoteButton.VOLUME_UP, RemoteButton.VOLUME_DOWN, RemoteButton.MUTE)
