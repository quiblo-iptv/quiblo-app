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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.SubcomposeAsyncImage
import dev.quiblo.core.common.cleanedForDisplay
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.designsystem.posterLift
import dev.quiblo.feature.browse.di.forYouParams
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * Home: the television's For You tab, on a phone.
 *
 * **The same screen answering the same questions, from the same ViewModel.** The featured titles
 * across the top, what was left half-watched, then four shelves: what the world is watching of
 * the films and of the series this provider carries, what the provider added this month, and what
 * this viewer may like. `020` built all of it as shared code and left the phone out on purpose —
 * "a phone screen would be UI work only" — and this is that work. Nothing below the screen is new:
 * the rows, their caching, the two requests a week and the suggestions arithmetic are exactly the
 * television's, which is what lets a household with both see the same shelves on each.
 *
 * **What it does not take from the television is the remote's machinery.** The focus growth, the
 * reserved space around a focused tile, the scroll-stability rules of defect #008 — all of that is
 * an answer to a D-pad, and a finger has none of the problems it solves. The shelves here are
 * plain `LazyRow`s of the phone's own posters.
 *
 * **A shelf with nothing on it is not drawn**, and neither is the slider: no metadata key, an
 * unscanned catalogue, a fresh profile each simply remove a row. See [homeRows].
 *
 * @param onOpen what a tap on any title does. The shell decides — a film's or a series' own
 *   screen, or the player for a channel — so this screen and the catalogue tabs cannot disagree.
 * @param onPick opens Pick for me, on films or on series (`FEAT-055`).
 */
@Composable
fun HomeScreen(
    onOpen: (Channel) -> Unit,
    onPick: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: BrowseViewModel = koinViewModel(
        // Not display text: a Koin scope key, never rendered.
        key = "home",
        parameters = { forYouParams() },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    HomeContent(
        state = state,
        onOpen = onOpen,
        // A film the provider has since dropped resolves to nothing and does nothing, which is
        // the honest outcome — as on every other tab.
        onOpenHistory = { entry -> scope.launch { viewModel.channelForHistory(entry)?.let(onOpen) } },
        onRemoveHistory = viewModel::removeFromHistory,
        onToggleFavorite = viewModel::toggleFavorite,
        onShuffle = viewModel::shuffleHeroItems,
        onVisible = viewModel::onPosterVisible,
        onPick = onPick,
        modifier = modifier,
    )
}

/**
 * Everything Home draws, from a state and nothing else.
 *
 * Apart from [HomeScreen] so the screen can be drawn at a phone's width without a ViewModel, a
 * database or a network — `ProfileChooserContent`'s split, for the same reason.
 */
@Composable
@Suppress("LongParameterList") // One for each thing that can be tapped on it.
internal fun HomeContent(
    state: BrowseUiState,
    onOpen: (Channel) -> Unit,
    onOpenHistory: (HistoryEntry) -> Unit,
    onRemoveHistory: (HistoryEntry) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShuffle: () -> Unit,
    onVisible: (Channel) -> Unit,
    onPick: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    /*
     * Which unavailable tile has been tapped, if any — the television's answer, at a thumb.
     *
     * One at a time and by the tile's own key, so tapping a second one moves the sentence rather
     * than lighting two. No dialog and no snackbar: a tap that says "not yet" in the line under the
     * title it was asked of is the lightest way to say it, and it is where the eye already is.
     */
    var pressedUnavailable by rememberSaveable { mutableStateOf<String?>(null) }

    val rows = remember(state.items, state.extraRows) { homeRows(state.items, state.extraRows) }

    when {
        state.isLoading -> Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }

        !state.hasSource -> CentredMessage(stringResource(R.string.browse_no_source), modifier)

        // Two different facts. A playlist that dates nothing has no "this month" to be empty, so
        // saying nothing was added this month would be a claim about dates nobody made.
        //
        // Neither is said over a catalogue with something in it to pick from: a month with nothing new is a
        // shelf that is not there.
        rows.isEmpty() && state.heroItems.isEmpty() && state.history.isEmpty() && state.pickKinds.isEmpty() ->
            CentredMessage(
                stringResource(
                    if (state.orderedByDate) R.string.home_recently_added_none else R.string.home_no_films_or_series,
                ),
                modifier,
            )

        else -> LazyColumn(
            contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(SHELF_GAP),
            modifier = modifier.fillMaxSize(),
        ) {
            if (state.heroItems.isNotEmpty()) {
                item(key = HERO_KEY) {
                    HomeHero(
                        items = state.heroItems,
                        onOpen = onOpen,
                        onToggleFavorite = onToggleFavorite,
                        onShuffle = onShuffle,
                    )
                }
            }

            if (state.history.isNotEmpty()) {
                item(key = HISTORY_KEY) {
                    ContinueWatchingRow(
                        entries = state.history,
                        posters = state.posters,
                        onClick = onOpenHistory,
                        onRemove = onRemoveHistory,
                    )
                }
            }

            // Above the shelves and not among them. A shelf is for somebody who is looking, and this is for
            // somebody who has given up on that.
            if (state.pickKinds.isNotEmpty()) {
                item(key = PICK_KEY) {
                    PickTiles(kinds = state.pickKinds, coversOf = state::pickCovers, onPick = onPick)
                }
            }

            items(items = rows, key = { it.id.keyPrefix }) { row ->
                HomeShelf(
                    row = row,
                    title = row.id.title(orderedByDate = state.orderedByDate),
                    ratings = state.ratings,
                    posters = state.posters,
                    pressedUnavailable = pressedUnavailable,
                    onVisible = onVisible,
                    onTileClick = { tile ->
                        val channel = tile.channel
                        if (channel == null) {
                            pressedUnavailable = tile.key
                        } else {
                            pressedUnavailable = null
                            onOpen(channel)
                        }
                    },
                )
            }
        }
    }
}

