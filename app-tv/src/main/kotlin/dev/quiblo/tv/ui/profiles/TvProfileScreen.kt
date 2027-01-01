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

package dev.quiblo.tv.ui.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.model.Profile
import dev.quiblo.designsystem.BoringAvatar
import dev.quiblo.designsystem.OFFERED_FACE_COUNT
import dev.quiblo.designsystem.ProfileAvatar
import dev.quiblo.designsystem.generatedAvatarKey
import dev.quiblo.designsystem.offeredFaceSeed
import dev.quiblo.feature.settings.ProfilesViewModel
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.common.TvChip
import dev.quiblo.tv.ui.common.TvTextField
import dev.quiblo.tv.ui.common.downLandsOn
import dev.quiblo.tv.ui.common.insistOnFocus
import org.koin.androidx.compose.koinViewModel

/**
 * Who is watching.
 *
 * The first thing the television shows, and the only screen that stands between a launch and
 * the catalogue. It is not a login: there is no password and nothing is hidden from anybody.
 * It exists so that one household's continue-watching row is not three people's viewing
 * mixed together, which is the state this app was in until now.
 *
 * **Guest is offered as prominently as a profile**, because the person who most needs it is
 * the one who did not ask for any of this — a visitor handed the remote, who should not have
 * to create anything to watch something, and whose evening should not still be listed under
 * "continue watching" tomorrow.
 */
@Composable
fun TvProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: ProfilesViewModel = koinViewModel(key = "tv-profiles"),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var isAdding by remember { mutableStateOf(false) }
    // The profile being renamed, re-faced or deleted (`FEAT-039`), or null.
    var editing by remember { mutableStateOf<Profile?>(null) }
    val guestName = stringResource(R.string.tv_profile_guest)

    // Nothing is behind this screen until somebody is chosen, so back leaves the app rather
    // than dropping into a catalogue that has no idea whose it is. Only while adding does
    // back mean "not that, then".
    BackHandler(enabled = isAdding || editing != null) {
        isAdding = false
        editing = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(SCREEN_PADDING),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.isLoading) {
            CircularProgressIndicator(color = Color.White)
            Text(
                text = stringResource(R.string.tv_profile_loading),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else {
            Text(
                text = stringResource(
                    if (state.isFirstRun) R.string.tv_profile_welcome else R.string.tv_profile_who,
                ),
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
            )

            Text(
                text = stringResource(R.string.tv_profile_detail),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
            )

            val beingEdited = editing
            if (isAdding) {
                AddProfile(
                    onAdd = { name, avatar ->
                        viewModel.addAndSelect(name, avatar)
                        isAdding = false
                    },
                    onCancel = { isAdding = false },
                )
            } else if (beingEdited != null) {
                TvEditProfile(
                    profile = beingEdited,
                    onSave = { name, avatar ->
                        if (name.trim() != beingEdited.name) viewModel.rename(beingEdited, name)
                        if (avatar != beingEdited.avatar) viewModel.setAvatar(beingEdited, avatar)
                        editing = null
                    },
                    onDelete = {
                        viewModel.delete(beingEdited)
                        editing = null
                    },
                    onCancel = { editing = null },
                )
            } else {
                Chooser(
                    profiles = state.profiles,
                    onSelect = viewModel::select,
                    onEdit = { editing = it },
                    onAdd = { isAdding = true },
                    onGuest = { viewModel.startGuest(guestName) },
                )
            }
        }
    }
}

/**
 * The tiles: everyone who exists, then Add, then Guest.
 *
 * A `LazyRow` because a household can name as many people as it likes and the row has to
 * scroll rather than shrink the tiles past legibility from a sofa.
 */
