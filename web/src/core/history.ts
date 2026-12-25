/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { History } from './library'
import type { HistoryEntry, MediaKind, WatchOrigin } from './model'
import type { Context, ProfileStore, WatchEvent } from './profileData'
import { SEPARATOR } from './shelf'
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
function titleKey(entry: HistoryEntry): string {
  return entry.seriesKey ?? entry.key
}

/** Never for something whose length nobody knows. */
function isFinished(entry: HistoryEntry): boolean {
  return entry.duration > 0 && entry.position / entry.duration >= FINISHED
}

export interface HistoryStore {
  readonly history: History
  /** The newest entry of each title of [kinds], at most twenty, finished or not. */
  recent(kinds: readonly MediaKind[]): readonly HistoryEntry[]
}

export function createHistory(
  { events, now }: Context, profile: ProfileStore, activeSource: () => number | null,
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

  const history: History = {
    // A finished film is done with. A finished episode has another one after it (BUG-105).
    continueWatching: (kinds) =>
      newest(kinds).filter((entry) => entry.seriesKey !== null || !isFinished(entry)).slice(0, SHOWN),
    resumePosition(sourceId, key) {
      const entry = entryOf(sourceId, key)
      return entry && !isFinished(entry) ? entry.position : 0
    },
    entry: entryOf,
    lastEpisode: (sourceId, seriesKey) =>
      profile.get('history').find((entry) => entry.sourceId === sourceId && entry.seriesKey === seriesKey) ?? null,
    save(entry) {
      const others = profile.get('history').filter((it) => it.sourceId !== entry.sourceId || it.key !== entry.key)
      events.emit('history')
      return profile.put('history', [{ ...entry, watchedAt: now() }, ...others].slice(0, KEPT))
    },
    remove(entry) {
      // All of a series, or the episode before it would take its place on the row.
      const isSame = (it: HistoryEntry) => it.sourceId === entry.sourceId &&
        (entry.seriesKey === null ? it.key === entry.key : it.seriesKey === entry.seriesKey)
      events.emit('history')
      return profile.put('history', profile.get('history').filter((it) => !isSame(it)))
    },
    watched(channel, fraction, startedAt, origin) {
      const event: WatchEvent = {
        sourceId: channel.sourceId, key: channel.key, kind: channel.kind, startedAt, origin,
        fraction: Math.min(1, Math.max(0, fraction || 0)),
      }
      const since = now() - YEAR
      return profile.put(
        'events',
        [event, ...profile.get('events')].filter((it) => it.startedAt >= since).slice(0, EVENTS_KEPT),
      )
    },
  }
  return { history, recent: (kinds) => newest(kinds).slice(0, SHOWN) }
}

const COUNTED = 0.25
const EVENT_WINDOW = 500
/** Looking for something says more than taking what was offered. */
const STRENGTH: readonly WatchOrigin[] = ['SEARCH', 'FAVOURITE', 'ROW', 'CONTINUE']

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
