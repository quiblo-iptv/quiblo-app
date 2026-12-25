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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.quiblo.remote.R
import dev.quiblo.remote.link.Step

@Composable
internal fun ConnectingPage(name: String, onCancel: () -> Unit, modifier: Modifier = Modifier) = Centred(modifier) {
    CircularProgressIndicator()
    Paragraph(stringResource(R.string.connecting, name))
    OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
}

/** The one question that keeps somebody else's phone out, and somebody else's television. */
@Composable
internal fun ComparePage(step: Step.Comparing, onYes: () -> Unit, onNo: () -> Unit, modifier: Modifier = Modifier) =
    Centred(modifier) {
        Text(
            text = stringResource(R.string.compare_question, step.name),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            // In two halves, as it is on the other screen.
            text = step.number.chunked(HALF).joinToString(" "),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        if (step.isConfirmed) {
            CircularProgressIndicator()
            Paragraph(stringResource(R.string.compare_wait, step.name))
            OutlinedButton(onClick = onNo) { Text(stringResource(R.string.cancel)) }
        } else {
            Quiet(stringResource(R.string.compare_detail))
            Button(onClick = onYes) { Text(stringResource(R.string.compare_yes)) }
            OutlinedButton(onClick = onNo) { Text(stringResource(R.string.compare_no)) }
        }
    }

@Composable
private fun Centred(modifier: Modifier, content: @Composable () -> Unit) = Column(
    modifier = modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState()),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    content = { content() },
)

private const val HALF = 3
