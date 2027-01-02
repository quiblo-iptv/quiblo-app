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

package dev.quiblo.tv.ui.live

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import coil3.compose.SubcomposeAsyncImage
import dev.quiblo.core.data.GuideOutcome
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Programme
import dev.quiblo.feature.browse.BrowseUiState
import dev.quiblo.feature.browse.BrowseViewModel
import dev.quiblo.feature.browse.di.browseParams
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.common.AmbientRequest
import dev.quiblo.tv.ui.common.LocalAmbientSink
import dev.quiblo.tv.ui.common.TvReturnCursor
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.tv.ui.common.rememberReturnCursor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import dev.quiblo.feature.browse.R as BrowseR

/**
 * The Live channel list.
 *
 * A conventional television channel list rather than a poster grid: a channel's artwork is
 * a small wide logo, and a grid of those is unreadable from across a room.
 */
@Composable
fun TvLiveScreen(
    /** Hands over the whole list, not just the item: the player needs it to zap. */
    onPlay: (List<Channel>, Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = koinViewModel(
        key = "tv-live",
        parameters = { browseParams(MediaKind.LIVE) },
    ),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    /*
     * Puts out whatever the catalogue left lit.
     *
     * The shell's backdrop is fed by focused posters, and a channel row is not one — a live logo
     * is a small wide badge, and lighting a room from it would be lighting it from a wordmark. So
     * this screen has no light of its own and says so, rather than inheriting the colours of a
     * film that was focused two tabs ago.
     */
    val ambientSink = LocalAmbientSink.current
    LaunchedEffect(Unit) { ambientSink(AmbientRequest.None) }

    /**
     * The channels, a page at a time.
     *
     * A live list is the whole of a kind — twenty thousand rows on a real account — and this
     * screen draws about a dozen of them at once. It used to read every one, allocate a domain
     * object per row and hand the lot to a `LazyColumn`, on every emission.
     */
    val channels = viewModel.pagedItems.collectAsLazyPagingItems()
    val cursor = rememberReturnCursor(hasRows = channels.itemCount > 0)

    /**
     * The top of a fresh list, asked about without anything being focused.
     *
     * **This is `017`'s fix, moved rather than dropped.** Nothing has focus when Live opens, and
     * the guide is otherwise fetched only for the row focus rests on — so the whole list drew
     * with no programme against any channel, indefinitely, for anybody who did not happen to stop
     * on one. It used to live in the ViewModel, which could see the list; with the list paged, the
     * screen is what knows which rows exist.
     *
     * Bounded to a fixed ten and deduplicated by the ViewModel, because the restraint it replaces
     * was right about the danger: "fetch for every visible row" against a twenty-thousand-channel
     * account is how this project's provider account was blocked, twice.
     */
    LaunchedEffect(channels.itemSnapshotList.items.firstOrNull()?.id) {
        channels.itemSnapshotList.items.take(GUIDE_PREFETCH_ROWS).forEach(viewModel::onRowVisible)
    }

    /**
     * The row the remote is currently resting on.
     *
     * Guide data is fetched from here rather than from "row became visible", which is what
     * the phone app uses. A held-down D-pad flies through a list far faster than a finger
     * ever scrolls, and fetching per row passed would issue a burst of requests per second
     * — the exact behaviour that got this project's account blocked once already. Only the
     * row focus settles on is worth a request.
     */
    var focusedChannel: Channel? by remember { mutableStateOf(null) }

    /** The channel whose full listing is open, or null when the panel is shut (INC-F4). */
    var guideFor: Channel? by remember { mutableStateOf(null) }

    /** Where in the list that channel was, for when it is not there any more once the panel closes. */
    var guideAt by remember { mutableIntStateOf(0) }
    val favouritesFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(focusedChannel) {
        val channel = focusedChannel ?: return@LaunchedEffect
        delay(FOCUS_SETTLE_MILLIS)
        viewModel.onRowVisible(channel)
    }

    if (state.isLoading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Shelves(state = state, viewModel = viewModel, favouritesFocus = favouritesFocus)

                // A fresh state per category, so the list starts at the top when the filter
                // changes. Carrying a scroll position into a different set of channels leaves the
                // viewer somewhere arbitrary in a list they have not seen — and the position is
                // meaningless anyway, since row 400 of one category is not row 400 of another.
                //
                // Saved, though, because the shell is taken away while a channel plays. It was only
                // remembered, so watching channel 400 and coming back began again at 1 (`BUG-097`).
                val listState = rememberSaveable(
                    state.selectedCategory,
                    state.showsFavourites,
                    saver = LazyListState.Saver,
                ) {
                    LazyListState()
                }

                when {
                    // "No playlist" and "a playlist with no live channels" are two different things
                    // to be told, and only one of them is the viewer's to fix. Search has drawn the
                    // distinction since it was written; this screen told everyone to import a
                    // playlist they had never added, which reads as a failure rather than as a step
                    // they have not taken yet.
                    !state.hasSource -> Message(stringResource(R.string.tv_no_source))

                    // `itemCount` and not a loaded snapshot: a list still fetching its first page
                    // has no items and is not empty, and telling a viewer their provider carries no
                    // channels while it is still being asked is worse than a moment of nothing.
                    channels.loadState.refresh !is LoadState.Loading && channels.itemCount == 0 ->
                        Message(stringResource(nothingHere(state)))

                    // Not an empty list: one drawn with nothing in it forgets where it was scrolled to.
                    channels.itemCount == 0 -> Unit

                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(count = channels.itemCount, key = channels.itemKey { it.id }) { index ->
                            // Null while the page holding this row is still arriving. With
                            // placeholders off that is only ever transient, and drawing nothing for a
                            // frame is the honest answer — a skeleton row would be a second thing to
                            // keep in step with the real one.
                            val channel = channels[index] ?: return@items
                            ChannelRow(
                                // The provider's own ordering is the channel numbering a viewer
                                // knows; the panel's `num` field is not stored, so position stands
                                // in for it.
                                number = index + 1,
                                channel = channel,
                                nowPlaying = state.nowPlaying[channel.stableKey],
                                onFocused = { focusedChannel = channel },
                                // The pages loaded so far, which is what zapping can honestly walk.
                                // It used to be the whole catalogue, and it was only whole because
                                // the screen was paying to read all of it.
                                onClick = {
                                    cursor.open(channel.id)
                                    onPlay(channels.itemSnapshotList.items, index)
                                },
                                onLongClick = {
                                    cursor.open(channel.id)
                                    guideFor = channel
                                    guideAt = index
                                },
                                focusRequester = cursor.requesterFor(channel.id),
                            )
                        }
                    }
                }
            }

            // Along the bottom, under the list rather than in place of it. A guide that is not
            // arriving does not stop anyone watching television, so it is a footnote and never a
            // screen of its own — and this app has no dialogs to put it in either.
            guideTrouble(state.guideOutcome)?.let { message ->
                Text(
                    text = stringResource(message),
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        // Over the list rather than instead of it: this app has no dialogs, and the
        // listing a viewer opened is easier to read with the channel it belongs to still
        // on screen behind it.
        guideFor?.let { channel ->
            GuideFor(
                channel = channel,
                viewModel = viewModel,
                // Back to the channel it was opened from, and not to the first thing on the screen.
                onDismiss = {
                    guideFor = null
                    val rows = channels.itemSnapshotList.items
                    scope.launch { cursor.landOn(channel, guideAt, rows, orElse = favouritesFocus) }
                },
            )
        }
    }
}

/**
 * The categories and the favourites, beside the channels.
 *
 * Only when there is a choice to make. A source with one category, or an M3U with none at all, gets the full
 * width for its channels rather than a rail holding a single row (#002). Having favourites is a choice too,
 * whatever the source is like (`BUG-147`).
 */
@Composable
private fun Shelves(state: BrowseUiState, viewModel: BrowseViewModel, favouritesFocus: FocusRequester) {
    if (state.categories.size <= 1 && !state.hasFavouritesToShow) return
    TvCategoryRail(
        categories = state.categories,
        selectedCategory = state.selectedCategory,
        onSelect = viewModel::selectCategory,
        favouriteCount = state.favouriteCount ?: 0,
        showsFavourites = state.showsFavourites,
        onSelectFavourites = viewModel::selectFavourites,
        favouritesFocus = favouritesFocus,
    )
}

/** The listing of one channel, and the heart over it. */
@Composable
private fun GuideFor(channel: Channel, viewModel: BrowseViewModel, onDismiss: () -> Unit) {
    // Asked for, because the channel in hand is as old as the press that opened this.
    val favourites by viewModel.favouriteKeys.collectAsStateWithLifecycle(initialValue = null)
    TvGuidePanel(
        channel = channel,
        schedule = remember(channel.stableKey) { viewModel.scheduleFor(channel) },
        isFavourite = favourites?.contains(channel.stableKey) ?: channel.isFavorite,
        onToggleFavourite = { viewModel.toggleFavorite(channel) },
        onOpen = { viewModel.requestFullGuide(channel) },
        onDismiss = onDismiss,
    )
}

/**
 * Puts the remote on [channel], which was row [at] before something was open over [rows].
 *
 * A channel that was taken out of the favourites while they were the list has gone from it, so then on the one
 * that is where it was, and on the shelf itself, [orElse], when that was the last of them (`BUG-147`).
 */
private suspend fun TvReturnCursor.landOn(channel: Channel, at: Int, rows: List<Channel>, orElse: FocusRequester) {
    if (rows.isEmpty()) {
        orElse.insistOnFocus()
        return
    }
    if (rows.none { it.id == channel.id }) open(rows[at.coerceAtMost(rows.lastIndex)].id)
    land()
}

/** A list with nothing in it: of the viewer's own, which is where to learn how to fill it, or of the playlist's. */
@StringRes
private fun nothingHere(state: BrowseUiState): Int =
    if (state.showsFavourites) R.string.tv_favourites_empty else R.string.tv_no_channels

/**
 * What to say about a guide that is not arriving, or null when there is nothing to say.
 *
 * **Only two of the five outcomes get a sentence, and that is the design.** `STORED` means the
 * guide works. `UNSUPPORTED` is every M3U playlist and is not news — a playlist has never
 * carried listings and telling somebody so on every visit is nagging, not information.
 * `FAILED` is a network that is already visibly failing at everything else.
 *
 * The two that are left are the two a viewer can act on: their provider is refusing this app,
 * or their provider has no listings for these channels. Those are different conversations to
 * have with a provider, and until now both looked exactly like the guide being broken.
 *
 * A separate function rather than a `when` inside the layout so the mapping can be read — and
 * argued with — without reading Compose.
 */
@StringRes
private fun guideTrouble(outcome: GuideOutcome?): Int? = when (outcome) {
    GuideOutcome.BLOCKED -> R.string.tv_guide_blocked
    GuideOutcome.EMPTY -> R.string.tv_guide_none_from_provider
    GuideOutcome.STORED, GuideOutcome.UNSUPPORTED, GuideOutcome.FAILED, null -> null
}

/** Whatever this screen has to say when it has no list to draw. */
@Composable
private fun Message(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.headlineSmall,
        )
    }
}

