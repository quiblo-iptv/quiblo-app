/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { CatalogueStore } from './catalogue'
import type { FeaturedTitle, SettingsStore, Titles } from './library'
import type { MetadataStore } from './metadata'
import type { Channel, FeedEntry, FeedRowId, MediaKind } from './model'
import { type Context, feedKey, type HeldFeedEntry, type ProfileStore } from './profileData'
import type { Suggestions } from './suggestions'
import { cleanedForSearch, suggestionKey, titleIdentity } from './titles/identity'
import { keyOf, type TitleKey } from './titles/key'
import type { PopularTitle, Tmdb, TmdbKind } from './tmdb'
import { breathe, inStableOrder, remembered } from './work'

/**
 * Home's rows and its slider. Ported from `PopularTitlesRepository.kt`, `FeedRowCacheRepository.kt`, `CatalogueIndex.kt`
 * and the part of `BrowseViewModel.kt` that joins them.
 *
 * The rows are kept as they were last worked out, so that Home has them at once and they do not change under a hand
 * that is reaching for one.
 */
const RANKED: readonly (readonly [FeedRowId, TmdbKind])[] = [['POPULAR_MOVIES', 'VOD'], ['POPULAR_SERIES', 'SERIES']]
const POPULAR = 'popular'
const POPULAR_LIFETIME = 40 * 60 * 60_000
const PER_KIND = 10
const SUGGESTIONS = 20
/** A fortnight: long enough to get round to something, and short of it being furniture. */
const STALE_AFTER = 14 * 24 * 60 * 60_000
const ROWS_LIFETIME = 30 * 60_000
const FEATURED = 5
const FEATURED_FROM = 15

type Popular = Readonly<Partial<Record<TmdbKind, { readonly at: number; readonly titles: readonly PopularTitle[] }>>>

interface Parts {
  readonly profile: ProfileStore
  readonly settings: SettingsStore
  readonly catalogue: CatalogueStore
  readonly suggestions: Suggestions
  readonly metadata: MetadataStore
  readonly tmdb: Tmdb
  readonly activeSource: () => number | null
}

export interface FeedStore extends Pick<Titles, 'feed' | 'refreshFeeds' | 'featured'> {
  /** What people are watching, as far as the active source has it, the most popular first. */
  popular(kind: TmdbKind): Promise<readonly Channel[]>
}

