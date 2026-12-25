/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { type Listing, stableKey } from './listing'
import type { Channel, MediaKind } from './model'
import { titleIdentity } from './titles/identity'
import { scriptMask } from './titles/scripts'
import { breathe, mapSlowly, SLICE } from './work'

/**
 * Everything of one kind that one source has. Ported from `ChannelEntity.kt`, and from how `Daos.kt` fills it.
 *
 * Stored as one record and in columns: a hundred thousand titles are then a dozen long strings, which IndexedDB
 * copies in milliseconds, where a hundred thousand objects take a television many seconds.
 */
export interface Shelf {
  readonly kind: MediaKind
  readonly count: number
  /** In the provider's order, which is what `Channel.order` counts in. */
  readonly channels: readonly Channel[]
  /** For each of them, the first one that is the same title. A title that cannot be identified is only itself. */
  readonly firstCopy: Int32Array
  /** Where each category stood in the provider's own list of them. */
  readonly ranks: ReadonlyMap<string, number>
  /** Every name in lower case, one after another, for the search. */
  loweredNames(): string
  readonly isDated: boolean
  /** Whether the titles were identified by the rules this version has. */
  readonly isCurrent: boolean
  /** Makes [channels] a slice at a time, before somebody asks for all of them at once. */
  warm(): Promise<void>
}

export interface PackedShelf {
  readonly rules: number
  readonly count: number
  readonly names: string
  readonly urls: string
  readonly guideIds: string
  readonly logos: string
  readonly streamIds: string
  readonly searchTitles: string
  readonly groups: readonly string[]
  readonly ranks: readonly number[]
  readonly groupOf: Int32Array
  readonly ids: Float64Array
  readonly addedAt: Float64Array
  readonly years: Int16Array
  readonly masks: Int16Array
  readonly firstCopy: Int32Array
}

/** Raise this when `titleIdentity` or `scriptMask` answers differently, and stored titles are read again (`CatalogueIdentityBackfill.kt`). */
const RULES = 1

/** Between two entries of a column. No provider can have put it in a name. */
export const SEPARATOR = '\0'

/** A category no list of categories mentions comes after the ones that do. */
const UNRANKED = 0x7fffffff

export function openShelf(sourceId: number, kind: MediaKind, packed: PackedShelf | undefined): Shelf {
  if (!packed) return emptyShelf(kind)
  const channels: Channel[] = []
  let columns: Record<'names' | 'urls' | 'guideIds' | 'logos' | 'streamIds' | 'searchTitles', string[]> | null = null

  const fill = (until: number) => {
    columns ??= {
      names: packed.names.split(SEPARATOR),
      urls: packed.urls.split(SEPARATOR),
      guideIds: packed.guideIds.split(SEPARATOR),
      logos: packed.logos.split(SEPARATOR),
      streamIds: packed.streamIds.split(SEPARATOR),
      searchTitles: packed.searchTitles.split(SEPARATOR),
    }
    for (let i = channels.length; i < until; i++) {
      const tvgId = columns.guideIds[i] || null
      const streamUrl = columns.urls[i] ?? ''
      const addedAt = packed.addedAt[i] ?? NaN
      channels.push({
        id: packed.ids[i] ?? 0,
        sourceId,
        key: stableKey({ tvgId, streamUrl }),
        name: columns.names[i] ?? '',
        kind,
        streamUrl,
        tvgId,
        logoUrl: columns.logos[i] || null,
        group: packed.groups[packed.groupOf[i] ?? 0] ?? '',
        providerStreamId: columns.streamIds[i] || null,
        addedAt: Number.isNaN(addedAt) ? null : addedAt,
        order: i,
        searchTitle: columns.searchTitles[i] ?? '',
        identityYear: packed.years[i] || null,
        scriptMask: packed.masks[i] ?? 0,
      })
    }
    if (channels.length === packed.count) columns = null
  }

  let lowered: string | null = null
  return {
    kind,
    count: packed.count,
    get channels() {
      if (channels.length < packed.count) fill(packed.count)
      return channels
    },
    firstCopy: packed.firstCopy,
    ranks: new Map(packed.groups.map((group, index) => [group, packed.ranks[index] ?? UNRANKED])),
    loweredNames: () => lowered ??= packed.names.toLowerCase(),
    isDated: packed.addedAt.some((date) => !Number.isNaN(date)),
    isCurrent: packed.rules === RULES,
    async warm() {
      while (channels.length < packed.count) {
        await breathe()
        fill(Math.min(packed.count, channels.length + SLICE))
      }
    },
  }
}

export function emptyShelf(kind: MediaKind): Shelf {
  return {
    kind, count: 0, channels: [], firstCopy: new Int32Array(0), ranks: new Map(), loweredNames: () => '',
    isDated: false, isCurrent: true, warm: async () => {},
  }
}

export interface Repacked {
  readonly packed: PackedShelf
  /** False when the provider has nothing new. Then nothing is written and nothing on screen is asked to redraw. */
  readonly isChanged: boolean
  readonly nextId: number
}

