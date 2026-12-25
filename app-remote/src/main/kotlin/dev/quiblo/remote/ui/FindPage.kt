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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.quiblo.remote.BuildConfig
import dev.quiblo.remote.R
import dev.quiblo.remote.link.ListedQuiblo
import dev.quiblo.remote.link.Notice
import dev.quiblo.remote.link.RadioState
import dev.quiblo.remote.link.RemoteState
import dev.quiblo.remote.link.Step
import dev.quiblo.remote.link.Way

/** What is near, or what stands in the way of finding out. */
@Composable
internal fun FindPage(
    state: RemoteState,
    wasRefused: Boolean,
    onAsk: (Ask) -> Unit,
    onChoose: (String) -> Unit,
    onForget: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Brand(Modifier.padding(vertical = 12.dp))
        when {
            state.radios.isEmpty() -> Unit
            RadioState.NOT_ALLOWED in state.radios.values -> AskForNearby(wasRefused, onAsk)
            else -> {
                if (RadioState.ON in state.radios.values) {
                    (state.step as? Step.Looking)?.notice?.let { Told(it) }
                    Quiblos(state.quiblos, onChoose, onForget)
                }
                WhatIsOff(state.radios, onAsk)
            }
        }
        if (state.radios.isNotEmpty()) Others(onAsk)
    }
}

/** A Quiblo can be heard over one of the two and not over the other, so each that is off is said. */
@Composable
private fun WhatIsOff(radios: Map<Way, RadioState>, onAsk: (Ask) -> Unit) {
    when (radios[Way.BLUETOOTH]) {
        RadioState.OFF -> {
            Paragraph(stringResource(R.string.bluetooth_off))
            Button(onClick = { onAsk(Ask.BLUETOOTH) }) { Text(stringResource(R.string.bluetooth_turn_on)) }
        }
        RadioState.NONE -> Paragraph(stringResource(R.string.bluetooth_none))
        else -> Unit
    }
    if (radios[Way.HOME_NETWORK] == RadioState.OFF) Quiet(stringResource(R.string.wifi_off))
}

@Composable
private fun AskForNearby(wasRefused: Boolean, onAsk: (Ask) -> Unit) {
    Paragraph(stringResource(R.string.allow_intro))
    Quiet(stringResource(R.string.allow_why))
    // Android stops asking after the second refusal and answers no by itself, so there has to be another way.
    if (wasRefused) {
        Paragraph(stringResource(R.string.allow_refused))
        OutlinedButton(onClick = { onAsk(Ask.SYSTEM_SETTINGS) }) { Text(stringResource(R.string.allow_open_settings)) }
    }
    Button(onClick = { onAsk(Ask.PERMISSION) }) { Text(stringResource(R.string.allow_button)) }
}

@Composable
private fun Told(notice: Notice) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
        Paragraph(
            text = stringResource(notice.reason.words, notice.name),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun Quiblos(quiblos: List<ListedQuiblo>, onChoose: (String) -> Unit, onForget: (String) -> Unit) {
    val (mine, others) = quiblos.partition { it.isKnown }
    if (mine.isNotEmpty()) {
        Heading(stringResource(R.string.find_yours))
        mine.forEach { Entry(it, onChoose, onForget) }
    }
    if (others.isNotEmpty()) {
        Heading(stringResource(R.string.find_near))
        others.forEach { Entry(it, onChoose, onForget) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Quiet(stringResource(R.string.find_looking))
    }
    Quiet(stringResource(R.string.find_help))
}

private val Notice.Reason.words: Int
    get() = when (this) {
        Notice.Reason.LOST -> R.string.notice_lost
        Notice.Reason.REFUSED -> R.string.notice_refused
        Notice.Reason.NOT_WAITING -> R.string.notice_not_waiting
        Notice.Reason.OTHER_VERSION -> R.string.notice_other_version
    }

@Composable
private fun Entry(quiblo: ListedQuiblo, onChoose: (String) -> Unit, onForget: (String) -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    Surface(
        onClick = { onChoose(quiblo.id) },
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Tv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.run { if (quiblo.isNear) primary else onSurfaceVariant },
            )
            Column(Modifier.weight(1f)) {
                Text(quiblo.name, style = MaterialTheme.typography.titleMedium)
                Quiet(stringResource(quiblo.whereabouts))
            }
            if (quiblo.isKnown) {
                IconButton(onClick = { isAsking = true }) {
                    Icon(Icons.Filled.Close, stringResource(R.string.find_forget, quiblo.name))
                }
            }
        }
    }
    if (isAsking) {
        AlertDialog(
            onDismissRequest = { isAsking = false },
            title = { Text(stringResource(R.string.find_forget_question, quiblo.name)) },
            text = { Text(stringResource(R.string.find_forget_detail)) },
            confirmButton = {
                TextButton(onClick = { onForget(quiblo.id) }) { Text(stringResource(R.string.find_forget_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { isAsking = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private val ListedQuiblo.whereabouts: Int
    get() = when {
        isAwaited -> R.string.find_awaited
        isNear -> R.string.find_connect
        else -> R.string.find_away
    }

@Composable
private fun Others(onAsk: (Ask) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = { onAsk(Ask.KEYBOARD) }) { Text(stringResource(R.string.find_other)) }
        Quiet(stringResource(R.string.find_other_detail))
        Quiet(
            text = stringResource(R.string.find_licences, BuildConfig.VERSION_NAME),
            modifier = Modifier
                .clickable { onAsk(Ask.LICENCES) }
                .padding(vertical = 16.dp),
        )
    }
}

@Composable
private fun Heading(text: String) = Text(text = text, style = MaterialTheme.typography.titleMedium)
