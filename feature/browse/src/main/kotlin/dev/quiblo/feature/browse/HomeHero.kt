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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.quiblo.core.common.cleanedForDisplay
import dev.quiblo.core.model.Channel
import dev.quiblo.designsystem.LocalAmbientArtwork
import kotlinx.coroutines.delay

/**
 * The featured titles across the top of Home: the television's hero slider, for a thumb.
 *
 * **The same five titles as the television, from the same place** — `BrowseViewModel` picks them
 * from the shelves below, among the titles that already have a picture and a plot cached, so the
 * slider costs no request of its own. When none has one yet it is simply absent, and the shelves
 * start at the top of the screen.
 *
 * **Swiped rather than stepped.** The television walks its slider with Left and Right; a phone
 * already has a gesture for "the next one along", and the dots under it are where you are rather
 * than buttons. It still moves on by itself, every [CYCLE_MILLIS], the television's pace — and
 * stops while a finger is on it, because a card that slides away mid-swipe is a card fighting the
 * person holding it.
 *
 * Lights the room from the title on show, as the television's does: that slider is where the
 * television's ambient light first came from. See [LocalAmbientArtwork].
 */
@Composable
internal fun HomeHero(
    items: List<HeroItem>,
    onOpen: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    /*
     * Which five, by identity rather than by value.
     *
     * Tapping the heart on the third title re-stamps the list with a new copy of that channel, so
     * the list is not equal to the one before it. Keying the pager on the list would throw the
     * slider back to the first title under the finger that just tapped the third. Keyed on who is
     * in it, a heart keeps the page, Shuffle — a new five — starts again at the first, and coming
     * back from a film's screen finds the slider where it was left.
     */
    val identity = remember(items) { items.joinToString(IDENTITY_SEPARATOR) { it.channel.stableKey } }
    key(identity) {
        val pagerState = rememberPagerState(pageCount = { items.size })
        HeroPager(
            items = items,
            pagerState = pagerState,
            onOpen = onOpen,
            onToggleFavorite = onToggleFavorite,
            onShuffle = onShuffle,
            modifier = modifier,
        )
    }
}

