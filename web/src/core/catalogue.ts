/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Catalogue, CategoryRow, SearchOptions, SearchResults, SettingsStore } from './library'
import type { Listing } from './listing'
import type { Category, Channel, MediaKind } from './model'
import type { CategoryOverride, Context, Favourite, ProfileStore } from './profileData'
import { emptyShelf, listingsOf, openShelf, type PackedShelf, repackShelf, SEPARATOR, type Shelf } from './shelf'
import type { TitleIdentity } from './titles/identity'
import type { TitleKey } from './titles/key'
import { scriptsMask } from './titles/scripts'
import { labelVersions } from './titles/versions'
import { remembered } from './work'

/**
 * What the active source has, as this profile wants to see it.
 *
 * Ported from `ChannelRepository.kt`, `CategoryRepository.kt`, `SearchRepository.kt`, `TitleVersionsRepository.kt`
 * and the queries in `Daos.kt`. Those are a database's; here everything is in memory, and what a screen asks for is
 * worked out once and kept until something it is made from is replaced.
 *
 * Only the active source is in memory. It is the only one any screen shows.
 */
export const KINDS: readonly MediaKind[] = ['LIVE', 'VOD', 'SERIES']

export type Shelves = Readonly<Record<MediaKind, Shelf>>

/** What The Movie Database has said so far, as far as the search is concerned. */
export interface DescribedTitles {
  filters(): ReturnType<Catalogue['filters']>
  /** The titles held under [genre] and [year], each when it is not null. */
  matching(kind: MediaKind, genre: string | null, year: number | null): readonly TitleIdentity[]
}

export interface CatalogueStore {
  readonly catalogue: Catalogue
  /** Changes when the catalogue does, and says nothing else. */
  shelves(): Shelves
  /** One kind as [Catalogue.browse] shows all of it. */
  shown(kind: MediaKind): readonly Channel[]
  isReadable(channel: Channel): boolean
  /** The first listing of a title, for one that is known from another account. */
  titled(title: TitleKey): Channel | null
  open(sourceId: number | null): Promise<void>
  /** Puts what a provider sent in the place of what is held. Resolves whether anything is different. */
  store(sourceId: number, listings: readonly Listing[], unread: readonly MediaKind[], isMerge: boolean): Promise<boolean>
  forget(sourceId: number): Promise<void>
}

const EMPTY: Shelves = { LIVE: emptyShelf('LIVE'), VOD: emptyShelf('VOD'), SERIES: emptyShelf('SERIES') }
const PER_KIND = 40
/** Live channels have no genre, only a name. With a term as well, this many times the cap is looked through. */
const LIVE_OVERSCAN = 5
const DAY = 24 * 60 * 60_000
const HOUR = 60 * 60_000
const RECENT = 30 * DAY

