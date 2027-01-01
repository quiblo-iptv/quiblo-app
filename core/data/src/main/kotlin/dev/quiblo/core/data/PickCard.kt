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

package dev.quiblo.core.data

import dev.quiblo.core.model.Channel

/** What a deck is drawn from (`FEAT-055`). */
sealed interface PickFrom {
    /** What this viewer may like, what people are watching, and now and then neither. */
    data object Quiblo : PickFrom

    /** The whole of a kind, in no order at all. */
    data object Anything : PickFrom

    /** One category, by the provider's own name for it. */
    data class OneCategory(val title: String) : PickFrom
}

/** Why a card is on the table. Always something the app can stand behind, since it is said out loud. */
sealed interface PickReason {
    /** Like something this viewer watched, by the name the suggestions row gives it. */
    data class BecauseOf(val title: String) : PickReason

    /** On the list of what people are watching. */
    data object PopularNow : PickReason

    /** Put among the suggestions on purpose, because it is not one. */
    data object SomethingDifferent : PickReason

    /** Drawn blind. */
    data object AtRandom : PickReason

    /** Out of a category that was chosen. The provider's own name for it, as [PickFrom.OneCategory] has it. */
    data class FromCategory(val title: String) : PickReason
}

data class PickCard(val channel: Channel, val reason: PickReason) {
    val key: TitleKey get() = titleKeyOf(channel.kind, channel.name)
}

/**
 * One swipe.
 *
 * "Not now" and nothing stronger. It says something about tonight, and a deck that taught the suggestions row
 * from it would hide a film for good because somebody was in the mood for another.
 */
data class PickAnswer(val card: PickCard, val isWanted: Boolean, val atEpochMillis: Long)
