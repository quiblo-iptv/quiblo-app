/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { History } from './library'
import type { Episode, HistoryEntry, MediaKind, WatchOrigin } from './model'
import type { Context, ProfileStore, WatchEvent } from './profileData'
import { SEPARATOR } from './shelf'
import { settles, type WatchedStore } from './watched'
import { remembered } from './work'

/**
 * What was watched and how far. Ported from `WatchHistoryRepository.kt`, `WatchEventRepository.kt` and the rules in
 * `HistoryEntry.kt`.
 */
const SHOWN = 20
const LOOKED_AT = 200
const KEPT = 3_000
/** The credits. */
const FINISHED = 0.95
const YEAR = 365 * 24 * 60 * 60_000
const EVENTS_KEPT = 5_000

/** An entry of a series counts for the series. */
export function titleKey(entry: HistoryEntry): string {
  return entry.seriesKey ?? entry.key
}

/** Never for something whose length nobody knows. */
export function isFinished(entry: HistoryEntry): boolean {
  return entry.duration > 0 && entry.position / entry.duration >= FINISHED
}

/**
 * Whether the episode at [streamUrl] is the last there is, so that finishing it is finishing the series. Ported from
 * `SeriesDetails.isLastEpisode`.
 *
 * By season and number, because a panel may send them newest first. Specials are season zero and come after nothing,
 * unless they are all there is.
 */
export function isLastEpisode(episodes: readonly Episode[], streamUrl: string): boolean {
  const seasons = episodes.filter((it) => it.season > 0)
  const numbered = seasons.length ? seasons : episodes
  const isLater = (one: Episode, other: Episode) => (one.season - other.season || one.number - other.number) > 0
  // Two listings of one episode are both the last one.
  return numbered.some((it) => it.streamUrl === streamUrl && !numbered.some((other) => isLater(other, it)))
}

/** One title somebody has played, and every part of it they have played. */
export interface PlayedTitle {
  /** The part last touched, which for a film is the film. */
  readonly latest: HistoryEntry
  readonly parts: readonly HistoryEntry[]
}

export interface HistoryStore {
  readonly history: History
  /**
   * Everything played of the active source, one entry a title, the newest first.
   *
   * All of it, and the whole of each series (BUG-145). The suggestions were made from the twenty titles that are on
   * screen, and a series stood there for the episode last touched: what was finished before the last twenty was
   * suggested again, and somebody who had just opened the thirtieth episode had watched three per cent of it.
   */
  played(): readonly PlayedTitle[]
}

/** When the provider last added to a title of its own, if it says. */
export type ChangedAt = (sourceId: number, key: string) => number | null