/** A shelf's heading, in the television's words. */
@Composable
private fun HomeRowId.title(orderedByDate: Boolean): String = stringResource(
    when (this) {
        HomeRowId.POPULAR_MOVIES -> R.string.home_row_popular_movies
        HomeRowId.POPULAR_SERIES -> R.string.home_row_popular_series
        // A provider that dates its catalogue gives a genuine "recently added"; a playlist that
        // dates nothing gives the end of its own list, which is not a claim about when.
        HomeRowId.RECENTLY_ADDED ->
            if (orderedByDate) R.string.home_row_recently_added else R.string.home_row_latest_in_playlist
        HomeRowId.YOU_MAY_LIKE -> R.string.home_row_you_may_like
    },
)

@Composable
private fun HomeShelf(
    row: HomeRow,
    title: String,
    ratings: Map<String, Double>,
    posters: Map<String, String>,
    pressedUnavailable: String?,
    onVisible: (Channel) -> Unit,
    onTileClick: (HomeTile) -> Unit,
) {
    val because = stringResource(R.string.home_because_you_watched, CAUSE_PLACEHOLDER)
    val notAvailable = stringResource(R.string.home_not_available_yet)

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            // The television's row heading, as the continue-watching strip draws it.
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(items = row.tiles, key = { it.key }) { tile ->
                val channel = tile.channel
                // Artwork and a score for what is on screen, as the television asks for its
                // rows. Once per title per session, four at a time, and only ever the metadata
                // service: the ViewModel keeps the guards, and a cached answer costs nothing.
                if (channel != null) {
                    LaunchedEffect(channel.stableKey) { onVisible(channel) }
                }
                HomePosterTile(
                    tile = tile,
                    // The provider's own artwork first, the metadata service's only in its place.
                    artworkUrl = tile.artworkUrl ?: channel?.let { posters[it.stableKey] },
                    rating = channel?.let { ratings[it.stableKey] },
                    // On the shelves that mix films and series. A popular shelf is headed by its
                    // kind and says it once there instead.
                    showKindBadge = !row.id.isRanked,
                    caption = when {
                        tile.key == pressedUnavailable -> notAvailable
                        else -> tile.becauseOf?.let { because.replace(CAUSE_PLACEHOLDER, it) }
                    },
                    captionLines = row.captionLines,
                    onClick = { onTileClick(tile) },
                )
            }
        }
    }
}