@Composable
private fun Chooser(
    profiles: List<Profile>,
    onSelect: (Profile) -> Unit,
    onEdit: (Profile) -> Unit,
    onAdd: () -> Unit,
    onGuest: () -> Unit,
) {
    val firstTile = remember { FocusRequester() }

    // Width, not size.
    //
    // This row used to fill the remaining height, which quietly defeated the centring of the
    // column above it: the heading was pushed to the top of the screen and the tiles sat in a
    // tall box beneath, so the whole screen read as top-aligned however the column was told to
    // arrange itself. Wrapping the height lets the heading, the caption and the tiles centre
    // together as one block (#016).
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        // By their tops: Guest has a line more under it, and centred it stood higher than the others.
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup(),
    ) {
        items(items = profiles, key = { it.id }) { profile ->
            ProfileTile(
                label = profile.name,
                icon = Icons.Filled.Person,
                avatar = profile.avatar,
                // A guest is a session rather than a person, so it keeps the plain figure.
                hasAvatar = !profile.isGuest,
                onClick = { onSelect(profile) },
                // A guest is a session: it is not renamed or deleted, it ends by leaving.
                onLongClick = if (profile.isGuest) null else { { onEdit(profile) } },
                modifier = if (profile == profiles.firstOrNull()) {
                    Modifier.focusRequester(firstTile)
                } else {
                    Modifier
                },
            )
        }

        item(key = ADD_KEY) {
            ProfileTile(
                label = stringResource(R.string.tv_profile_add),
                icon = Icons.Filled.Add,
                onClick = onAdd,
                modifier = if (profiles.isEmpty()) Modifier.focusRequester(firstTile) else Modifier,
            )
        }

        item(key = GUEST_KEY) {
            ProfileTile(
                label = stringResource(R.string.tv_profile_guest),
                icon = Icons.Filled.Person,
                // Said plainly on the tile rather than discovered afterwards: whatever is
                // watched here is gone when the session ends, and somebody choosing it
                // deserves to know that before they choose it.
                detail = stringResource(R.string.tv_profile_guest_detail),
                onClick = onGuest,
            )
        }
    }

    // Something must hold focus the moment this appears, or the remote looks broken on the
    // very first screen of the app. Asked for again when the profiles arrive, which is after the
    // screen does: Add is the first tile until then, and on a first run it stays that (`BUG-121`).
    LaunchedEffect(profiles.isEmpty()) { firstTile.insistOnFocus() }

    // Said on screen, because a long press is not something anybody tries on a television unprompted.
    if (profiles.any { !it.isGuest }) {
        Text(
            text = stringResource(R.string.tv_profile_manage_hint),
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 28.dp),
        )
    }
}

/**
 * Naming yourself, and choosing the face that goes with it.
 *
 * **One screen, not two steps.** A television has the room, and a picker behind a "choose avatar"
 * button is a picker most people creating a profile never open — which would leave the feature
 * technically present and actually unused, the exact shape `docs/HOLLOW.md` exists to catch.
 *
 * The order down the screen is the order of the decisions: the name first, because it is the one
 * that is required and the one the on-screen keyboard is already open for, then the faces it
 * generates, then what to do about it. Every step is reachable by pressing Down, which is the
 * only direction a remote has here — the field spends Left and Right on its own cursor.
 */
@Composable
private fun AddProfile(onAdd: (String, String?) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }

    // The candidate the viewer is on, not the key it will become. Kept as a position so it
    // survives the name changing underneath it: the pictures redraw as somebody types, and the
    // one they had chosen stays the one that is chosen.
    var chosen by remember { mutableStateOf(0) }
    val field = remember { FocusRequester() }
    val save = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TvTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.tv_profile_name),
            isLast = true,
            modifier = Modifier
                .width(FIELD_WIDTH)
                .focusRequester(field),
        )

        Text(
            text = stringResource(R.string.tv_profile_pick_avatar),
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 18.dp, bottom = 10.dp),
        )

        AvatarPicker(
            seedBase = name,
            chosen = chosen,
            onChoose = { chosen = it },
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(top = 16.dp)
                .downLandsOn(save),
        ) {
            TvChip(
                label = stringResource(R.string.tv_profile_save),
                isSelected = false,
                modifier = Modifier.focusRequester(save),
                onClick = { if (name.isNotBlank()) onAdd(name, generatedAvatarKey(avatarSeed(name, chosen))) },
            )
            TvChip(
                label = stringResource(R.string.tv_profile_cancel),
                isSelected = false,
                onClick = onCancel,
            )
        }
    }
}