@Composable
private fun HeroPager(
    items: List<HeroItem>,
    pagerState: PagerState,
    onOpen: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pagerState, isDragged, pagerState.settledPage) {
        if (isDragged || items.size < 2) return@LaunchedEffect
        delay(CYCLE_MILLIS)
        pagerState.animateScrollToPage((pagerState.settledPage + 1) % items.size)
    }

    // The settled page rather than the current one, so a swipe that is let go halfway does not
    // light the room for a title that then slides back out.
    val shown = items.getOrNull(pagerState.settledPage)
    val ambientSink = LocalAmbientArtwork.current
    LaunchedEffect(shown?.channel?.stableKey) {
        shown?.let { ambientSink(it.metadata.backdropUrl ?: it.metadata.posterUrl) }
    }

    val position = stringResource(R.string.home_hero_position, pagerState.currentPage + 1, items.size)

    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pagerState,
            // A sliver of the next card at each edge, so the slider says it can be swiped without
            // a word of instruction.
            contentPadding = PaddingValues(horizontal = PAGE_INSET),
            pageSpacing = PAGE_GAP,
            key = { page -> items[page].channel.stableKey },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = position },
        ) { page ->
            val item = items[page]
            HeroCard(
                item = item,
                onOpen = { onOpen(item.channel) },
                onToggleFavorite = { onToggleFavorite(item.channel) },
                onShuffle = onShuffle,
            )
        }

        if (items.size > 1) {
            PageDots(
                count = items.size,
                current = pagerState.currentPage,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun HeroCard(
    item: HeroItem,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShuffle: () -> Unit,
) {
    val metadata = item.metadata

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(HERO_HEIGHT)
            .clip(HERO_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onOpen),
    ) {
        AsyncImage(
            model = metadata.backdropUrl ?: metadata.posterUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Black whatever the theme: everything over it is white, and it is drawn on a picture
        // rather than on the room, so the theme's contrast guarantees do not reach it.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = TOP_SCRIM_ALPHA),
                        SCRIM_CLEAR_STOP to Color.Transparent,
                        1f to Color.Black.copy(alpha = FOOT_SCRIM_ALPHA),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                // A tablet's card is a banner; the words keep a reading width inside it. The cap
                // comes first: after a fill, the fill's own width would win.
                .widthIn(max = TEXT_MAX_WIDTH)
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = item.channel.name.cleanedForDisplay(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val genres = metadata.genres.take(MAX_GENRES).joinToString(GENRE_SEPARATOR)
            if (metadata.rating != null || genres.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    metadata.rating?.let { rating ->
                        RatingBadge(rating = rating)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = genres,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = GENRE_ALPHA),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            metadata.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                Text(
                    text = overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = OVERVIEW_ALPHA),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                // Opens the title rather than starting it, as the television's does and as every
                // other way into a film on this phone does: whether to resume is the viewer's
                // choice, and the film's own screen is where it is offered.
                Button(
                    onClick = onOpen,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.home_hero_play), fontWeight = FontWeight.SemiBold)
                }

                // The heart says what the state is, and nothing else — no plate and no colour of
                // its own, which is what the television's settled on (`029` #2, `030` #4).
                val isFavourite = item.channel.isFavorite
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = stringResource(
                            if (isFavourite) R.string.browse_favorite_remove else R.string.browse_favorite_add,
                        ),
                        tint = Color.White,
                    )
                }
            }
        }

        // Another five, for a viewer who wants none of these. In the card's corner rather than
        // beside the dots, where a thumb reaching for the next card would find it by accident.
        IconButton(
            onClick = onShuffle,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Shuffle,
                contentDescription = stringResource(R.string.home_hero_shuffle),
                tint = Color.White.copy(alpha = SHUFFLE_ALPHA),
            )
        }
    }
}

/** Where the slider is. Decoration: the pager itself tells TalkBack which page is on show. */
@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clearAndSetSemantics { },
    ) {
        repeat(count) { index ->
            val isCurrent = index == current
            // A pill for the current page rather than a bigger dot: wider reads as "here" at a
            // glance, and the row does not jump in height as the slider moves.
            val width by animateDpAsState(if (isCurrent) DOT_CURRENT_WIDTH else DOT_SIZE, label = "dotWidth")
            val colour by animateColorAsState(
                ink.copy(alpha = if (isCurrent) DOT_CURRENT_ALPHA else DOT_IDLE_ALPHA),
                label = "dotColour",
            )
            Box(
                modifier = Modifier
                    .height(DOT_SIZE)
                    .width(width)
                    .background(colour, CircleShape),
            )
        }
    }
}

/** The television's pace: long enough to read a title and its first line, short enough to move. */
private const val CYCLE_MILLIS = 8_000L

private val HERO_HEIGHT = 288.dp
private val HERO_SHAPE = RoundedCornerShape(16.dp)
private val PAGE_INSET = 16.dp
private val PAGE_GAP = 10.dp
private val TEXT_MAX_WIDTH = 560.dp

/** Light at the top for the shuffle control; clear through the middle; dark under the words. */
private const val TOP_SCRIM_ALPHA = 0.35f
private const val SCRIM_CLEAR_STOP = 0.3f
private const val FOOT_SCRIM_ALPHA = 0.92f

private const val MAX_GENRES = 3
private const val GENRE_SEPARATOR = " • "
private const val GENRE_ALPHA = 0.8f
private const val OVERVIEW_ALPHA = 0.75f
private const val SHUFFLE_ALPHA = 0.85f

private val DOT_SIZE = 6.dp
private val DOT_CURRENT_WIDTH = 18.dp
private const val DOT_CURRENT_ALPHA = 0.9f
private const val DOT_IDLE_ALPHA = 0.3f

/** Joins the five titles' keys into the one value the slider is keyed on. Never rendered. */
private const val IDENTITY_SEPARATOR = "\n"
