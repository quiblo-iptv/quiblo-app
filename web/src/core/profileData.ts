/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Events } from './events'
import { isFinished } from './history'
import type { SeriesPreference, Storage } from './library'
import type { FeedRowId, HistoryEntry, MediaKind, Opinion, Settings, WatchOrigin } from './model'

/** What every part of the library is given. */
export interface Context {
  readonly storage: Storage
  readonly events: Events
  readonly now: () => number
}

export interface Favourite {
  readonly sourceId: number
  readonly key: string
  readonly at: number
}

export interface WatchEvent {
  readonly sourceId: number
  /** An episode's own, as the history has it. Before FEAT-054 it was the series'. */
  readonly key: string
  readonly kind: MediaKind
  readonly startedAt: number
  readonly fraction: number
  readonly origin: WatchOrigin
}

/** One title somebody has seen (`WatchedTitleEntity`). */
export interface WatchedMark {
  readonly sourceId: number
  /** A film's own, or the series'. Never an episode's. */
  readonly key: string
  readonly kind: MediaKind
  /** As the provider wrote it: what it is found by on the next account, and what it is called when it is gone. */
  readonly title: string
  /** When it was last watched to the end, or marked. */
  readonly at: number
}

export interface HeldOpinion {
  readonly opinion: Opinion
  readonly kind: MediaKind
  readonly at: number
}

export interface CategoryOverride {
  readonly kind: MediaKind
  readonly title: string
  readonly customName: string | null
  readonly isHidden: boolean
  /** Null and "at the top" are different facts: only one of them outlives the provider's own reshuffle. */
  readonly userOrder: number | null
}

export interface HeldFeedEntry {
  readonly key: string | null
  readonly title: string
  readonly posterUrl: string | null
  readonly kind: MediaKind
  readonly rank: number | null
  readonly becauseOf: string | null
  readonly builtAt: number
}

/** Everything that belongs to one person. One record each, so that a resume point does not rewrite the rest. */
export interface ProfileData {
  readonly settings: Partial<Settings>
  readonly favourites: readonly Favourite[]
  /** Newest first. */
  readonly history: readonly HistoryEntry[]
  /** Newest first. */
  readonly events: readonly WatchEvent[]
  /** By `suggestionKey`. One said before FEAT-054 is the word alone, and nobody knows of what kind or when. */
  readonly opinions: ReadonlyMap<string, HeldOpinion | Opinion>
  /**
   * Last seen first. It outlives the account it was seen on: a viewer who changes provider has not forgotten what they
   * watched, and the same film on the next one is found again by its name.
   */
  readonly watched: readonly WatchedMark[]
  readonly categories: readonly CategoryOverride[]
  readonly series: ReadonlyMap<string, SeriesPreference>
  readonly feeds: ReadonlyMap<string, readonly HeldFeedEntry[]>
}

type Part = keyof ProfileData

const EMPTY: ProfileData = {
  settings: {}, favourites: [], history: [], events: [], opinions: new Map(), watched: [], categories: [],
  series: new Map(), feeds: new Map(),
}
const PARTS = Object.keys(EMPTY) as Part[]
const PREFIX = 'profile/'

/** Nobody has said who is watching. Nothing is written for them. */
export const NOBODY = 0

export function feedKey(sourceId: number, row: FeedRowId): string {
  return `${sourceId}/${row}`
}

/**
 * The list of somebody who was here before there was one (`MIGRATION_27_28`): the films they have finished.
 *
 * Not the series. What is held says which episode was finished, and not whether another one came after it.
 */
function finishedFilms(history: readonly HistoryEntry[]): readonly WatchedMark[] {
  return history.filter((it) => it.kind === 'VOD' && it.seriesKey === null && it.title && isFinished(it))
    .map(({ sourceId, key, kind, title, watchedAt }) => ({ sourceId, key, kind, title, at: watchedAt }))
}

export interface ProfileStore {
  /** Whose data this is, or [NOBODY]. */
  readonly id: number
  get<P extends Part>(part: P): ProfileData[P]
  put<P extends Part>(part: P, value: ProfileData[P]): Promise<void>
  open(id: number): Promise<void>
  forget(id: number): Promise<void>
  /** Forgets everyone but [ids]: what an app that was closed in the middle of forgetting somebody left (BUG-040). */
  keepOnly(ids: ReadonlySet<number>): Promise<void>
  /** Forgets a source that is gone, for everyone. */
  forgetSource(sourceId: number, ids: readonly number[]): Promise<void>
}

export function createProfileStore(storage: Storage): ProfileStore {
  let id = NOBODY
  let data = EMPTY
  const record = (profile: number, part: Part) => `${PREFIX}${profile}/${part}`

  async function read(profile: number): Promise<ProfileData> {
    const parts = await Promise.all(PARTS.map((part) => storage.get<ProfileData[Part]>(record(profile, part))))
    const held: Record<string, unknown> = {}
    PARTS.forEach((part, index) => { held[part] = parts[index] ?? EMPTY[part] })
    const data = held as unknown as ProfileData
    return parts[PARTS.indexOf('watched')] ? data : { ...data, watched: finishedFilms(data.history) }
  }

  return {
    get id() {
      return id
    },
    get: (part) => data[part],
    async put(part, value) {
      data = { ...data, [part]: value }
      if (id !== NOBODY) await storage.set(record(id, part), value)
    },
    async open(next) {
      const opened = next === NOBODY ? EMPTY : await read(next)
      id = next
      data = opened
    },
    async forget(profile) {
      await Promise.all((await storage.keys(`${PREFIX}${profile}/`)).map((key) => storage.remove(key)))
    },
    async keepOnly(ids) {
      const dead = (await storage.keys(PREFIX)).filter((key) => !ids.has(Number(key.split('/')[1])))
      await Promise.all(dead.map((key) => storage.remove(key)))
    },
    async forgetSource(sourceId, ids) {
      const isOther = (key: string) => !key.startsWith(`${sourceId}/`)
      const without = (from: ProfileData): Partial<ProfileData> => ({
        favourites: from.favourites.filter((it) => it.sourceId !== sourceId),
        history: from.history.filter((it) => it.sourceId !== sourceId),
        events: from.events.filter((it) => it.sourceId !== sourceId),
        series: new Map([...from.series].filter(([key]) => isOther(key))),
        feeds: new Map([...from.feeds].filter(([key]) => isOther(key))),
        // All of it stays. It is written because it may have been read out of the history that goes here.
        watched: from.watched,
      })
      if (id !== NOBODY) data = { ...data, ...without(data) }
      for (const profile of ids) {
        const left = without(profile === id ? data : await read(profile))
        await Promise.all((Object.keys(left) as Part[]).map((part) => storage.set(record(profile, part), left[part])))
      }
    },
  }
}
