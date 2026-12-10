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

package dev.quiblo.designsystem

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How many faces a profile is offered, on the phone and on the television alike.
 *
 * Twelve, because that is what the television settled on (`022`): enough that two people in one
 * household are not offered the same handful, few enough to compare at a glance.
 */
const val OFFERED_FACE_COUNT = 12

/**
 * The seed behind the [index]th face offered for [name].
 *
 * **One function for both apps**, so the same name is offered the same twelve faces whether it is
 * typed on a phone or with a remote. A blank name still has to generate something — the faces are
 * on screen before anybody has typed — so it falls back to the app's own name rather than hashing
 * an empty string, which would give every unnamed profile on every device the identical dozen.
 */
fun offeredFaceSeed(name: String, index: Int): String =
    "${name.trim().ifEmpty { SEED_FALLBACK }}#$index"

/** What to store for a profile wearing the [index]th face offered for [name]. */
fun offeredFaceKey(name: String, index: Int): String = generatedAvatarKey(offeredFaceSeed(name, index))

/**
 * The faces on offer for [name], to tap one — the phone's picker, for a new profile and a changed one.
 *
 * Replaces the eight Material symbols the phone used to offer while the television offered
 * generated faces: one household's profiles looked like a set of app icons on one screen and like
 * people on the other. The symbols are still drawn for a profile that chose one (`AvatarFaces`);
 * they are just no longer offered.
 *
 * A grid of [FACES_PER_ROW] rather than a row that scrolls, so all twelve are seen at once and can
 * be compared — the choice is worth about four seconds, not a swipe. They redraw as [name] is
 * typed, and the position chosen stays chosen while they do.
 *
 * [chosen] may be null: nothing is ringed until a face is tapped, which is how changing a name
 * keeps the face somebody already has.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeneratedFacePicker(
    name: String,
    chosen: Int?,
    onChoose: (Int) -> Unit,
    /** What TalkBack says for a face, given its position from 0. */
    faceLabel: @Composable (Int) -> String,
    modifier: Modifier = Modifier,
    faceSize: Dp = FACE_SIZE,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FACE_GAP, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(FACE_GAP),
        maxItemsInEachRow = FACES_PER_ROW,
        modifier = modifier,
    ) {
        repeat(OFFERED_FACE_COUNT) { index ->
            val isChosen = index == chosen
            val label = faceLabel(index)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(CircleShape)
                    .border(
                        width = RING_WIDTH,
                        color = if (isChosen) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = CircleShape,
                    )
                    .selectable(selected = isChosen, role = Role.RadioButton, onClick = { onChoose(index) })
                    .semantics { contentDescription = label }
                    .padding(RING_WIDTH + 2.dp),
            ) {
                BoringAvatar(seed = offeredFaceSeed(name, index), size = faceSize)
            }
        }
    }
}

/** Three tidy rows of four, on the narrowest phone and inside a dialog. */
private const val FACES_PER_ROW = 4

/** A thumb's width. */
private val FACE_SIZE = 48.dp
private val FACE_GAP = 10.dp
private val RING_WIDTH = 3.dp

/** Used when nothing has been typed yet, so an unnamed profile is still offered real faces. */
private const val SEED_FALLBACK = "quiblo"