export function createHistory(
  { events, now }: Context, profile: ProfileStore, watched: WatchedStore, changedAt: ChangedAt,
  activeSource: () => number | null,
): HistoryStore {
  const index = remembered((entries: readonly HistoryEntry[]) =>
    new Map(entries.map((entry) => [entry.sourceId + SEPARATOR + entry.key, entry])))
  const entryOf = (sourceId: number, key: string) => index(profile.get('history')).get(sourceId + SEPARATOR + key) ?? null

  function newest(kinds: readonly MediaKind[]): HistoryEntry[] {
    const source = activeSource()
    const seen = new Set<string>()
    return profile.get('history')
      .filter((entry) => entry.sourceId === source && entry.title && kinds.includes(entry.kind))
      .slice(0, LOOKED_AT)
      .filter((entry) => !seen.has(titleKey(entry)) && seen.add(titleKey(entry)))
  }

  /** Seen since it was last played. Nothing is deleted for that, which is what lets a mark be taken back. */
  function isSeen(entry: HistoryEntry): boolean {
    const mark = watched.find(entry.sourceId, titleKey(entry), entry.kind, entry.title)
    return mark !== null && settles(mark, entry.watchedAt, changedAt(entry.sourceId, titleKey(entry)))
  }

  const played = remembered((entries: readonly HistoryEntry[], source: number | null) => {
    const titles = new Map<string, { latest: HistoryEntry; parts: HistoryEntry[] }>()
    for (const entry of entries) {
      if (entry.sourceId !== source || !entry.title || entry.kind === 'LIVE') continue
      const held = titles.get(titleKey(entry))
      if (held) held.parts.push(entry)
      else titles.set(titleKey(entry), { latest: entry, parts: [entry] })
    }
    return [...titles.values()]
  })

  const history: History = {
    // A finished film is done with. A finished episode has another one after it (BUG-105), unless the viewer has
    // seen the whole series (FEAT-054).
    continueWatching: (kinds) =>
      newest(kinds).filter((entry) => (entry.seriesKey !== null || !isFinished(entry)) && !isSeen(entry)).slice(0, SHOWN),
    resumePosition(sourceId, key) {
      const entry = entryOf(sourceId, key)
      if (!entry || isFinished(entry)) return 0
      // A film marked as seen with half of it left is not one to resume, unless it was played since.
      return entry.seriesKey === null && isSeen(entry) ? 0 : entry.position
    },
    entry: entryOf,
    lastEpisode: (sourceId, seriesKey) =>
      profile.get('history').find((entry) => entry.sourceId === sourceId && entry.seriesKey === seriesKey) ?? null,
    async save(entry, episodes = []) {
      const others = profile.get('history').filter((it) => it.sourceId !== entry.sourceId || it.key !== entry.key)
      events.emit('history')
      // A film's credits are its end. An episode's are not the series', unless there is none after it.
      const isOver = isFinished(entry) && (entry.seriesKey === null || isLastEpisode(episodes, entry.key))
      await Promise.all([
        profile.put('history', [{ ...entry, watchedAt: now() }, ...others].slice(0, KEPT)),
        // After the place is written, so the mark is the later of the two.
        isOver && watched.add({ ...entry, key: titleKey(entry) }),
      ])
    },
    remove(entry) {
      // All of a series, or the episode before it would take its place on the row.
      const isSame = (it: HistoryEntry) => it.sourceId === entry.sourceId &&
        (entry.seriesKey === null ? it.key === entry.key : it.seriesKey === entry.seriesKey)
      events.emit('history')
      return profile.put('history', profile.get('history').filter((it) => !isSame(it)))
    },
    watched(channel, fraction, startedAt, origin, episode) {
      const event: WatchEvent = {
        sourceId: channel.sourceId, key: episode?.streamUrl ?? channel.key, kind: channel.kind, startedAt, origin,
        fraction: Math.min(1, Math.max(0, fraction || 0)),
      }
      const since = now() - YEAR
      return profile.put(
        'events',
        [event, ...profile.get('events')].filter((it) => it.startedAt >= since).slice(0, EVENTS_KEPT),
      )
    },
  }
  return { history, played: () => played(profile.get('history'), activeSource()) }
}

const COUNTED = 0.25
const EVENT_WINDOW = 500
/** Looking for something says more than taking what was offered. */
export const STRENGTH: readonly WatchOrigin[] = ['SEARCH', 'FAVOURITE', 'ROW', 'CONTINUE']

export interface Habit {
  readonly plays: number
  readonly hour: number
  readonly origin: WatchOrigin
}

/** How each title of one source is watched: how often, at what time of day and how it was found. */
export function habitsOf(all: readonly WatchEvent[], sourceId: number): ReadonlyMap<string, Habit> {
  const events = all.filter((event) => event.sourceId === sourceId)
  const byKey = new Map<string, WatchEvent[]>()
  for (const event of events.slice(0, EVENT_WINDOW)) byKey.set(event.key, [...byKey.get(event.key) ?? [], event])
  return new Map([...byKey].map(([key, own]) => [key, {
    plays: events.filter((event) => event.key === key && event.fraction >= COUNTED).length || 1,
    hour: usualHour(own.map((event) => hourOf(event.startedAt))),
    origin: STRENGTH.find((origin) => own.some((event) => event.origin === origin)) ?? 'ROW',
  }]))
}

export function hourOf(instant: number): number {
  return new Date(instant).getHours()
}

/** Eleven at night and one in the morning are midnight, and not noon. */
export function usualHour(hours: readonly number[]): number {
  const mean = (of: (angle: number) => number) =>
    hours.reduce((sum, hour) => sum + of(hour * 2 * Math.PI / 24), 0) / hours.length
  return Math.trunc((Math.atan2(mean(Math.sin), mean(Math.cos)) * 24 / (2 * Math.PI) + 24) % 24)
}
