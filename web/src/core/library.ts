/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { KnownPhone, Platform, Request, Response } from '../platform/platform'
import type {
  AppTab, Category, Channel, Credentials, Episode, FeedEntry, FeedRowId, FilmDetails, HistoryEntry, LiveFormat,
  MediaKind, Opinion, Profile, Programme, Season, SeriesDetails, Settings, Source, SubtitleFile, TitleMetadata,
  TitleVersion, WatchOrigin,
} from './model'
import type { WatchedMark } from './profileData'

/**
 * Everything the screens ask for, in one place: what `:core:data` is to the Android apps.
 *
 * Two kinds of question. What is already in memory is answered at once, by a plain function, and asked again
 * after [Library.on] says its topic changed. What has to be fetched is a promise. Nothing here throws at a
 * screen: a failure is a value, as it is in Kotlin.
 */
export interface Library {
  /** Reads what is stored. Nothing below may be asked before this has resolved. */
  open(): Promise<void>
  /** Calls [listener] after anything about [topics] changed. Returns the way to stop. */
  on(topics: readonly Topic[], listener: () => void): () => void

  readonly profiles: Profiles
  readonly sources: Sources
  readonly settings: SettingsStore
  readonly catalogue: Catalogue
  readonly guide: Guide
  readonly history: History
  readonly seen: SeenTitles
  readonly titles: Titles
  readonly picks: Picks
  readonly playback: Playback
}

export type Topic =
  | 'profiles' | 'sources' | 'settings' | 'catalogue' | 'categories' | 'favourites' | 'guide' | 'history'
  | 'titles' | 'feeds' | 'watched' | 'picks'

export interface Profiles {
  all(): readonly Profile[]
  /** Null until somebody has said who is watching. */
  active(): Profile | null
  select(id: number): Promise<void>
  signOut(): Promise<void>
  /** Null when the name is empty or taken. */
  add(name: string, avatar: string | null): Promise<Profile | null>
  rename(id: number, name: string): Promise<boolean>
  setAvatar(id: number, avatar: string | null): Promise<void>
  /** Forgets everything of theirs with them. */
  remove(id: number): Promise<void>
  startGuest(name: string): Promise<Profile>
}

export type SourceError =
  | 'unreachable' | 'timeout' | 'refused' | 'not-a-playlist' | 'empty' | 'bad-address' | 'cut-off' | 'unknown'

export type RefreshOutcome =
  | { readonly ok: true; readonly sourceId: number; readonly count: number; readonly skipped: number }
  | { readonly ok: false; readonly error: SourceError }

export interface NewSource {
  /** Blank is allowed: a name is then made from the address. */
  readonly name: string
  readonly url: string
  /** Both blank for a playlist. */
  readonly username: string
  readonly password: string
}

export interface Sources {
  all(): readonly Source[]
  /** The one the app shows, which is the first. */
  active(): Source | null
  /** Null when the form is not complete and nothing was tried. */
  add(form: NewSource): Promise<RefreshOutcome> | null
  /** An empty password keeps the stored one. Refused changes leave the source as it was. */
  edit(id: number, form: NewSource, liveFormat: LiveFormat): Promise<RefreshOutcome> | null
  refresh(id: number): Promise<RefreshOutcome>
  /** Refreshes whatever is older than it should be, quietly. For the launch and for coming back. */
  refreshStale(): Promise<void>
  remove(id: number): Promise<void>
  /** For the edit form, which never shows the password. */
  username(id: number): Promise<string>
}

export interface SettingsStore {
  current(): Settings
  set<K extends keyof Settings>(key: K, value: Settings[K]): Promise<void>
  setTabHidden(tab: AppTab, hidden: boolean): Promise<void>
}

export interface CategoryRow {
  readonly category: Category
  readonly items: readonly Channel[]
}

export interface SearchOptions {
  readonly genre: string | null
  readonly year: number | null
  /** Shelves the viewer has hidden, too. */
  readonly includeHidden: boolean
}

export interface SearchResults {
  readonly live: readonly Channel[]
  readonly films: readonly Channel[]
  readonly series: readonly Channel[]
}

export interface Catalogue {
  isEmpty(kind: MediaKind): boolean
  /** Shown categories in the viewer's order, or every one of them for the screen that edits them. */
  categories(kind: MediaKind, includeHidden?: boolean): readonly Category[]
  /** One category's items, or all when null: duplicates merged and hidden scripts out, as set. */
  browse(kind: MediaKind, category: string | null): readonly Channel[]
  /** Every shown category with its first [perRow] items. */
  rows(kind: MediaKind, perRow: number): readonly CategoryRow[]
  search(term: string, options: SearchOptions): SearchResults
  /** What the search can be narrowed to: genres and years The Movie Database has answered for. */
  filters(): { readonly genres: readonly string[]; readonly years: readonly number[] }
  recentlyAdded(limit: number): { readonly items: readonly Channel[]; readonly orderedByDate: boolean }
  favourites(): readonly Channel[]
  isFavourite(channel: Channel): boolean
  toggleFavourite(channel: Channel): Promise<void>
  /** The other copies of a title: another quality, another language. */
  versions(channel: Channel): readonly TitleVersion[]
  find(sourceId: number, key: string): Channel | null

