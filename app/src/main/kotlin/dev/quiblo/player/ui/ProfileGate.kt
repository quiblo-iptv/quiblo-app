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

package dev.quiblo.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.model.Profile
import dev.quiblo.designsystem.GeneratedFacePicker
import dev.quiblo.designsystem.OFFERED_FACE_COUNT
import dev.quiblo.designsystem.ProfileAvatar
import dev.quiblo.designsystem.offeredFaceKey
import dev.quiblo.feature.settings.EditProfileDialog
import dev.quiblo.feature.settings.ProfilesViewModel
import dev.quiblo.player.R
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * Stands in front of the app until somebody has said who they are.
 *
 * The same rule as the television: nothing is drawn that would have to read favourites or a
 * resume point before the app knows whose they are. Keeping it here rather than as a
 * navigation destination means no screen below has a state for "no profile" at all.
 */
@Composable
fun ProfileGate(content: @Composable () -> Unit) {
    val profiles: ProfileRepository = koinInject()
    val active by profiles.activeProfile.collectAsStateWithLifecycle()

    if (active == null) ProfileChooser() else content()
    // Outside the branch, so a release can be offered to somebody who cannot get past the chooser.
    LaunchUpdatePrompt()
}

/**
 * Who is watching — the television's screen, at a phone's size.
 *
 * It used to be a settings form: a list of cards, then a row of eight Material symbols, a field and
 * two buttons, all at once. The television had already settled what this screen is — round tiles,
 * everyone who exists, then Add, then Guest, centred under one question — and a household that owns
 * both saw two different apps. Now it is the same screen, with the same faces: adding somebody is a
 * step of its own, offering the twelve faces the television offers for the same name.
 *
 * **Guest is a tile as large as anybody's**, for the reason the television gives: the person who
 * needs it is the one who did not ask for any of this, and should not have to create anything to
 * watch something.
 */
@Composable
private fun ProfileChooser(viewModel: ProfilesViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The profile being renamed, re-faced or deleted (`FEAT-039`), or null.
    var editing by remember { mutableStateOf<Profile?>(null) }
    val guestName = stringResource(R.string.profile_guest)

    ProfileChooserContent(
        profiles = state.profiles,
        isFirstRun = state.isFirstRun,
        isLoading = state.isLoading,
        onSelect = viewModel::select,
        onAdd = { name, avatar -> viewModel.addAndSelect(name, avatar) },
        onGuest = { viewModel.startGuest(guestName) },
        onEdit = { editing = it },
    )

    editing?.let { profile ->
        EditProfileDialog(
            profile = profile,
            onSave = { newName, newAvatar ->
                if (newName.trim() != profile.name) viewModel.rename(profile, newName)
                if (newAvatar != profile.avatar) viewModel.setAvatar(profile, newAvatar)
                editing = null
            },
            onDelete = {
                viewModel.delete(profile)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/**
 * The chooser itself, holding nothing but whether somebody is being added — so a test can draw it
 * without a ViewModel, a database or Koin.
 */
@Composable
internal fun ProfileChooserContent(
    profiles: List<Profile>,
    isFirstRun: Boolean,
    onSelect: (Profile) -> Unit,
    onAdd: (name: String, avatar: String) -> Unit,
    onGuest: () -> Unit,
    onEdit: (Profile) -> Unit,
    isLoading: Boolean = false,
) {
    var isAdding by rememberSaveable { mutableStateOf(false) }

    // Nothing is behind this screen until somebody is chosen, so back leaves the app — except while
    // adding, where it means "not that, then".
    BackHandler(enabled = isAdding) { isAdding = false }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        // At least the screen's height, so the block centres; scrolling, so a landscape phone with
        // the keyboard up can still reach Save.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.profile_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = QUIET_ALPHA),
                    modifier = Modifier.padding(top = 16.dp),
                )
            } else {
                Text(
                    text = stringResource(if (isFirstRun) R.string.profile_welcome else R.string.profile_who),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.profile_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = QUIET_ALPHA),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = CONTENT_MAX_WIDTH)
                        .padding(top = 8.dp, bottom = 32.dp),
                )

                if (isAdding) {
                    AddProfile(
                        onAdd = { name, avatar ->
                            onAdd(name, avatar)
                            isAdding = false
                        },
                        onCancel = { isAdding = false },
                    )
                } else {
                    Chooser(
                        profiles = profiles,
                        onSelect = onSelect,
                        onEdit = onEdit,
                        onAdd = { isAdding = true },
                        onGuest = onGuest,
                    )
                }
            }
        }
    }
}