export function createCatalogue(
  { storage, events, now }: Context, profile: ProfileStore, settings: SettingsStore, described: DescribedTitles,
): CatalogueStore {
  let sourceId: number | null = null
  let shelves = EMPTY
  const record = (source: number, kind: MediaKind) => `catalogue/${source}/${kind}`

  const read = async (source: number): Promise<Shelves> => {
    const packed = await Promise.all(KINDS.map((kind) => storage.get<PackedShelf>(record(source, kind))))
    return byKind((kind) => openShelf(source, kind, packed[KINDS.indexOf(kind)]))
  }

  const show = (next: Shelves) => {
    shelves = next
    events.emit('catalogue', 'categories', 'favourites')
  }

  /** Reads the titles again when the rules for them have changed, after the first screen is up. */
  async function settle(opened: Shelves) {
    for (const kind of KINDS) {
      const shelf = opened[kind]
      await shelf.warm()
      if (shelf.isCurrent || shelves !== opened) continue
      const listings = listingsOf(shelf)
      const source = shelf.channels[0]?.sourceId
      if (source === undefined) continue
      const { packed } = await repackShelf(shelf, listings, true, nextIdOf(opened), now())
      if (shelves[kind] !== shelf) continue
      await storage.set(record(source, kind), packed)
      show({ ...shelves, [kind]: openShelf(source, kind, packed) })
    }
  }

  // --- What is shown --------------------------------------------------------------------------------------------

  const views = byKind(() => remembered(viewOf))
  const overrides = byKind((kind) => remembered(
    (all: readonly CategoryOverride[]) => new Map(all.filter((it) => it.kind === kind).map((it) => [it.title, it])),
  ))
  const maskOf = remembered(scriptsMask)

  const overridesOf = (kind: MediaKind) => overrides[kind](profile.get('categories'))
  const hiddenMask = () => maskOf(settings.current().hiddenScripts)
  const isMerged = (kind: MediaKind) => kind !== 'LIVE' && settings.current().mergeDuplicateTitles
  const view = (kind: MediaKind) => views[kind](shelves[kind], overridesOf(kind), hiddenMask(), isMerged(kind))

  const categories = byKind((kind) => remembered(
    (shelf: Shelf, edits: ReadonlyMap<string, CategoryOverride>, merge: boolean) => categoriesOf(kind, shelf, edits, merge),
  ))
  const shownCategories = byKind(() => remembered((all: readonly Category[]) => all.filter((it) => !it.isHidden)))
  const allCategories = (kind: MediaKind) => categories[kind](shelves[kind], overridesOf(kind), isMerged(kind))
  const rows = byKind(() => remembered(rowsOf))

  // --- Finding -------------------------------------------------------------------------------------------------

  const keys = byKind(() => remembered((shelf: Shelf) => {
    const index = new Map<string, number>()
    shelf.channels.forEach((channel, i) => { if (!index.has(channel.key)) index.set(channel.key, i) })
    return index
  }))
  const findIn = (kind: MediaKind, key: string): Channel | undefined => {
    const index = keys[kind](shelves[kind]).get(key)
    return index === undefined ? undefined : shelves[kind].channels[index]
  }
  const identities = byKind(() => remembered((shelf: Shelf) => {
    const index = new Map<string, number>()
    shelf.channels.forEach((channel, i) => {
      if (shelf.firstCopy[i] === i && channel.searchTitle) index.set(identityKey(channel.searchTitle, channel.identityYear), i)
    })
    return index
  }))
  const lines = byKind(() => remembered(lineStarts))

  /** Whether a channel may be in an answer, and once only when copies are merged. */
  function gate(kind: MediaKind, includeHidden: boolean): (index: number, channel: Channel) => boolean {
    const shelf = shelves[kind]
    const edits = overridesOf(kind)
    const mask = includeHidden ? 0 : hiddenMask()
    const seen = isMerged(kind) ? new Set<number>() : null
    return (index, channel) => {
      if (mask & channel.scriptMask || (!includeHidden && edits.get(channel.group)?.isHidden)) return false
      const first = shelf.firstCopy[index] ?? index
      if (seen?.has(first)) return false
      seen?.add(first)
      return true
    }
  }

  function named(kind: MediaKind, term: string, includeHidden: boolean, limit = PER_KIND): Channel[] {
    const wanted = term.toLowerCase()
    const shelf = shelves[kind]
    const text = shelf.loweredNames()
    const starts = lines[kind](shelf)
    const passes = gate(kind, includeHidden)
    const found: Channel[] = []
    let at = wanted ? text.indexOf(wanted) : -1
    while (at >= 0 && found.length < limit) {
      const index = lineAt(starts, at)
      const channel = shelf.channels[index]
      if (channel && passes(index, channel)) found.push(channel)
      const next = starts[index + 1]
      at = next === undefined ? -1 : text.indexOf(wanted, next)
    }
    return found
  }

  function describedAs(kind: MediaKind, term: string, { genre, year, includeHidden }: SearchOptions): Channel[] {
    const shelf = shelves[kind]
    const known = identities[kind](shelf)
    const wanted = new Set<number>()
    for (const title of described.matching(kind, genre, year)) {
      const first = known.get(identityKey(title.searchTitle, title.year))
      if (first !== undefined) wanted.add(first)
    }
    if (!wanted.size) return []
    const lowered = term.toLowerCase()
    const passes = gate(kind, includeHidden)
    const found: Channel[] = []
    for (let i = 0; i < shelf.count && found.length < PER_KIND; i++) {
      if (!wanted.has(shelf.firstCopy[i] ?? i)) continue
      const channel = shelf.channels[i]
      if (channel && (!lowered || channel.name.toLowerCase().includes(lowered)) && passes(i, channel)) found.push(channel)
    }
    return found
  }

  function liveSearch(term: string, { genre, year, includeHidden }: SearchOptions): Channel[] {
    // A channel has no year, and one that is asked for by year is not a channel.
    if (year !== null) return []
    if (!genre) return named('LIVE', term, includeHidden)
    if (!term) return named('LIVE', genre, includeHidden)
    const word = genre.toLowerCase()
    return named('LIVE', term, includeHidden, PER_KIND * LIVE_OVERSCAN)
      .filter((channel) => channel.name.toLowerCase().includes(word))
      .slice(0, PER_KIND)
  }

  // --- Rows ----------------------------------------------------------------------------------------------------

  const recent = remembered((films: readonly Channel[], series: readonly Channel[], isDated: boolean, limit: number, hour: number) => {
    if (!isDated) {
      // A list without dates: its end is where new things usually are, and the row then says so and no more.
      const tail = (channels: readonly Channel[], length: number) => (length ? channels.slice(-length).reverse() : [])
      const half = Math.floor(limit / 2)
      return { items: interleave(tail(films, limit - half), tail(series, half)), orderedByDate: false }
    }
    const since = hour * HOUR - RECENT
    // Out of what is shown, so that what is hidden does not use up places (BUG-113).
    const items = [...films, ...series].filter((channel) => (channel.addedAt ?? 0) >= since)
    return { items: items.sort(newestFirst).slice(0, limit), orderedByDate: true }
  })

  const favouriteKeys = remembered((all: readonly Favourite[]) => new Set(all.map((it) => it.sourceId + SEPARATOR + it.key)))
  const favourites = remembered((all: readonly Favourite[], from: Shelves) => {
    const wanted = all.filter((it) => it.sourceId === sourceId)
    // Not filtered: a star is somebody asking to see it, whatever else they asked not to.
    return (['LIVE', 'SERIES', 'VOD'] as const).flatMap((kind) => (from[kind].count ? wanted : [])
      .flatMap((it) => findIn(kind, it.key) ?? [])
      .sort((a, b) => a.order - b.order))
  })

  // --- Edits ---------------------------------------------------------------------------------------------------

  function edit(changed: readonly CategoryOverride[]) {
    const same = (a: CategoryOverride, b: CategoryOverride) => a.kind === b.kind && a.title === b.title
    const others = profile.get('categories').filter((it) => !changed.some((other) => same(it, other)))
    // What says nothing any more is not kept.
    const says = changed.filter((it) => it.isHidden || it.customName !== null || it.userOrder !== null)
    events.emit('categories', 'catalogue')
    return profile.put('categories', [...others, ...says])
  }
  const overrideOf = (kind: MediaKind, title: string): CategoryOverride =>
    overridesOf(kind).get(title) ?? { kind, title, customName: null, isHidden: false, userOrder: null }

  const catalogue: Catalogue = {
    isEmpty: (kind) => shelves[kind].count === 0,
    categories: (kind, includeHidden = false) =>
      includeHidden ? allCategories(kind) : shownCategories[kind](allCategories(kind)),
    browse: (kind, category) => (category === null ? view(kind).all : view(kind).byGroup.get(category) ?? []),
    rows: (kind, perRow) => rows[kind](catalogue.categories(kind), view(kind), perRow),
    search(term, options): SearchResults {
      const text = term.trim()
      const { genre, year, includeHidden } = options
      if (!text && !genre && year === null) return { live: [], films: [], series: [] }
      const isNarrowed = Boolean(genre) || year !== null
      const of = (kind: MediaKind) => (isNarrowed ? describedAs(kind, text, options) : named(kind, text, includeHidden))
      // Somebody who narrows a search is after a film.
      const wantsLive = !(isNarrowed || includeHidden) || settings.current().showLiveInSearch
      return { live: wantsLive ? liveSearch(text, options) : [], films: of('VOD'), series: of('SERIES') }
    },
    filters: () => described.filters(),
    recentlyAdded: (limit) => recent(
      view('VOD').all, view('SERIES').all, shelves.VOD.isDated || shelves.SERIES.isDated, limit, Math.floor(now() / HOUR),
    ),
    favourites: () => favourites(profile.get('favourites'), shelves),
    isFavourite: (channel) => favouriteKeys(profile.get('favourites')).has(channel.sourceId + SEPARATOR + channel.key),
    async toggleFavourite(channel) {
      const held = profile.get('favourites')
      const others = held.filter((it) => it.sourceId !== channel.sourceId || it.key !== channel.key)
      const isNew = others.length === held.length
      events.emit('favourites')
      await profile.put('favourites', isNew ? [...held, { sourceId: channel.sourceId, key: channel.key, at: now() }] : others)
    },
    versions(channel) {
      if (!isMerged(channel.kind) || channel.sourceId !== sourceId) return []
      const shelf = shelves[channel.kind]
      const first = channel.searchTitle && identities[channel.kind](shelf).get(identityKey(channel.searchTitle, channel.identityYear))
      if (typeof first !== 'number') return []
      const copies = shelf.channels.filter((_, index) => shelf.firstCopy[index] === first)
      return copies.length < 2 ? [] : labelVersions(copies)
    },
    find(source, key) {
      if (source !== sourceId) return null
      for (const kind of KINDS) {
        const channel = findIn(kind, key)
        if (channel) return channel
      }
      return null
    },
    hideCategory: (kind, title, isHidden) => edit([{ ...overrideOf(kind, title), isHidden }]),
    renameCategory: (kind, title, name) => edit([{ ...overrideOf(kind, title), customName: name?.trim() || null }]),
    async moveCategory(kind, title, by) {
      const titles = allCategories(kind).map((category) => category.title)
      const from = titles.indexOf(title)
      const to = from + by
      if (from < 0 || to < 0 || to >= titles.length) return
      titles.splice(to, 0, ...titles.splice(from, 1))
      // All of them, or the provider's next reshuffle would move the ones around it.
      await edit(titles.map((it, userOrder) => ({ ...overrideOf(kind, it), userOrder })))
    },
  }

  return {
    catalogue,
    shelves: () => shelves,
    shown: (kind) => view(kind).all,
    isReadable: (channel) => !(hiddenMask() & channel.scriptMask),
    titled({ kind, name, year }) {
      const index = identities[kind](shelves[kind]).get(identityKey(name, year))
      return index === undefined ? null : shelves[kind].channels[index] ?? null
    },

    async open(source) {
      const opened = source === null ? EMPTY : await read(source)
      sourceId = source
      show(opened)
      void settle(opened)
    },

    async store(source, listings, unread, isMerge) {
      const held = source === sourceId ? shelves : await read(source)
      for (const kind of KINDS) await held[kind].warm()
      const next: Record<MediaKind, Shelf> = { ...held }
      let nextId = nextIdOf(held)
      let isChanged = false
      for (const kind of KINDS) {
        // A list that never arrived has dropped nothing (BUG-071).
        if (unread.includes(kind)) continue
        const repacked = await repackShelf(held[kind], listings.filter((it) => it.kind === kind), isMerge, nextId, now())
        if (!repacked.isChanged) continue
        nextId = repacked.nextId
        isChanged = true
        next[kind] = openShelf(source, kind, repacked.packed)
        await next[kind].warm()
        await storage.set(record(source, kind), repacked.packed)
      }
      if (isChanged && source === sourceId) show(next)
      return isChanged
    },

    async forget(source) {
      await Promise.all(KINDS.map((kind) => storage.remove(record(source, kind))))
    },
  }
}