/**
 * The faces on offer: the same generator, run on a dozen salted seeds.
 *
 * **Not a fixed set of pictures.** The seed carries the name being typed, so two people in one
 * household are offered two different dozens rather than the same eight symbols everybody else
 * on every other device also picked from. That is the whole reason for generating them.
 *
 * Selection is separate from focus, and both are drawn. A remote walking this row changes what is
 * highlighted without changing what is chosen — pressing Centre is what chooses — because a row
 * where merely passing over a tile selected it would leave the viewer's choice decided by
 * whichever tile they happened to stop on while on their way to Save.
 */
@Composable
private fun AvatarPicker(
    seedBase: String,
    chosen: Int,
    onChoose: (Int) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup(),
    ) {
        items(count = AVATAR_CHOICES, key = { it }) { index ->
            AvatarChoice(
                seed = avatarSeed(seedBase, index),
                isChosen = index == chosen,
                onClick = { onChoose(index) },
            )
        }
    }
}

/** One candidate face. */
@Composable
private fun AvatarChoice(seed: String, isChosen: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) FOCUSED_SCALE else 1f, label = "avatarScale")

    Box(
        contentAlignment = Alignment.Center,
        // The focusable sits outside the animating scale, as every other focusable in this app
        // does: a focus node whose bounds change every frame makes the row above it chase them,
        // which is #008 and is not being rediscovered here.
        modifier = Modifier
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .focusable(interactionSource = interactionSource)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            // Chosen is a ring, focused is a brighter one. Two states, one affordance, so a
            // viewer can see what they picked from across the room while still knowing where
            // the remote is.
            .border(
                width = if (isFocused || isChosen) 3.dp else 0.dp,
                color = when {
                    isFocused -> Color.White
                    isChosen -> Color.White.copy(alpha = 0.6f)
                    else -> Color.Transparent
                },
                shape = CircleShape,
            )
            .padding(4.dp),
    ) {
        BoringAvatar(seed = seed, size = CHOICE_SIZE)
    }
}

/**
 * The seed behind the [index]th face offered for [name].
 *
 * The design system's, so the phone offers a name the same twelve faces the television does.
 */
private fun avatarSeed(name: String, index: Int): String = offeredFaceSeed(name, index)

/**
 * One tile.
 *
 * Focus scales it and gives it a border, exactly as a poster does — the same affordance in
 * the same app means the same thing. The focusable sits *outside* the animating scale, which
 * is #008's fix and is repeated here rather than rediscovered: a focus node whose bounds
 * change every frame makes whatever scrolls above it chase them.
 */