/**
 * One poster on a shelf: the phone's poster, with the two things a For You tile adds — a number
 * beside it on a ranking, and a line under it saying why it is here.
 */
@Composable
private fun HomePosterTile(
    tile: HomeTile,
    artworkUrl: String?,
    rating: Double?,
    showKindBadge: Boolean,
    caption: String?,
    captionLines: Int,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isReachedFor = isPressed || isFocused || isHovered

    // Nothing behind an unavailable title, so nothing to light the room for.
    LightTheRoomWhileReachedFor(isReachedFor = isReachedFor, artworkUrl = artworkUrl.takeIf { tile.isPlayable })

    // The figure first, so the poster drawn after it covers the foot tucked underneath.
    Row(verticalAlignment = Alignment.Top) {
        tile.rank?.let { RankFigure(rank = it, dimmed = !tile.isPlayable) }

        // The whole tile is the button, title and reason included, and only the picture lifts. A
        // thumb lands on a name as often as on a poster, and TalkBack reads the tile as one thing:
        // its score, its kind, its name and why it is here.
        Column(
            modifier = Modifier
                .width(TILE_WIDTH)
                .hoverable(interactionSource)
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(POSTER_ASPECT_RATIO)
                    .posterLift(interactionSource, POSTER_SHAPE)
                    .clip(POSTER_SHAPE)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                PosterArtwork(
                    url = artworkUrl,
                    // Recognisable, and plainly not available.
                    modifier = Modifier.alpha(if (tile.isPlayable) 1f else UNAVAILABLE_ARTWORK_ALPHA),
                )
                PosterOverlays(
                    kind = tile.kind,
                    rating = rating,
                    showKindBadge = showKindBadge,
                    isPlayable = tile.isPlayable,
                )
            }

            Text(
                text = tile.title.cleanedForDisplay(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (isReachedFor) 1f else IDLE_TITLE_ALPHA),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp),
            )

            // The line is kept for every tile of a row that has any, so the row has an even foot
            // and a tapped unavailable tile has somewhere to answer without anything moving.
            if (captionLines > 0) {
                Text(
                    text = caption.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minLines = captionLines,
                    maxLines = captionLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 2.dp),
                )
            }
        }
    }
}

@Composable
internal fun PosterArtwork(url: String?, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) {
        ArtworkPlaceholder()
        return
    }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize(),
        loading = { ArtworkPlaceholder() },
        error = { ArtworkPlaceholder() },
    )
}

@Composable
private fun ArtworkPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
    }
}

/**
 * The score in one top corner and the kind — or the fact it cannot be opened — in the other.
 *
 * One badge or the other on the right rather than both: "Unavailable" is the more useful of the
 * two facts by a distance, and two plates stacked in one corner of a small poster is a poster
 * nobody can see. The television's rule, for the television's reason.
 */