function byKind<T>(make: (kind: MediaKind) => T): Readonly<Record<MediaKind, T>> {
  return { LIVE: make('LIVE'), VOD: make('VOD'), SERIES: make('SERIES') }
}

function nextIdOf(shelves: Shelves): number {
  let highest = 0
  for (const kind of KINDS) for (const channel of shelves[kind].channels) highest = Math.max(highest, channel.id)
  return highest + 1
}

interface View {
  readonly all: readonly Channel[]
  readonly byGroup: ReadonlyMap<string, readonly Channel[]>
}

/**
 * Which copy of a title stands for the others: the first among those that may be shown, whatever category is open
 * (BUG-080). Were it the first of all, a title whose first copy is hidden would be gone.
 */
function viewOf(shelf: Shelf, edits: ReadonlyMap<string, CategoryOverride>, mask: number, merge: boolean): View {
  const all: Channel[] = []
  const byGroup = new Map<string, Channel[]>()
  const seen = new Uint8Array(merge ? shelf.count : 0)
  shelf.channels.forEach((channel, index) => {
    if (mask & channel.scriptMask || edits.get(channel.group)?.isHidden) return
    if (merge) {
      const first = shelf.firstCopy[index] ?? index
      if (seen[first]) return
      seen[first] = 1
    }
    all.push(channel)
    const group = byGroup.get(channel.group)
    if (group) group.push(channel)
    else byGroup.set(channel.group, [channel])
  })
  return { all, byGroup }
}