@Composable
private fun ProfileTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /**
     * The face this profile chose, when the tile stands for a profile at all.
     *
     * Null on Add and on Guest — neither is somebody, and a picture on either would say it
     * was. They keep [icon], which is what the slot held before anyone could choose.
     */
    avatar: String? = null,
    hasAvatar: Boolean = false,
    /**
     * Rename, change face, delete (`FEAT-039`): a long press of Centre, or Menu on the remotes that
     * have one. Null on Add, Guest, and anything else that is not somebody.
     */
    onLongClick: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) FOCUSED_SCALE else 1f, label = "profileScale")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(TILE_WIDTH)
            .onPreviewKeyEvent { event ->
                val isMenu = event.key == Key.Menu && event.type == KeyEventType.KeyUp
                if (isMenu && onLongClick != null) onLongClick()
                isMenu && onLongClick != null
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .focusable(interactionSource = interactionSource)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        /*
         * Circular, and it is the slot a picture goes in.
         *
         * Round because that is what a "who is watching" tile is everywhere a viewer has met
         * one, and the square it used to be read as a card rather than as a person (#016).
         *
         * It is deliberately a fixed round frame with its content centred inside, rather than
         * an icon that happens to be drawn on a round background: `013` INC-F0 fills this with
         * a chosen avatar, and a slot that already clips to a circle takes an image without the
         * screen being laid out a second time.
         */
        Box(
            modifier = Modifier
                .size(TILE_SIZE)
                .clip(CircleShape)
                .background(color = Color.White.copy(alpha = if (isFocused) 0.22f else 0.10f))
                .border(
                    width = if (isFocused) 3.dp else 0.dp,
                    color = if (isFocused) Color.White else Color.Transparent,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (hasAvatar) {
                // Fills the slot the frame was built as. The focus border rings it, so a
                // focused tile still reads as focused with a picture in it (AC-TV-02).
                ProfileAvatar(name = label, avatar = avatar, size = TILE_SIZE)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = if (isFocused) 1f else 0.7f),
                    modifier = Modifier.size(48.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = label,
            color = Color.White.copy(alpha = if (isFocused) 1f else 0.75f),
            fontSize = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        detail?.let {
            Text(
                text = it,
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

private val SCREEN_PADDING = 48.dp
private val TILE_WIDTH = 160.dp
private val TILE_SIZE = 120.dp
private val FIELD_WIDTH = 420.dp
private const val FOCUSED_SCALE = 1.08f
private const val ADD_KEY = "__add__"
private const val GUEST_KEY = "__guest__"

/**
 * How many faces to offer.
 *
 * Twelve fits the panel's width at [CHOICE_SIZE] without the row needing to scroll, which matters
 * more here than choice does: a viewer who has to walk a scrolling row to see the options cannot
 * compare them, and this is a decision worth about four seconds.
 */
private const val AVATAR_CHOICES = OFFERED_FACE_COUNT

/** Small enough that twelve sit on one line, big enough to tell apart from a sofa. */
private val CHOICE_SIZE = 56.dp

/**
 * One profile's name, face and the way out of existence, on a remote (`FEAT-039`).
 *
 * Shared by the chooser — Menu, or a long press of Centre, on a profile's tile — and by Settings →
 * Manage profiles, so there is one editor and one set of words. The same order as [AddProfile]:
 * the name, the faces, then what to do about it, each one press of Down from the last.
 *
 * **No face is chosen until one is pressed**, so Save on a renamed profile keeps the face it had.
 * Delete asks first, in place, and says what goes with the profile; Back from the question keeps it.
 */
@Composable
internal fun TvEditProfile(
    profile: Profile,
    onSave: (name: String, avatar: String?) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var chosen by remember(profile.id) { mutableStateOf(NO_NEW_FACE) }
    var confirmingDelete by remember(profile.id) { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val save = remember { FocusRequester() }
    val keep = remember { FocusRequester() }

    BackHandler(enabled = confirmingDelete) { confirmingDelete = false }

    if (confirmingDelete) {
        LaunchedEffect(Unit) { runCatching { keep.requestFocus() } }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.tv_profile_delete_title, profile.name),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.tv_profile_delete_detail),
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(FIELD_WIDTH)
                    .padding(top = 8.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(top = 16.dp),
            ) {
                // Keep first, and focused: the safe answer is the one a stray press of OK gives.
                TvChip(
                    label = stringResource(R.string.tv_profile_keep),
                    isSelected = false,
                    onClick = { confirmingDelete = false },
                    modifier = Modifier.focusRequester(keep),
                )
                TvChip(
                    label = stringResource(R.string.tv_profile_delete_confirm),
                    isSelected = false,
                    onClick = onDelete,
                )
            }
        }
        return
    }

    LaunchedEffect(profile.id) { runCatching { field.requestFocus() } }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TvTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.tv_profile_name),
            isLast = true,
            modifier = Modifier
                .width(FIELD_WIDTH)
                .focusRequester(field),
        )

        Text(
            text = stringResource(R.string.tv_profile_pick_avatar),
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 18.dp, bottom = 10.dp),
        )

        AvatarPicker(seedBase = name, chosen = chosen, onChoose = { chosen = it })

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .padding(top = 16.dp)
                .downLandsOn(save),
        ) {
            TvChip(
                label = stringResource(R.string.tv_profile_save),
                isSelected = false,
                modifier = Modifier.focusRequester(save),
                onClick = {
                    if (name.isNotBlank()) {
                        val avatar = if (chosen == NO_NEW_FACE) {
                            profile.avatar
                        } else {
                            generatedAvatarKey(avatarSeed(name, chosen))
                        }
                        onSave(name, avatar)
                    }
                },
            )
            TvChip(
                label = stringResource(R.string.tv_profile_delete),
                isSelected = false,
                onClick = { confirmingDelete = true },
            )
            TvChip(
                label = stringResource(R.string.tv_profile_cancel),
                isSelected = false,
                onClick = onCancel,
            )
        }
    }
}

/** The face the profile already has, until one of the offered faces is pressed. */
private const val NO_NEW_FACE = -1
