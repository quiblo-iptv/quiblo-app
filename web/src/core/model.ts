/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * What the app knows about: the same nouns as `:core:model`, with the same meanings.
 *
 * Where a rule belongs to one of these in Kotlin it belongs to it here, and the Kotlin file is the one that
 * says why. Nothing in `src/core` may import from `src/ui` or touch the page (see `test/boundaries.test.ts`).
 */
export type MediaKind = 'LIVE' | 'VOD' | 'SERIES'
export type SourceKind = 'M3U' | 'XTREAM'
export type LiveFormat = 'AUTO' | 'HLS' | 'TS'

export interface Source {
  readonly id: number
  readonly name: string
  readonly kind: SourceKind
  readonly url: string
  readonly createdAt: number
  readonly lastRefreshedAt: number | null
  readonly liveFormat: LiveFormat
  /** What the provider says it will serve, lower case, or null when it did not say. */
  readonly allowedLiveFormats: readonly string[] | null
}

export interface Credentials {
  readonly username: string
  readonly password: string
}

/** One playable thing in a catalogue: a channel, a film or a series. Millis everywhere. */
export interface Channel {
  /** Good until the next refresh and no longer. What is remembered is remembered by [key]. */
  readonly id: number
  readonly sourceId: number
  /** `stableKey` in Kotlin. */
  readonly key: string
  readonly name: string
  readonly kind: MediaKind
  readonly streamUrl: string
  readonly tvgId: string | null
  readonly logoUrl: string | null
  /** The provider's own name for the category, which is what an edit to it is stored under. */
  readonly group: string
  readonly providerStreamId: string | null
  readonly addedAt: number | null
  /** Where it stands in the provider's list. */
  readonly order: number
  /** `titleIdentity()`: what two copies of one title have in common. */
  readonly searchTitle: string
  readonly identityYear: number | null
  readonly scriptMask: number
}

export const UNGROUPED = '__ungrouped__'

export interface Category {
  readonly kind: MediaKind
  readonly title: string
  readonly displayTitle: string
  readonly itemCount: number
  readonly isHidden: boolean
}

export interface Programme {
  readonly channelKey: string
  readonly title: string
  readonly description: string | null
  readonly start: number
  readonly end: number
}

export interface Episode {
  readonly id: string
  readonly title: string
  readonly season: number
  readonly number: number
  /** A locator, as a channel's is: [Library.playback] turns it into an address when it is played. */
  readonly streamUrl: string
  readonly imageUrl: string | null
  readonly durationSeconds: number | null
}

export interface Season {
  readonly number: number
  readonly name: string
  readonly episodes: readonly Episode[]
}

export interface SeriesDetails {
  readonly title: string
  readonly overview: string | null
  readonly coverUrl: string | null
  readonly releaseYear: number | null
  readonly seasons: readonly Season[]
}

export interface SubtitleFile {
  readonly url: string
  readonly label: string | null
  readonly language: string | null
}

export interface FilmDetails {
  readonly title: string
  readonly overview: string | null
  readonly coverUrl: string | null
  readonly releaseDate: string | null
  readonly genre: string | null
  readonly rating: string | null
  readonly cast: string | null
  readonly director: string | null
  readonly durationSeconds: number | null
  readonly subtitles: readonly SubtitleFile[]
}

/** What The Movie Database says about a title. */
export interface TitleMetadata {
  readonly overview: string | null
  readonly genres: readonly string[]
  readonly ageRating: string | null
  readonly rating: number | null
  readonly author: string | null
  readonly authorLabel: 'DIRECTOR' | 'CREATOR'
  readonly topCast: readonly string[]
  readonly posterUrl: string | null
  readonly backdropUrl: string | null
  readonly releaseYear: number | null
  readonly runtimeMinutes: number | null
  readonly originalLanguage: string | null
  readonly popularity: number | null
}

export interface Profile {
  readonly id: number
  readonly name: string
  readonly isGuest: boolean
  readonly avatar: string | null
}

export interface HistoryEntry {
  readonly key: string
  readonly sourceId: number
  readonly kind: MediaKind
  readonly title: string
  readonly artworkUrl: string | null
  readonly position: number
  readonly duration: number
  readonly watchedAt: number
  /** Set for an episode: the series it belongs to. */
  readonly seriesKey: string | null
  readonly season: number | null
  readonly episode: number | null
}

export type AppTab = 'LIVE' | 'MOVIES' | 'SERIES' | 'FAVOURITES'
export type AspectMode = 'FIT' | 'FILL' | 'ZOOM' | 'STRETCH'
export type BufferMode = 'LOW' | 'BALANCED' | 'HIGH'
export type Opinion = 'UP' | 'DOWN' | 'NONE'
export type WatchOrigin = 'SEARCH' | 'ROW' | 'FAVOURITE' | 'CONTINUE'
export type TitleScript = 'Latin' | 'Arabic' | 'Cyrillic' | 'Greek' | 'Hebrew' | 'Devanagari' | 'Han' | 'Kana' | 'Hangul' | 'Thai'

export interface SubtitleStyle {
  readonly textSize: 'SMALL' | 'MEDIUM' | 'LARGE' | 'EXTRA_LARGE'
  readonly textColor: 'WHITE' | 'YELLOW' | 'BLACK' | 'TRANSPARENT'
  readonly background: 'WHITE' | 'YELLOW' | 'BLACK' | 'TRANSPARENT'
  readonly backgroundOpacity: 'NONE' | 'LIGHT' | 'MEDIUM' | 'SOLID'
}

/** Everything a profile chooses (`FREEZE.md` Amendment 12). `checkUpdates` alone belongs to the app. */
export interface Settings {
  readonly seekSeconds: 5 | 10 | 15 | 30
  readonly bufferMode: BufferMode
  readonly maxBitrate: number | null
  /** Zero is off. */
  readonly autoNextSeconds: 0 | 3 | 5 | 10 | 15
  readonly subtitleStyle: SubtitleStyle
  readonly hiddenTabs: readonly AppTab[]
  readonly hiddenScripts: readonly TitleScript[]
  readonly showLiveInSearch: boolean
  readonly mergeDuplicateTitles: boolean
  readonly mergeCategories: boolean
  readonly ambientPlayer: boolean
  readonly checkUpdates: boolean
}

export type FeedRowId = 'POPULAR_MOVIES' | 'POPULAR_SERIES' | 'YOU_MAY_LIKE'

export interface FeedEntry {
  readonly position: number
  /** Null for a popular title this provider does not carry: it keeps its place and says so. */
  readonly channel: Channel | null
  readonly title: string
  readonly posterUrl: string | null
  readonly kind: MediaKind
  readonly rank: number | null
  readonly becauseOf: string | null
}

export interface TitleVersion {
  readonly channel: Channel
  readonly label: string
}