  hideCategory(kind: MediaKind, title: string, hidden: boolean): Promise<void>
  renameCategory(kind: MediaKind, title: string, name: string | null): Promise<void>
  moveCategory(kind: MediaKind, title: string, by: -1 | 1): Promise<void>
}

export interface Guide {
  /** What is on a channel now and next, from what is held. */
  nowNext(channel: Channel): readonly Programme[]
  schedule(channel: Channel, from: number, to: number): readonly Programme[]
  /** Asks the provider for a channel's guide unless what is held is fresh. Resolves whether there is any. */
  refresh(channel: Channel, full?: boolean): Promise<boolean>
}

export interface History {
  /** Films and series someone can go on with, newest first: one entry for a series. */
  continueWatching(kinds: readonly MediaKind[]): readonly HistoryEntry[]
  /** Zero when never started, or finished. */
  resumePosition(sourceId: number, key: string): number
  entry(sourceId: number, key: string): HistoryEntry | null
  /** The episode to offer: which one was watched last. */
  lastEpisode(sourceId: number, seriesKey: string): HistoryEntry | null
  /**
   * Keeps somebody's place. A film that is at its credits has been seen, and so has a series at those of its last
   * episode: [episodes] are all it has, and without them nothing is known about that.
   */
  save(entry: HistoryEntry, episodes?: readonly Episode[]): Promise<void>
  remove(entry: HistoryEntry): Promise<void>
  /** Tells the suggestions what was watched, how much of it and from where it was opened. */
  watched(channel: Channel, fraction: number, startedAt: number, origin: WatchOrigin, episode?: Episode): Promise<void>
}

export interface SeenChannel {
  readonly channel: Channel
  readonly at: number
}

/** What the last press of the eye did, for a page to say so and to offer to take it back. */
export interface SeenChange {
  readonly channel: Channel
  /** What was taken off the list, or nothing when the title was put on it. */
  readonly removed: readonly WatchedMark[]
}

/** What this viewer has seen: watched to the end here, or marked as seen (FEAT-054). */
export interface SeenTitles {
  /** What the playlist on screen has of it, last seen first and one tile a title. */
  list(): readonly SeenChannel[]
  /** When, or null. Asked of a title and not of a listing: its other copies have been seen with it. */
  at(channel: Channel): number | null
  /** Marks it, or takes the mark back. */
  toggle(channel: Channel): Promise<SeenChange>
  /** Puts back what [toggle] changed, with the day it had. */
  undo(change: SeenChange): Promise<void>
}

export interface Titles {
  readonly hasKey: boolean
  /** Whether The Movie Database accepts it; stored only then. */
  saveKey(key: string): Promise<'accepted' | 'rejected' | 'unreachable'>
  clearKey(): Promise<void>
  /** What is held about a title, at once. */
  cached(title: string, kind: MediaKind): TitleMetadata | null
  /** The same, asked for when it is not held. Null when there is no key, no answer or no such title. */
  metadata(title: string, kind: MediaKind): Promise<TitleMetadata | null>
  /** Asks again about one title, whatever is held, and says how it went: the *Refresh information* button. */
  refreshMetadata(title: string, kind: MediaKind): Promise<MetadataRefresh>
  /** One of Home's rows as last worked out, at once. */
  feed(row: FeedRowId): readonly FeedEntry[]
  /** Works the rows out again when they are old, or always when [force]. */
  refreshFeeds(force?: boolean): Promise<void>
  /** The titles for Home's slider: five that have a picture. [shuffle] gives five others. */
  featured(shuffle: number): Promise<readonly FeaturedTitle[]>
  opinion(title: string): Opinion
  setOpinion(title: string, kind: MediaKind, opinion: Opinion): Promise<void>
}

/** What a deck is drawn from (FEAT-055). Genres are movie/series genres (e.g. Horror, Action, Comedy). */
export type PickFrom =
  | { readonly deck: 'QUIBLO' } | { readonly deck: 'ANYTHING' } | { readonly deck: 'GENRE'; readonly genre: string }

/** Why a card is on the table. Always something the app can stand behind, since it is said out loud. */
export type PickReason =
  | { readonly why: 'BECAUSE_OF'; readonly title: string }
  | { readonly why: 'POPULAR' }
  /** Put among the suggestions on purpose, because it is not one. */
  | { readonly why: 'DIFFERENT' }
  | { readonly why: 'AT_RANDOM' }
  | { readonly why: 'FROM_GENRE'; readonly genre: string }