/**
 * One channel.
 *
 * Focus is the only cue a viewer has about where they are, so it is loud: a lifted
 * background, a border, and full-strength text against a dimmed rest of the list.
 */
@Composable
internal fun ChannelRow(
    number: Int,
    channel: Channel,
    nowPlaying: Programme?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** Set on the one row a returning viewer should land on. See [rememberReturnCursor]. */
    focusRequester: FocusRequester?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused()
    }

    val contentAlpha by animateFloatAsState(
        targetValue = if (isFocused) 1f else IDLE_ALPHA,
        label = "rowAlpha",
    )

    Row(
        modifier = Modifier
            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isFocused) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) Color.White.copy(alpha = 0.85f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
            )
            // clickable rather than focusable: it is focusable too, and it maps the D-pad
            // centre and Enter onto onClick, which is how a remote "presses" a row.
            //
            // Combined, because holding the centre is the only spare gesture a remote has and
            // INC-F4 spends it on the full listing. A press still plays, which is what all but
            // one press in a hundred means.
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = number.toString(),
            color = Color.White.copy(alpha = contentAlpha * 0.75f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(56.dp),
        )

        ChannelLogo(logoUrl = channel.logoUrl, alpha = contentAlpha)

        Text(
            text = channel.name,
            color = Color.White.copy(alpha = contentAlpha),
            fontSize = 18.sp,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(NAME_SHARE),
        )

        if (channel.isFavorite) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = stringResource(BrowseR.string.browse_favorite),
                tint = Color.White.copy(alpha = contentAlpha),
                modifier = Modifier.size(18.dp),
            )
        }

        // A share of the row and not what a fixed name leaves of it, which beside the categories was
        // the width of two letters (`BUG-123`). Without a guide the name has all of it.
        nowPlaying?.let { NowPlaying(programme = it, alpha = contentAlpha, modifier = Modifier.weight(1f)) }
    }
}

