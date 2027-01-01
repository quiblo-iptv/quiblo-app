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

package dev.quiblo.tv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import dev.quiblo.core.common.cleanedForDisplay
import dev.quiblo.core.data.TitleVersion
import dev.quiblo.core.data.WatchedChange
import dev.quiblo.core.model.TitleMetadata
import dev.quiblo.designsystem.AutoDirection
import dev.quiblo.designsystem.QuibloDisplayFamily
import dev.quiblo.designsystem.travellingGlow
import dev.quiblo.feature.browse.WATCHED_NOTICE_MILLIS
import dev.quiblo.feature.browse.messageRes
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.common.TvChip
import dev.quiblo.tv.ui.common.rememberArtworkChain
import kotlinx.coroutines.delay
import dev.quiblo.feature.browse.R as BrowseR

/**
 * The parts a film and a series detail screen both need.
 *
 * Shared rather than written twice because #005 and #007 ask for the same things about two
 * different kinds of title — artwork, a plot, a score, a cast, and a way to start watching.
 * Two copies is how one of them ends up with the age rating and the other does not.
 */

/**
 * Cover art, at a size a poster actually reads at from across a room.
 *
 * [urls] best first — the panel's picture, then the metadata service's. One that will not load
 * hands over to the next, so a dead provider link shows the TMDB poster rather than an icon.
 *
 * @param retry what "Reload info" answered, or null. Each answer tries every picture again from
 *   the top — including ones this session had given up on — so a provider link that has come
 *   back is shown again, and a poster the reload just found is shown at all.
 */
@Composable
fun DetailArtwork(urls: List<String?>, modifier: Modifier = Modifier, retry: Any? = null) {
    val artwork = rememberArtworkChain(urls, retry = retry)
    val url = artwork.url
    Box(
        modifier = modifier
            .width(ARTWORK_WIDTH)
            .aspectRatio(POSTER_ASPECT_RATIO)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center,
    ) {
        if (url == null) {
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.3f),
                modifier = Modifier.size(48.dp),
            )
        } else {
            SubcomposeAsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { artwork.failed(url) },
            )
        }
    }
}

/**
 * The one-line facts: score, year, length, age rating, genres.
 *
 * Anything absent is omitted rather than shown blank. A panel supplies some of these and a
 * metadata service the rest, and a row of empty labels is worse than a shorter row.
 *
 * The order is the order a listings page uses, and it is not arbitrary: the score decides
 * whether to read on, the year and the length decide whether to start it tonight, and the
 * genres are the widest and go last so the truncation lands on them.
 */
