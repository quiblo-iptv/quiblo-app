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

package dev.quiblo.tv.ui.remote

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.remote.KnownPhone
import dev.quiblo.core.remote.ReceiverState
import dev.quiblo.tv.R
import dev.quiblo.tv.remote.NEARBY_PERMISSIONS
import dev.quiblo.tv.remote.RadioState
import dev.quiblo.tv.remote.TvReceiver
import dev.quiblo.tv.remote.TvReceiverState
import dev.quiblo.tv.ui.common.TvChip
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.tv.ui.settings.ActionRow
import dev.quiblo.tv.ui.sources.Line
import dev.quiblo.tv.ui.sources.QR_TEXT_WIDTH
import dev.quiblo.tv.ui.sources.QrPanel
import org.koin.compose.koinInject
import dev.quiblo.feature.player.R as PlayerR

private const val APP_PAGE = "https://github.com/quiblo-iptv/quiblo-app/releases/latest"

/** The phone app Quiblo Remote: how to get it, the number that has to match, and the phones that may press. */
@Composable
internal fun TvRemoteScreen(onBack: () -> Unit, modifier: Modifier = Modifier, receiver: TvReceiver = koinInject()) {
    val state by receiver.state.collectAsStateWithLifecycle()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        receiver.restart()
    }
    DisposableEffect(receiver) {
        receiver.invite(true)
        onDispose { receiver.invite(false) }
    }
    BackHandler(onBack = onBack)
    TvRemotePage(
        state = state,
        onAnswer = receiver::answer,
        onForget = receiver::forget,
        onAllow = { ask.launch(NEARBY_PERMISSIONS) },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun TvRemotePage(
    state: TvReceiverState,
    onAnswer: (Boolean) -> Unit,
    onForget: (KnownPhone) -> Unit,
    onAllow: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val question = state.near.question
    val first = remember { FocusRequester() }
    // Each of these takes what had the remote off the screen.
    LaunchedEffect(question?.number, state.radio, state.phones.size) { first.insistOnFocus() }

    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.tv_remote_app),
            color = Color.White,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 24.dp),
        )
        if (question != null) {
            Question(question, onAnswer, first)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                QrPanel(APP_PAGE.takeIf { state.radio != RadioState.NONE })
                Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.width(QR_TEXT_WIDTH)) {
                    HowItStands(state.radio)
                    Chips {
                        if (state.radio == RadioState.NOT_ALLOWED) {
                            TvChip(
                                label = stringResource(R.string.tv_remote_allow),
                                isSelected = true,
                                onClick = onAllow,
                                modifier = Modifier.focusRequester(first),
                            )
                            TvChip(stringResource(PlayerR.string.player_back), isSelected = false, onClick = onBack)
                        } else {
                            TvChip(
                                label = stringResource(PlayerR.string.player_back),
                                isSelected = true,
                                onClick = onBack,
                                modifier = Modifier.focusRequester(first),
                            )
                        }
                    }
                }
            }
            state.phones.forEach { phone ->
                ActionRow(
                    label = phone.name,
                    description = stringResource(
                        if (phone.name in state.near.connected) {
                            R.string.tv_remote_is_on
                        } else {
                            R.string.tv_remote_is_away
                        },
                    ),
                    action = stringResource(R.string.tv_remote_forget),
                    onClick = { onForget(phone) },
                )
            }
        }
    }
}

@Composable
private fun Question(question: ReceiverState.Question, onAnswer: (Boolean) -> Unit, first: FocusRequester) {
    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        QrPanel(text = null, instead = question.number.chunked(size = 3).joinToString(" "))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.width(QR_TEXT_WIDTH)) {
            Line(stringResource(R.string.tv_remote_question, question.phone))
            Line(stringResource(R.string.tv_remote_question_detail), isQuiet = true)
            Chips {
                TvChip(
                    label = stringResource(R.string.tv_remote_yes),
                    isSelected = true,
                    onClick = { onAnswer(true) },
                    modifier = Modifier.focusRequester(first),
                )
                TvChip(stringResource(R.string.tv_remote_no), isSelected = false, onClick = { onAnswer(false) })
            }
        }
    }
}

@Composable
private fun HowItStands(radio: RadioState) {
    when (radio) {
        RadioState.ON -> {
            Line(stringResource(R.string.tv_remote_step_install))
            Line(stringResource(R.string.tv_remote_step_find))
            Line(stringResource(R.string.tv_remote_step_number))
            Line(stringResource(R.string.tv_remote_private), isQuiet = true)
        }
        RadioState.NOT_ALLOWED -> {
            Line(stringResource(R.string.tv_remote_ask))
            Line(stringResource(R.string.tv_remote_ask_detail), isQuiet = true)
        }
        RadioState.STARTING -> Line(stringResource(R.string.tv_remote_starting))
        RadioState.OFF -> Line(stringResource(R.string.tv_remote_off))
        RadioState.NONE -> Line(stringResource(R.string.tv_remote_none))
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) { content() }
}