@Composable
private fun ChannelLogo(logoUrl: String?, alpha: Float) {
    Box(
        modifier = Modifier
            .size(width = 64.dp, height = 40.dp)
            .clip(RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (logoUrl.isNullOrBlank()) {
            LogoPlaceholder(alpha)
        } else {
            SubcomposeAsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                loading = { LogoPlaceholder(alpha) },
                error = { LogoPlaceholder(alpha) },
            )
        }
    }
}

@Composable
private fun LogoPlaceholder(alpha: Float) {
    Icon(
        imageVector = Icons.Filled.LiveTv,
        contentDescription = null,
        tint = Color.White.copy(alpha = alpha * 0.4f),
        modifier = Modifier.size(22.dp),
    )
}

/**
 * What is on now, with how far through it is.
 *
 * Not there at all when there is no guide rather than showing a placeholder — an M3U source has no
 * programme data, and an empty row of dashes is worse than nothing (AC-EPG-04).
 */
@Composable
private fun NowPlaying(programme: Programme, alpha: Float, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis()
    val span = (programme.endEpochMillis - programme.startEpochMillis).coerceAtLeast(1L)
    val progress = ((now - programme.startEpochMillis).toFloat() / span).coerceIn(0f, 1f)

    Column(modifier = modifier) {
        Text(
            text = programme.title,
            color = Color.White.copy(alpha = alpha * 0.85f),
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .fillMaxWidth(PROGRESS_WIDTH_FRACTION)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = alpha * 0.20f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(3.dp)
                    .background(Color.White.copy(alpha = alpha * 0.75f)),
            )
        }
    }
}

/**
 * How long focus must rest on a row before its guide is fetched.
 *
 * Long enough that scrolling past a row costs nothing, short enough that stopping on one
 * feels immediate.
 */
private const val FOCUS_SETTLE_MILLIS = 450L

/**
 * How many rows of a fresh list are asked about without being focused.
 *
 * About a screenful, which is what makes the list look answered rather than empty. A fixed
 * number and not a fraction of the account: "per visible row" against a twenty-thousand-channel
 * account is how this project's provider blocked it, twice.
 */
private const val GUIDE_PREFETCH_ROWS = 10
private const val IDLE_ALPHA = 0.6f
private const val PROGRESS_WIDTH_FRACTION = 0.5f

/** The channel's name beside what is on it, as shares of what the number and the logo leave. */
private const val NAME_SHARE = 1.3f