@Composable
fun DetailFacts(
    rating: Double?,
    ageRating: String?,
    genres: List<String>,
    /** The year of release, or of a series' first broadcast. */
    year: Int? = null,
    /** Already written out — `1h 52m`. See `runtimeLabel`. A series has none. */
    runtime: String? = null,
    /** Anything else this kind of title carries. A series puts its season count here. */
    extra: String? = null,
) {
    val parts = buildList {
        rating?.let { add("★ %.1f".format(it)) }
        year?.let { add(it.toString()) }
        runtime?.takeIf { it.isNotBlank() }?.let(::add)
        extra?.takeIf { it.isNotBlank() }?.let(::add)
        ageRating?.takeIf { it.isNotBlank() }?.let(::add)
        genres.takeIf { it.isNotEmpty() }?.let { add(it.joinToString(", ")) }
    }
    if (parts.isEmpty()) return

    Text(
        text = parts.joinToString("  ·  "),
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 15.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/**
 * The plot, and who made it.
 *
 * [isEnriching] exists because "not asked yet" and "asked, and there is nothing" look
 * identical in the data and must not look identical on screen — asserting "no description"
 * for the moment before the answer lands reads as a wrong answer rather than a pending one.
 */
@Composable
fun DetailOverview(
    overview: String?,
    isEnriching: Boolean,
    author: String? = null,
    authorLabel: String? = null,
    cast: List<String> = emptyList(),
) {
    when {
        isEnriching && overview.isNullOrBlank() -> Text(
            text = "…",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 16.sp,
            modifier = Modifier.padding(top = 14.dp),
        )

        !overview.isNullOrBlank() -> AutoDirection(overview) {
            Text(
                text = overview,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 16.sp,
                lineHeight = 24.sp,
                maxLines = OVERVIEW_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
            )
        }
    }

    if (!author.isNullOrBlank() && !authorLabel.isNullOrBlank()) {
        Text(
            text = "$authorLabel: $author",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 14.sp,
            modifier = Modifier.padding(top = 10.dp),
        )
    }

    if (cast.isNotEmpty()) {
        Text(
            text = cast.joinToString(", "),
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 14.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun detailButtonBackgroundColor(isFocused: Boolean, isPrimary: Boolean): Color =
    when {
        isFocused -> Color.White
        isPrimary -> Color.White.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.10f)
    }

@Composable
private fun DetailButtonContent(
    icon: ImageVector?,
    label: String?,
    contentDescription: String?,
    isFocused: Boolean,
    isPrimary: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isFocused) Color.Black else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }

        if (label != null) {
            Text(
                text = label,
                // Inverted while focused: a white fill needs dark text, and the focused control
                // has to be unmistakable from the other side of a room.
                color = if (isFocused) Color.Black else Color.White,
                fontSize = 15.sp,
                fontWeight = if (isPrimary || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                // Clipped was the default and it is the worse of the two failures: "Add to
                // favourites" was cut mid-word with nothing to say it had been (#014). The row
                // these sit in wraps now, so this should not fire — it is here for the label that
                // is longer in some other language than any of ours is in English.
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * What the line under the actions is saying, told to it by the actions themselves.
 *
 * @property onArrived the remote has reached another button, so whatever was being said about the last one is over.
 */
@Stable
private class TvActionLine(val onArrived: () -> Unit) {
    var name by mutableStateOf("")
}

private val LocalActionLine = staticCompositionLocalOf<TvActionLine?> { null }

/**
 * A title's buttons, and a line under them that names the one the remote is on (`FEAT-054`).
 *
 * All but the first are pictures, and with the eye there are two of them that keep the title in a list. From a
 * sofa nobody finds out which is which by pressing. The line is also where the eye's answer goes: most of what
 * pressing it does happens on another tab.
 *
 * **Its height is there whether or not it says anything.** The actions sit in a page that scrolls, and a line that
 * came and went would move everything under it each time the remote passed a button that has its name on it.
 *
 * Wraps rather than overflows. A `Row` cannot make room it does not have: with a resume button, a start-again
 * button, a favourites button and a history one, the last of them ran off the edge and was cut mid-word (#014).
 * Shortening a label buys one release and loses the next one to a translation. Wrapping cannot be lost that way,
 * and a second line of buttons is reachable by the D-pad for free because it is still one focus group.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailActions(
    change: WatchedChange?,
    onChangeRead: () -> Unit,
    modifier: Modifier = Modifier,
    buttons: @Composable () -> Unit,
) {
    val changeRead by rememberUpdatedState(onChangeRead)
    val line = remember { TvActionLine(onArrived = { changeRead() }) }
    LaunchedEffect(change) {
        if (change == null) return@LaunchedEffect
        delay(WATCHED_NOTICE_MILLIS)
        changeRead()
    }

    Column(modifier = modifier) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(top = 14.dp)
                .onFocusChanged { if (!it.hasFocus) line.name = "" }
                .focusGroup(),
        ) {
            CompositionLocalProvider(LocalActionLine provides line, content = buttons)
        }
        Text(
            text = change?.let { stringResource(it.messageRes) } ?: line.name,
            color = if (change == null) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primary,
            fontSize = 14.sp,
            lineHeight = ACTION_LINE_TEXT,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 8.dp)
                .height(ACTION_LINE_HEIGHT)
                .fillMaxWidth(),
        )
    }
}

/** "I've seen this", beside the heart and as independent of it as the heart is of everything else. */
@Composable
internal fun WatchedButton(isWatched: Boolean, onToggle: () -> Unit, onFocus: (() -> Unit)? = null) {
    DetailButton(
        icon = if (isWatched) Icons.Filled.Visibility else Icons.Outlined.Visibility,
        contentDescription = stringResource(
            if (isWatched) BrowseR.string.watched_unmark else BrowseR.string.watched_mark,
        ),
        onClick = onToggle,
        onFocus = onFocus,
    )
}

/** A focusable action. The only kind of control these screens have. */
@Composable
fun DetailButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    isPrimary: Boolean = false,
    onFocus: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val line = LocalActionLine.current
    LaunchedEffect(isFocused) {
        if (isFocused) {
            line?.onArrived()
            onFocus?.invoke()
        }
    }
    // Apart from the arriving, because pressing a button renames it without the remote having gone anywhere.
    LaunchedEffect(isFocused, label, contentDescription) {
        if (isFocused) line?.name = contentDescription.takeIf { label == null }.orEmpty()
    }

    Box(
        modifier = modifier
            .background(
                color = detailButtonBackgroundColor(isFocused, isPrimary),
                shape = RoundedCornerShape(10.dp),
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) Color.White else Color.Transparent,
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            // Only on the primary action, only while the remote is elsewhere, and at a third of
            // the search field's brightness. It says "this is the one" to somebody scanning the
            // screen; it must not compete with the focus ring or with the form above it.
            .travellingGlow(
                isActive = isPrimary && !isFocused,
                cornerRadius = 10.dp,
                intensity = PRIMARY_GLOW,
            )
            .padding(
                horizontal = if (label != null) 18.dp else 14.dp,
                vertical = 9.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        DetailButtonContent(
            icon = icon,
            label = label,
            contentDescription = contentDescription,
            isFocused = isFocused,
            isPrimary = isPrimary,
        )
    }
}

/** Title, big, with whatever the provider called it. */
@Composable
fun DetailTitle(title: String) {
    val cleaned = title.cleanedForDisplay()
    AutoDirection(cleaned) {
        Text(
            text = cleaned,
            color = Color.White,
            fontSize = 26.sp,
            // Without an explicit line height the default is too tight for type this large
            // and the two lines overlap — visible immediately on any title long enough to
            // wrap, which on a panel's own naming is most of them.
            lineHeight = 33.sp,
            fontFamily = QuibloDisplayFamily,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = TITLE_TRACKING,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Centres a message — loading, or a title the provider has since dropped. */
@Composable
fun DetailMessage(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.headlineSmall,
        )
    }
}

/** Whatever the metadata service knew, or nothing at all when it was never asked. */
fun TitleMetadata?.genresOrEmpty(): List<String> = this?.genres.orEmpty()

/** The gap between the artwork and everything written beside it. */
val DETAIL_COLUMN_GAP = 32.dp

/**
 * Cover width, sized for the screen rather than for a design mock.
 *
 * The target panel is 960x540dp, and after overscan there are 444dp of height to spend. At
 * the old 260dp the artwork alone was 390dp of that — nearly the whole screen — which left a
 * sliver for an episode list and pushed the season picker out of reach entirely. 160dp is
 * 240dp tall, which leaves room for the actions and the start of the list beneath them.
 */
private val ARTWORK_WIDTH = 160.dp
private const val POSTER_ASPECT_RATIO = 2f / 3f

/** The line under the actions, at a height that does not ask whether anything is written on it. */
private val ACTION_LINE_HEIGHT = 20.dp
private val ACTION_LINE_TEXT = 18.sp

/** Three lines beside a 240dp cover, so the plot never pushes the actions off screen. */
private const val OVERVIEW_MAX_LINES = 3

/** A third of the search field's, which is the brightest thing this modifier is used at. */
private const val PRIMARY_GLOW = 0.34f

/**
 * The other ways the provider lists this title, as a row of chips.
 *
 * **The other half of the merge setting.** With merging on, the catalogue shows one row where a
 * panel sent four — the SD, HD, FHD and 4K copies of one film — and this is where the other three
 * went. Without it, merging would be a setting that loses a viewer their 4K copy.
 *
 * Absent when there is nothing to choose between, which is every title on a panel that lists each
 * one once, and every title at all while merging is off. A picker offering the thing already on
 * screen is the hollow-control shape this project deletes rather than draws.
 *
 * Chips rather than a menu, for the reason everything else on this screen is: a television has no
 * modals, and four labels on a row are three presses closer than four in a box.
 */
@Composable
fun TvVersionRow(versions: List<TitleVersion>, shownId: Long, onSelect: (Long) -> Unit) {
    if (versions.size < 2) return

    Column(modifier = Modifier.padding(top = 14.dp)) {
        Text(
            text = stringResource(R.string.tv_detail_versions),
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 13.sp,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(top = 6.dp)
                .horizontalScroll(rememberScrollState())
                // Its own group, so walking along it does not step out into the buttons above.
                .focusGroup(),
        ) {
            versions.forEach { version ->
                TvChip(
                    label = version.label,
                    isSelected = version.channel.id == shownId,
                    onClick = { onSelect(version.channel.id) },
                )
            }
        }
    }
}

/** Titles in the display face are pulled in a little, as the wordmark is, so they read as one line. */
private val TITLE_TRACKING = (-0.02).em