@Composable
private fun BoxScope.PosterOverlays(kind: MediaKind, rating: Double?, showKindBadge: Boolean, isPlayable: Boolean) {
    val badge = when {
        !isPlayable -> stringResource(R.string.home_unavailable)
        showKindBadge -> kindBadgeRes(kind)?.let { stringResource(it) }
        else -> null
    }
    if (rating == null && badge == null) return

    // A short wash under the badges only, so a plate holds on a white poster.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(BADGE_WASH_HEIGHT)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = BADGE_WASH_ALPHA), Color.Transparent))),
    )
    rating?.let { RatingBadge(rating = it, modifier = Modifier.align(Alignment.TopStart).padding(5.dp)) }
    badge?.let { label ->
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .background(Color.Black.copy(alpha = KIND_BADGE_ALPHA), RoundedCornerShape(6.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/** "Movie" or "Series", singular, for one poster. Null for a channel, which a shelf never holds. */
private fun kindBadgeRes(kind: MediaKind): Int? = when (kind) {
    MediaKind.VOD -> R.string.home_kind_movie
    MediaKind.SERIES -> R.string.home_kind_series
    MediaKind.LIVE -> null
}

/**
 * A ranking's number, drawn large beside its poster with its foot tucked under the cover.
 *
 * The television's figure at a phone's size. **The gutter is [RANK_GUTTER_WIDTH] whatever the
 * number is**, so a "10" tile is as wide as a "1" tile and the shelf keeps an even rhythm; the
 * figure is drawn wider than the gutter and never measured wider. It is pushed right by
 * [RANK_TUCK], under the edge of the poster drawn after it, so the number and the picture read as
 * one object rather than as a label beside a picture.
 *
 * **Centred in its gutter, where the television right-aligns.** A "1" is a narrow glyph, and
 * pinned to the poster's edge and then tucked under it, only a sliver of it was left on a phone —
 * the number that most needed reading was the one that could not be. Centred, a narrow figure
 * stands clear and a wide one reaches under the cover by about its own overhang.
 *
 * In the theme's ink rather than in white: the television is always dark, and a phone may not be.
 */
@Composable
private fun RankFigure(rank: Int, dimmed: Boolean) {
    val figure = rank.toString()
    val size = if (figure.length > 1) RANK_SIZE_TWO_DIGITS else RANK_SIZE
    val strength = if (dimmed) RANK_DIMMED_ALPHA else 1f
    val ink = MaterialTheme.colorScheme.onBackground
    val outline = with(LocalDensity.current) { RANK_OUTLINE.toPx() }
    val placement = Modifier
        .wrapContentWidth(align = Alignment.CenterHorizontally, unbounded = true)
        .offset(x = RANK_TUCK, y = RANK_DROP)
    val shape = TextStyle(
        fontFamily = QuibloDisplayFamily,
        fontSize = size,
        lineHeight = size,
        fontWeight = FontWeight.Black,
        letterSpacing = RANK_TRACKING,
    )

    Box(
        modifier = Modifier
            .width(RANK_GUTTER_WIDTH)
            .height(TILE_WIDTH / POSTER_ASPECT_RATIO),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            text = figure,
            style = shape.copy(
                brush = Brush.verticalGradient(
                    listOf(ink.copy(alpha = RANK_FILL_TOP * strength), ink.copy(alpha = RANK_FILL_FOOT * strength)),
                ),
            ),
            maxLines = 1,
            softWrap = false,
            modifier = placement,
        )
        Text(
            text = figure,
            color = ink.copy(alpha = RANK_OUTLINE_ALPHA * strength),
            style = shape.copy(drawStyle = Stroke(width = outline)),
            maxLines = 1,
            softWrap = false,
            modifier = placement,
        )
    }
}

/** Stands in for the watched title inside the formatted sentence, so each tile can fill its own. */
private const val CAUSE_PLACEHOLDER = "\u0000cause\u0000"

/** Lazy keys for what is above the shelves. Constant, and unlike any tile's key. */
private const val HERO_KEY = "home-hero"
private const val HISTORY_KEY = "home-continue"
private const val PICK_KEY = "home-pick"

/** Narrower than a grid cell, so three and a bit fit a phone and the shelf reads as one. */
private val TILE_WIDTH = 112.dp
private val TILE_GAP = 10.dp
private val SHELF_GAP = 20.dp
private val POSTER_SHAPE = RoundedCornerShape(8.dp)
private const val POSTER_ASPECT_RATIO = 2f / 3f
private const val IDLE_TITLE_ALPHA = 0.78f

private const val BADGE_WASH_HEIGHT = 0.28f
private const val BADGE_WASH_ALPHA = 0.45f
private const val KIND_BADGE_ALPHA = 0.6f
private const val UNAVAILABLE_ARTWORK_ALPHA = 0.4f

private val RANK_SIZE = 76.sp
private val RANK_SIZE_TWO_DIGITS = 54.sp
private val RANK_TRACKING = (-4).sp
private val RANK_GUTTER_WIDTH = 38.dp
private val RANK_TUCK = 8.dp
private val RANK_DROP = 6.dp
private val RANK_OUTLINE = 1.5.dp
private const val RANK_OUTLINE_ALPHA = 0.85f
private const val RANK_FILL_TOP = 0.45f
private const val RANK_FILL_FOOT = 0.05f
private const val RANK_DIMMED_ALPHA = 0.45f
