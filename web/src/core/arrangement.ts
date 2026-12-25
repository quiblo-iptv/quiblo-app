/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Channel, Episode, Season } from './model'
import type { SeriesPreference } from './library'
import { inStableOrder } from './work'

/** Ported from `SeriesPreferenceRepository.kt`. */
export const BY_SEASON: SeriesPreference = { isMerged: false, isDescending: false }

/** The season that stands for all of them. The screen has the word for it. */
const MERGED_SEASON = 0

/** The seasons as the viewer wants them. Only episodes turn round: the seasons stay in the provider's order. */
export function arrangeSeasons(seasons: readonly Season[], preference: SeriesPreference): readonly Season[] {
  if (!seasons.length) return seasons
  const ordered = preference.isMerged
    ? [{ number: MERGED_SEASON, name: '', episodes: inOrder(seasons.flatMap((season) => season.episodes)) }]
    : seasons.map((season) => ({ ...season, episodes: inOrder(season.episodes) }))
  return preference.isDescending
    ? ordered.map((season) => ({ ...season, episodes: season.episodes.slice().reverse() }))
    : ordered
}

function inOrder(episodes: readonly Episode[]): Episode[] {
  return inStableOrder(episodes, (a, b) => a.season - b.season || a.number - b.number)
}

export function seriesPreferenceKey(channel: Channel): string {
  return `${channel.sourceId}/${channel.key}`
}