/**
 * Every category, hidden ones too, in the viewer's order and then the provider's.
 *
 * Merged, a title counts once among the shown ones and once more among the hidden: a hidden category that counted
 * nothing would be missing from the screen that brings it back (BUG-080).
 */
function categoriesOf(
  kind: MediaKind, shelf: Shelf, edits: ReadonlyMap<string, CategoryOverride>, merge: boolean,
): readonly Category[] {
  const counts = new Map<string, { itemCount: number; first: number }>()
  const seen = new Uint8Array(merge ? shelf.count : 0)
  shelf.channels.forEach((channel, index) => {
    if (merge) {
      const bit = edits.get(channel.group)?.isHidden ? 2 : 1
      const first = shelf.firstCopy[index] ?? index
      if ((seen[first] ?? 0) & bit) return
      seen[first] = (seen[first] ?? 0) | bit
    }
    const count = counts.get(channel.group)
    if (count) count.itemCount++
    else counts.set(channel.group, { itemCount: 1, first: index })
  })
  const place = (title: string) => edits.get(title)?.userOrder ?? Infinity
  const compare = (a: number, b: number) => (a === b ? 0 : a - b)
  return [...counts]
    .sort(([a, one], [b, other]) =>
      compare(place(a), place(b)) || compare(shelf.ranks.get(a) ?? 0, shelf.ranks.get(b) ?? 0) || one.first - other.first)
    .map(([title, { itemCount }]) => ({
      kind, title, itemCount,
      displayTitle: edits.get(title)?.customName ?? title,
      isHidden: edits.get(title)?.isHidden ?? false,
    }))
}