export interface PickCard {
  readonly channel: Channel
  readonly reason: PickReason
}

/** "Not now" and nothing stronger: it says something about tonight, and the suggestions learn nothing from it. */
export interface PickAnswer {
  readonly card: PickCard
  readonly isWanted: boolean
  readonly at: number
}

export interface CachedPickDeck {
  readonly cards: readonly PickCard[]
  readonly isOver: boolean
}

/** Something to watch, one title at a time (FEAT-055). Everything here is about the active source and this evening. */
export interface Picks {
  /** Available movie or series genres for [kind], ordered by frequency. */
  genres(kind: MediaKind): readonly string[]
  /** Cached evening deck for [kind] and [from], or null when not yet dealt. */
  cachedDeck(kind: MediaKind, from: PickFrom): CachedPickDeck | null
  /** Remembers the current deck in memory so returning to Pick for me skips re-dealing. */
  rememberDeck(kind: MediaKind, from: PickFrom, cards: readonly PickCard[], isOver: boolean): void
  /** The next cards, or none when there are no more. [except] is what was dealt already. */
  deal(kind: MediaKind, from: PickFrom, except: readonly PickCard[]): Promise<readonly PickCard[]>
  /** What has been said tonight, in the order it was said. */
  answers(kind: MediaKind): readonly PickAnswer[]
  /** What was said yes to, less what has been marked as seen or turned down for good since. */
  wanted(kind: MediaKind): readonly PickCard[]
  answer(card: PickCard, isWanted: boolean): void
  /** Takes back the last thing that was said, and gives the card back with it. */
  takeBack(kind: MediaKind): PickCard | null
  /** Lets everything turned down tonight back into the deck. What was wanted still is. */
  forgetRefusals(kind: MediaKind): void
  startOver(kind: MediaKind): void
  /** Those of [cards] that nobody has answered for since they were dealt, here or on a title's own page. */
  open(cards: readonly PickCard[]): readonly PickCard[]
}

export type MetadataRefresh = 'updated' | 'no-match' | 'rate-limited' | 'key-rejected' | 'unavailable'

export interface FeaturedTitle {
  readonly channel: Channel
  readonly metadata: TitleMetadata
}

/** How the seasons of one series are shown. */
export interface SeriesPreference {
  readonly isMerged: boolean
  readonly isDescending: boolean
}

/** Whose fault it is that nothing plays (`core/diagnostics`). The words are keys of `ui/strings.ts`. */
export interface Verdict {
  readonly side: 'connection' | 'subscription' | 'provider' | 'quiblo' | 'unknown'
  readonly message: string
  /** What fills [message] in. */
  readonly values: readonly (string | number)[]
  /** What can be done about it. */
  readonly advice: string
  /** For a report, and in nobody's language. */
  readonly details: string
}

export interface Playback {
  /** The addresses to try for a channel or an episode, with the account filled in. */
  addresses(channel: Channel, episode?: Episode): Promise<readonly string[]>
  series(channel: Channel): Promise<SeriesDetails | null>
  film(channel: Channel): Promise<FilmDetails | null>
  subtitles(channel: Channel): Promise<readonly SubtitleFile[]>
  seriesPreference(channel: Channel): SeriesPreference
  setSeriesPreference(channel: Channel, preference: SeriesPreference): Promise<void>
  /** The seasons as [seriesPreference] wants them. */
  arrange(seasons: readonly Season[], preference: SeriesPreference): readonly Season[]
  /** Whose fault it is that nothing plays. */
  diagnose(fault: import('../platform/platform').EngineFault, url: string, hadPlayed: boolean): Promise<Verdict>
}

/** Where things are kept between launches. Values are anything structured clone takes. */
export interface Storage {
  get<T>(key: string): Promise<T | undefined>
  set(key: string, value: unknown): Promise<void>
  remove(key: string): Promise<void>
  keys(prefix: string): Promise<readonly string[]>
}

/** Encrypts what must not lie about in the clear. See `core/secrets.ts`. */
export interface Secrets {
  credentials(sourceId: number): Promise<Credentials | null>
  setCredentials(sourceId: number, credentials: Credentials | null): Promise<void>
  tmdbKey(): Promise<string | null>
  setTmdbKey(key: string | null): Promise<void>
}

/** The same, for `ui/receiver.ts`. The library has no use for it. */
export interface RemoteSecrets {
  remote(): Promise<RemoteMemory | null>
  setRemote(memory: RemoteMemory): Promise<void>
}

/** What Quiblo Remote knows this Quiblo by, and the phones that may be its remote. */
export interface RemoteMemory {
  readonly id: readonly number[]
  readonly phones: readonly KnownPhone[]
}

export interface LibraryDependencies {
  readonly request: (request: Request) => Promise<Response>
  readonly storage: Storage
  readonly secrets: Secrets
  readonly now?: () => number
  readonly version: Platform['version']
}