/**
 * The tiles: everyone who exists, then Add, then Guest.
 *
 * A flow rather than the television's single scrolling row: a phone is narrow and a finger scrolls
 * the page anyway, so the tiles wrap — three to a line on the narrowest phone — and every one of
 * them is on screen at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chooser(
    profiles: List<Profile>,
    onSelect: (Profile) -> Unit,
    onEdit: (Profile) -> Unit,
    onAdd: () -> Unit,
    onGuest: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TILE_GAP, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier.widthIn(max = CONTENT_MAX_WIDTH),
    ) {
        profiles.forEach { profile ->
            key(profile.id) {
                ProfileTile(
                    label = profile.name,
                    icon = Icons.Filled.Person,
                    avatar = profile.avatar,
                    // A guest is a session rather than a person, so it keeps the plain figure.
                    hasAvatar = !profile.isGuest,
                    onClick = { onSelect(profile) },
                    // A long press opens rename, change face and delete (`FEAT-039`): the place
                    // somebody looks for "change my name" is the tile with their name on it. Not for
                    // a guest, which is a session and ends by leaving.
                    onLongClick = if (profile.isGuest) null else { { onEdit(profile) } },
                )
            }
        }

        ProfileTile(
            label = stringResource(R.string.profile_add),
            icon = Icons.Filled.Add,
            onClick = onAdd,
        )

        ProfileTile(
            label = stringResource(R.string.profile_guest),
            icon = Icons.Filled.Person,
            // Said on the tile rather than discovered afterwards: whatever is watched here is gone
            // when the session ends, and somebody choosing it deserves to know that first.
            detail = stringResource(R.string.profile_guest_detail),
            onClick = onGuest,
        )
    }

    // Said on screen, because a long press is not something anybody tries unprompted.
    if (profiles.any { !it.isGuest }) {
        Text(
            text = stringResource(R.string.profile_manage_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = HINT_ALPHA),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = CONTENT_MAX_WIDTH)
                .padding(top = 32.dp),
        )
    }
}

/**
 * Naming yourself, and choosing the face that goes with it.
 *
 * The television's order down the screen, which is the order of the decisions: the name first,
 * because it is the one that is required and the keyboard is already open for it, then the faces
 * it generates, then what to do about it. The first face is chosen from the start, so Save is never
 * a profile with no face.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddProfile(onAdd: (name: String, avatar: String) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    // A position, not a key, so it survives the name changing underneath it: the faces redraw as
    // somebody types, and the one they had chosen stays the one that is chosen.
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val field = remember { FocusRequester() }
    val save = { if (name.isNotBlank()) onAdd(name.trim(), offeredFaceKey(name, chosen)) }

    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(max = FORM_MAX_WIDTH),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            singleLine = true,
            label = { Text(stringResource(R.string.profile_name)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(field),
        )

        Text(
            text = stringResource(R.string.profile_pick_face),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = QUIET_ALPHA),
            modifier = Modifier.padding(top = 20.dp, bottom = 12.dp),
        )

        GeneratedFacePicker(
            name = name,
            chosen = chosen,
            onChoose = { chosen = it },
            faceLabel = { stringResource(R.string.profile_face_label, it + 1, OFFERED_FACE_COUNT) },
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp),
        ) {
            Button(onClick = save, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.profile_save))
            }
            OutlinedButton(onClick = onCancel) {
                Text(stringResource(R.string.profile_cancel))
            }
        }
    }
}

/**
 * One tile: a circle, and a name beneath it.
 *
 * Round, because that is what a "who is watching" tile is everywhere a viewer has met one, and it
 * is the television's tile. A press sinks it a little — the phone's version of the television's
 * focus lift, as the tab bar already does — rather than flooding it with a ripple.
 */
@Composable
private fun ProfileTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /** The face this profile chose. Unused on Add and Guest: neither is somebody. */
    avatar: String? = null,
    hasAvatar: Boolean = false,
    /** Rename, change face, delete (`FEAT-039`). Null on Add, Guest, and anything not somebody. */
    onLongClick: (() -> Unit)? = null,
) {
    val ink = MaterialTheme.colorScheme.onBackground
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) PRESSED_SCALE else 1f, label = "profileTileScale")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(TILE_WIDTH)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClick?.let { stringResource(R.string.profile_edit) },
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(TILE_SIZE)
                .clip(CircleShape)
                .background(ink.copy(alpha = if (isPressed) FILL_PRESSED_ALPHA else FILL_ALPHA))
                .border(
                    width = 2.dp,
                    color = if (isPressed) MaterialTheme.colorScheme.primary else ink.copy(alpha = EDGE_ALPHA),
                    shape = CircleShape,
                ),
        ) {
            if (hasAvatar) {
                ProfileAvatar(name = label, avatar = avatar, size = TILE_SIZE)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ink.copy(alpha = ICON_ALPHA),
                    modifier = Modifier.size(ICON_SIZE),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )

        detail?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = ink.copy(alpha = HINT_ALPHA),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** Three tiles and their gaps fit the narrowest phone in common use, 360dp less the margins. */
private val TILE_WIDTH = 92.dp
private val TILE_SIZE = 80.dp
private val TILE_GAP = 12.dp
private val ICON_SIZE = 36.dp

/** Wide enough for a tablet's four or five tiles a line, narrow enough to stay one block. */
private val CONTENT_MAX_WIDTH = 560.dp

/** A field and twelve faces read as a form rather than a banner up to here. */
private val FORM_MAX_WIDTH = 420.dp

private const val PRESSED_SCALE = 0.94f
private const val FILL_ALPHA = 0.08f
private const val FILL_PRESSED_ALPHA = 0.16f
private const val EDGE_ALPHA = 0.12f
private const val ICON_ALPHA = 0.75f
private const val QUIET_ALPHA = 0.65f
private const val HINT_ALPHA = 0.5f