export function createFeeds(
  { storage, events, now }: Context, { profile, settings, catalogue, suggestions, metadata, tmdb, activeSource }: Parts,
): FeedStore {
  // --- As last worked out --------------------------------------------------------------------------------------

  const nothing: readonly HeldFeedEntry[] = []
  const heldRow = (row: FeedRowId, source: number | null) =>
    (source === null ? nothing : profile.get('feeds').get(feedKey(source, row)) ?? nothing)

  const resolved = {
    POPULAR_MOVIES: remembered(resolve), POPULAR_SERIES: remembered(resolve), YOU_MAY_LIKE: remembered(resolve),
  }
  function resolve(
    row: FeedRowId, held: readonly HeldFeedEntry[], source: number | null, isDismissed: (title: TitleKey) => boolean,
    ..._madeFrom: unknown[]
  ): readonly FeedEntry[] {
    return held.flatMap((entry) => {
      const found = source !== null && entry.key !== null ? catalogue.catalogue.find(source, entry.key) : null
      const channel = found && catalogue.isReadable(found) ? found : null
      // A ranking with a hole in it says so. A suggestion that cannot be played is not one.
      if (row === 'YOU_MAY_LIKE' && (!channel || isDismissed(keyOf(channel)))) return []
      const { title, posterUrl, kind, rank, becauseOf } = entry
      return [{ channel, title, posterUrl, kind, rank, becauseOf }]
    }).map((entry, position) => ({ ...entry, position }))
  }
  const feed = (row: FeedRowId) => {
    const source = activeSource()
    return resolved[row](
      row, heldRow(row, source), source, suggestions.dismissed(), catalogue.shelves(), settings.current().hiddenScripts,
    )
  }

  // --- Popular -------------------------------------------------------------------------------------------------

  let popular: Popular | null = null

  /** Each kind by itself: one that is refused must not keep the other from being asked for (BUG-114). */
  async function popularTitles(): Promise<Popular> {
    let held = popular ?? await storage.get<Popular>(POPULAR) ?? {}
    const key = metadata.key()
    for (const [, kind] of key ? RANKED : []) {
      const age = now() - (held[kind]?.at ?? -Infinity)
      if (age >= 0 && age < POPULAR_LIFETIME) continue
      const titles = await tmdb.popular(key ?? '', kind)
      if (typeof titles === 'string' || !titles.length) continue
      held = { ...held, [kind]: { at: now(), titles } }
      await storage.set(POPULAR, held)
    }
    popular = held
    return held
  }

  /** Every title the provider has under one of [titles]' names, and of two the one from the same year. */
  async function carried(kind: MediaKind, titles: readonly PopularTitle[]): Promise<(Channel | null)[]> {
    const names = titles.map((it) => cleanedForSearch(it.title).toLowerCase())
    // `Wonder Woman 1984`, in a catalogue that does not say when it was made, has had its name read as a date (BUG-135).
    const dated = titles.map((it) => titleIdentity(it.title))
    const found = new Map<string, Channel[]>([...names, ...dated.map((it) => it.searchTitle)].filter(Boolean).map((name) => [name, []]))
    for (const channel of catalogue.shelves()[kind].channels) {
      if (channel.searchTitle && catalogue.isReadable(channel)) found.get(channel.searchTitle)?.push(channel)
    }
    return titles.map(({ year }, index) => {
      const copies = found.get(names[index] ?? '') ?? []
      const named = dated[index]
      const namesakes = named?.year ? found.get(named.searchTitle) ?? [] : []
      return copies.find((channel) => channel.identityYear === year) ?? copies[0] ??
        namesakes.find((channel) => channel.identityYear === named?.year) ?? null
    })
  }

  async function rank(kind: TmdbKind, titles: readonly PopularTitle[]): Promise<HeldFeedEntry[]> {
    const best = bestOf(titles)
    const channels = await carried(kind, best)
    return best.map((it, index) => ({
      key: channels[index]?.key ?? null, title: it.title, posterUrl: it.posterUrl, kind, rank: it.rank,
      becauseOf: null, builtAt: now(),
    }))
  }

  // --- Suggestions ---------------------------------------------------------------------------------------------

  const suggested = (): HeldFeedEntry[] => suggestions.suggest({ limit: SUGGESTIONS }).map(({ channel, becauseOf }) => ({
    key: channel.key, title: channel.name, posterUrl: null, kind: channel.kind, rank: null, becauseOf, builtAt: now(),
  }))

  /**
   * New ones go to the end, so that the row does not move. One leaves when the provider drops it, when the viewer has
   * answered for it, or when what it was suggested for has been watched again: it has had its chance.
   *
   * And a full row makes room (BUG-145). Twenty good suggestions were the same twenty for as long as nobody watched
   * one, so what has stood for a fortnight gives its place to something new, when there is something new.
   */
  function appended(held: readonly HeldFeedEntry[], fresh: readonly HeldFeedEntry[], source: number): HeldFeedEntry[] {
    const lastPlayed = suggestions.lastPlayed()
    const isSettled = suggestions.settled()
    const standing = held.filter((it) => {
      const channel = it.key === null ? null : catalogue.catalogue.find(source, it.key)
      return channel !== null && !isSettled(keyOf(channel)) && (lastPlayed.get(it.becauseOf ?? '') ?? 0) <= it.builtAt
    })
    const keys = new Set(standing.map((it) => it.key))
    const added = fresh.filter((it) => !keys.has(it.key))
    const tooMany = Math.max(0, standing.length + added.length - SUGGESTIONS)
    const old = inStableOrder(standing.filter((it) => now() - it.builtAt >= STALE_AFTER), (a, b) => a.builtAt - b.builtAt)
    const giveWay = new Set(old.slice(0, tooMany))
    return [...standing.filter((it) => !giveWay.has(it)), ...added].slice(0, SUGGESTIONS)
  }

  // --- When ----------------------------------------------------------------------------------------------------

  let built: { readonly from: readonly unknown[]; readonly at: number } | null = null
  let building: { readonly from: readonly unknown[]; readonly done: Promise<void> } | null = null

  async function build(source: number, from: readonly unknown[]) {
    const watcher = profile.id
    const isStill = () => profile.id === watcher && activeSource() === source
    const rows = new Map<FeedRowId, readonly HeldFeedEntry[]>()
    const titles = await popularTitles()
    for (const [row, kind] of RANKED) {
      await breathe()
      const entries = await rank(kind, titles[kind]?.titles ?? [])
      if (entries.length) rows.set(row, entries)
    }
    await breathe()
    // Somebody else is watching by now, and these are not theirs.
    if (!isStill()) return
    const fresh = suggested()
    if (fresh.length) rows.set('YOU_MAY_LIKE', appended(heldRow('YOU_MAY_LIKE', source), fresh, source))
    built = { from, at: now() }
    if (!rows.size) return
    const feeds = new Map(profile.get('feeds'))
    rows.forEach((entries, row) => feeds.set(feedKey(source, row), entries))
    events.emit('feeds')
    await profile.put('feeds', feeds)
  }

  /** Rows worked out from other things than these are somebody else's, or out of date. */
  const madeFrom = () => [profile.id, activeSource(), catalogue.shelves(), metadata.key(), settings.current().hiddenScripts]

  // --- The slider ----------------------------------------------------------------------------------------------

  /** Another order for each launch, and the same one for as long as it lasts: *shuffle* then never shows one twice. */
  const salt = Math.floor(Math.random() * 0x7fffffff)
  const lot = (channel: Channel) => {
    let hash = salt
    for (let i = 0; i < channel.key.length; i++) hash = Math.imul(hash ^ channel.key.charCodeAt(i), 0x01000193)
    return hash >>> 0
  }

  async function featured(shuffle: number): Promise<readonly FeaturedTitle[]> {
    const rows: readonly FeedRowId[] = ['POPULAR_MOVIES', 'POPULAR_SERIES', 'YOU_MAY_LIKE']
    const candidates = new Map<string, Channel>()
    for (const channel of [
      ...catalogue.catalogue.recentlyAdded(FEATURED_FROM).items,
      ...rows.flatMap((row) => feed(row).flatMap((entry) => entry.channel ?? [])),
    ]) candidates.set(suggestionKey(channel.name), channel)
    const pool = [...candidates.values()].map((channel) => ({ channel, lot: lot(channel) }))
      .sort((a, b) => a.lot - b.lot || a.channel.id - b.channel.id).map((it) => it.channel)
    const start = pool.length ? (shuffle * FEATURED) % pool.length : 0
    const turned = [...pool.slice(start), ...pool.slice(0, start)]
    const chosen: FeaturedTitle[] = []
    while (turned.length && chosen.length < FEATURED) {
      const asked = turned.splice(0, FEATURED)
      const answers = await Promise.all(asked.map((channel) => metadata.preview(channel.name, channel.kind)))
      asked.forEach((channel, index) => {
        const about = answers[index]
        if (about && (about.backdropUrl || about.posterUrl)) chosen.push({ channel, metadata: about })
      })
    }
    return chosen.slice(0, FEATURED)
  }

  async function refreshFeeds(force = false): Promise<void> {
    const source = activeSource()
    if (source === null) return
    const from = madeFrom()
    const isSame = (other: readonly unknown[]) => from.every((it, index) => it === other[index])
    if (building) {
      const isMine = isSame(building.from)
      await building.done
      return isMine ? undefined : refreshFeeds(force)
    }
    const age = built && isSame(built.from) ? now() - built.at : Infinity
    if (!force && age >= 0 && age < ROWS_LIFETIME) return
    const done = build(source, from).catch(() => undefined).then(() => { building = null })
    building = { from, done }
    await done
  }

  return {
    feed,
    featured,
    refreshFeeds,
    async popular(kind) {
      const titles = (await popularTitles())[kind]?.titles ?? []
      return (await carried(kind, bestOf(titles))).flatMap((channel) => channel ?? [])
    },
  }
}

function bestOf(titles: readonly PopularTitle[]): readonly PopularTitle[] {
  return titles.slice().sort((a, b) => a.rank - b.rank).slice(0, PER_KIND)
}