function rowsOf(categories: readonly Category[], view: View, perRow: number): readonly CategoryRow[] {
  return categories.flatMap((category) => {
    const items = view.byGroup.get(category.title)
    return items ? [{ category, items: items.slice(0, perRow) }] : []
  })
}

function identityKey(searchTitle: string, year: number | null): string {
  return `${searchTitle}${SEPARATOR}${year}`
}

/** Where each name begins in `loweredNames`. Counted there, because a letter can be two in lower case. */
function lineStarts(shelf: Shelf): Int32Array {
  const text = shelf.loweredNames()
  const starts = new Int32Array(shelf.count)
  for (let i = 1, at = 0; i < shelf.count; i++) {
    at = text.indexOf(SEPARATOR, at) + 1
    starts[i] = at
  }
  return starts
}

function lineAt(starts: Int32Array, position: number): number {
  let low = 0
  let high = starts.length - 1
  while (low < high) {
    const middle = (low + high + 1) >> 1
    if ((starts[middle] ?? 0) <= position) low = middle
    else high = middle - 1
  }
  return low
}

/** All the way down, because `sort` is not stable on the oldest televisions. */
function newestFirst(a: Channel, b: Channel): number {
  return (b.addedAt ?? 0) - (a.addedAt ?? 0) || KINDS.indexOf(a.kind) - KINDS.indexOf(b.kind) || a.order - b.order
}

function interleave<T>(first: readonly T[], second: readonly T[]): T[] {
  return Array.from({ length: Math.max(first.length, second.length) }, (_, i) => [first[i], second[i]])
    .flatMap((pair) => pair.filter((it): it is T => it !== undefined))
}