/**
 * [listings] as a shelf, in the place of [held].
 *
 * Merged, a title that is still listed keeps its id and the day it arrived. That is for the refresh nobody asked
 * for: whatever is on screen still points at something. A key that is listed twice is two titles, and the second
 * listing takes the second one that is held (BUG-075).
 *
 * A title without a date gets today's when it was not there yesterday. One that was there without a date stays
 * without: `mergeForSource` in Kotlin dates those too, and then a whole playlist is new on its second day.
 */
export async function repackShelf(
  held: Shelf, listings: readonly Listing[], isMerge: boolean, firstId: number, now: number,
): Promise<Repacked> {
  const count = listings.length
  const heldNumber = numbering()
  const heldByKey = new Map<string, Channel>()
  await mapSlowly(held.channels, (channel) => heldByKey.set(heldNumber(channel.key), channel))

  const groups = new Map<string, number>()
  const ranks: number[] = []
  const columns = {
    names: new Array<string>(count), urls: new Array<string>(count), guideIds: new Array<string>(count),
    logos: new Array<string>(count), streamIds: new Array<string>(count), searchTitles: new Array<string>(count),
  }
  const groupOf = new Int32Array(count)
  const ids = new Float64Array(count)
  const addedAt = new Float64Array(count)
  const years = new Int16Array(count)
  const masks = new Int16Array(count)
  const firstCopy = new Int32Array(count)

  const number = numbering()
  const copies = new Map<string, number>()
  let nextId = firstId
  let isChanged = count !== held.count || !held.isCurrent

  await mapSlowly(listings, (listing, i) => {
    const name = plain(listing.name)
    const streamUrl = plain(listing.streamUrl)
    const tvgId = plain(listing.tvgId ?? '')
    const before = heldByKey.get(number(stableKey({ tvgId, streamUrl })))
    const isKnown = before && before.name === name && held.isCurrent
    const identity = isKnown ? { searchTitle: before.searchTitle, year: before.identityYear } : titleIdentity(name)
    const kept = isMerge ? before : undefined
    const date = listing.addedAt ?? (kept ? kept.addedAt : isMerge && held.count ? now : null)

    let group = groups.get(listing.group)
    if (group === undefined) {
      group = groups.size
      groups.set(listing.group, group)
      ranks.push(UNRANKED)
    }
    ranks[group] = Math.min(ranks[group] ?? UNRANKED, listing.categoryIndex ?? UNRANKED)

    columns.names[i] = name
    columns.urls[i] = streamUrl
    columns.guideIds[i] = tvgId
    columns.logos[i] = plain(listing.logoUrl ?? '')
    columns.streamIds[i] = plain(listing.providerStreamId ?? '')
    columns.searchTitles[i] = identity.searchTitle
    groupOf[i] = group
    ids[i] = kept ? kept.id : nextId++
    addedAt[i] = date ?? NaN
    years[i] = identity.year ?? 0
    masks[i] = isKnown ? before.scriptMask : scriptMask(name)

    const copy = `${identity.searchTitle}${SEPARATOR}${identity.year}`
    const first = identity.searchTitle ? copies.get(copy) : i
    if (first === undefined) copies.set(copy, i)
    firstCopy[i] = first ?? i

    isChanged = isChanged || !kept || kept.order !== i || kept.name !== name || kept.streamUrl !== streamUrl ||
      kept.group !== listing.group || kept.addedAt !== date || (kept.logoUrl ?? '') !== columns.logos[i] ||
      (kept.tvgId ?? '') !== tvgId || (kept.providerStreamId ?? '') !== columns.streamIds[i]
  })
  for (const [group, index] of groups) isChanged = isChanged || held.ranks.get(group) !== ranks[index]

  return {
    isChanged,
    nextId,
    packed: {
      rules: RULES,
      count,
      names: columns.names.join(SEPARATOR),
      urls: columns.urls.join(SEPARATOR),
      guideIds: columns.guideIds.join(SEPARATOR),
      logos: columns.logos.join(SEPARATOR),
      streamIds: columns.streamIds.join(SEPARATOR),
      searchTitles: columns.searchTitles.join(SEPARATOR),
      groups: [...groups.keys()],
      ranks,
      groupOf, ids, addedAt, years, masks, firstCopy,
    },
  }
}

/** What [shelf] was made from, for reading its titles again under new rules. */
export function listingsOf(shelf: Shelf): Listing[] {
  return shelf.channels.map((channel) => {
    const rank = shelf.ranks.get(channel.group) ?? UNRANKED
    return { ...channel, categoryIndex: rank === UNRANKED ? null : rank }
  })
}

function plain(text: string): string {
  return text.includes(SEPARATOR) ? text.split(SEPARATOR).join('') : text
}

/** Tells the second listing of a key from the first. Almost every key is listed once and comes back as itself. */
function numbering(): (key: string) => string {
  const seen = new Map<string, number>()
  return (key) => {
    const earlier = seen.get(key) ?? 0
    seen.set(key, earlier + 1)
    return earlier ? `${key}${SEPARATOR}${earlier}` : key
  }
}
