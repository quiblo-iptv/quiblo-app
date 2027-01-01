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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.res.stringResource
import dev.quiblo.core.common.releaseYear
import dev.quiblo.core.data.PickCard
import dev.quiblo.core.data.PickFrom
import dev.quiblo.core.data.PickReason
import dev.quiblo.core.model.Category
import dev.quiblo.core.model.TitleMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** What a deck is called on the chip that draws it. */
@Composable
fun PickFrom.label(categories: List<Category>): String = when (this) {
    PickFrom.Quiblo -> stringResource(R.string.pick_from_quiblo)
    PickFrom.Anything -> stringResource(R.string.pick_from_anything)
    is PickFrom.OneCategory -> categoryLabel(title, categories)
}

/** Why this card, in the words of whoever put it there. */
@Composable
fun PickReason.label(categories: List<Category>): String = when (this) {
    is PickReason.BecauseOf -> stringResource(R.string.home_because_you_watched, title)
    PickReason.PopularNow -> stringResource(R.string.pick_reason_popular)
    PickReason.SomethingDifferent -> stringResource(R.string.pick_reason_different)
    PickReason.AtRandom -> stringResource(R.string.pick_reason_random)
    is PickReason.FromCategory -> stringResource(R.string.pick_reason_category, categoryLabel(title, categories))
}

/** A category by what this viewer calls it, which is not what the deck is keyed by. */
@Composable
private fun categoryLabel(title: String, categories: List<Category>): String =
    if (title == Category.UNGROUPED_TITLE) {
        stringResource(R.string.browse_category_ungrouped)
    } else {
        categories.firstOrNull { it.title == title }?.displayTitle ?: title
    }

/** The year, what sort of thing it is, and how long: whatever of it is known, on one line. */
@Composable
fun pickFacts(card: PickCard, metadata: TitleMetadata?): String = listOfNotNull(
    // The provider's own year first, as on the title's page.
    (card.channel.name.releaseYear() ?: metadata?.releaseYear)?.toString(),
    metadata?.genres?.take(GENRES_SHOWN)?.takeIf { it.isNotEmpty() }?.joinToString(", "),
    runtimeLabelFromMinutes(metadata?.runtimeMinutes),
).joinToString(FACTS_SEPARATOR)

/**
 * Quiblo choosing one of three: a light that goes round them and stops (`FEAT-055`).
 *
 * The answer is drawn before the light moves. What it does is say that somebody chose, which a page opening by
 * itself does not.
 */
@Stable
class LastWord internal constructor(private val scope: CoroutineScope, private val random: Random) {

    /** Which of the three is lit, or none. */
    var lit: Int by mutableIntStateOf(NOTHING)
        private set

    val isChoosing: Boolean get() = lit != NOTHING

    fun choose(among: List<PickCard>, onChosen: (PickCard) -> Unit) {
        if (isChoosing || among.isEmpty()) return
        val winner = random.nextInt(among.size)
        scope.launch {
            // Somebody who has turned animations off gets the answer and not the wait for it.
            if (coroutineContext[MotionDurationScale]?.scaleFactor != 0f) {
                repeat(TURNS * among.size + winner + 1) { step ->
                    lit = step % among.size
                    delay(STEP_MILLIS)
                }
                delay(REST_MILLIS)
            }
            lit = NOTHING
            onChosen(among[winner])
        }
    }

    private companion object {
        const val NOTHING = -1
        const val TURNS = 2
        const val STEP_MILLIS = 130L

        /** How long the light stays where it stopped. */
        const val REST_MILLIS = 420L
    }
}

@Composable
fun rememberLastWord(): LastWord {
    val scope = rememberCoroutineScope()
    return remember(scope) { LastWord(scope, Random.Default) }
}

private const val GENRES_SHOWN = 2

// Not display text: a separator between two facts that are.
private const val FACTS_SEPARATOR = " • "
