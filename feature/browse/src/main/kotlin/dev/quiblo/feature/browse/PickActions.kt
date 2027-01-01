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

package dev.quiblo.feature.browse

import androidx.compose.runtime.Immutable
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind

/** What can be done on Pick for me, by a finger or by a remote. */
@Immutable
data class PickActions(
    val onBack: () -> Unit,
    /** Starts a film, or opens the page of a series. */
    val onPlay: (Channel) -> Unit,
    val onShow: (MediaKind) -> Unit = {},
    val onDrawFrom: (PickFrom) -> Unit = {},
    val onAnswer: (PickCard, Boolean) -> Unit = { _, _ -> },
    val onUndo: () -> Unit = {},
    val onChoose: (PickCard) -> Unit = {},
    val onKeepLooking: () -> Unit = {},
    val onShowAgain: () -> Unit = {},
    val onStartOver: () -> Unit = {},
)

fun PickViewModel.actions(onBack: () -> Unit, onPlay: (Channel) -> Unit) = PickActions(
    onBack = onBack,
    onPlay = onPlay,
    onShow = ::show,
    onDrawFrom = ::drawFrom,
    onAnswer = ::answer,
    onUndo = ::undo,
    onChoose = ::choose,
    onKeepLooking = ::keepLooking,
    onShowAgain = ::showAgain,
    onStartOver = ::startOver,
)

/** One step back from wherever this is: to the deck from a choice, and out of the screen from the deck. */
fun PickActions.goBackFrom(stage: PickStage) = when (stage) {
    PickStage.DECK -> onBack()
    PickStage.THREE -> onUndo()
    PickStage.TONIGHT -> onKeepLooking()
}
