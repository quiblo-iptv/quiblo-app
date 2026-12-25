/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { vi } from 'vitest'
import { createLibrary } from '../../src/core/index'
import type { Library, NewSource, RefreshOutcome, Secrets, Storage } from '../../src/core/library'
import type { Channel, Credentials, HistoryEntry, MediaKind } from '../../src/core/model'
import { memoryStorage } from '../../src/core/storage'
import { ACCEPTED, ACCOUNT, PANEL, type Reply, server, type Server } from './server'

/** A whole library over a made-up provider and a made-up film database. */
export const DAY = 24 * 60 * 60_000
export const NOW = Date.UTC(2026, 5, 15, 12)

export interface World {
  readonly library: Library
  readonly storage: Storage
  readonly secrets: Secrets
  readonly server: Server
  /** What the panel answers by action, to change in the middle of a test. */
  readonly panel: Record<string, Reply>
  /** What The Movie Database answers, by path. */
  tmdb: (path: string, url: URL) => Reply
  /** Everything but the panel and The Movie Database. */
  other: (url: URL) => Reply | undefined
  /** The app closed and opened again. */
  reopened(): Promise<Library>
}

/** A panel is asked slowly. With `vi.useFakeTimers()`, this lets the time go by. */
export async function settled<T>(promise: Promise<T>): Promise<T> {
  if (!vi.isFakeTimers()) return promise
  let isDone = false
  const watched = promise.then((value) => { isDone = true; return value }, (error: unknown) => { isDone = true; throw error })
  watched.catch(() => undefined)
  while (!isDone) await vi.advanceTimersByTimeAsync(100)
  return watched
}

export function plainSecrets(): Secrets {
  const accounts = new Map<number, Credentials>()
  let key: string | null = null
  return {
    credentials: async (id) => accounts.get(id) ?? null,
    setCredentials: async (id, credentials) => { if (credentials) accounts.set(id, credentials); else accounts.delete(id) },
    tmdbKey: async () => key,
    setTmdbKey: async (next) => { key = next },
  }
}

export async function world(panel: Record<string, Reply> = {}): Promise<World> {
  const storage = memoryStorage()
  const secrets = plainSecrets()
  const asked = server((url, action) => {
    if (url.hostname === 'api.themoviedb.org') return made.tmdb(url.pathname.replace('/3', ''), url)
    if (url.pathname.endsWith('/player_api.php')) return made.panel[action ?? 'account'] ?? (action ? '[]' : ACCEPTED)
    return made.other(url)
  })
  const open = async () => {
    const library = createLibrary({ request: asked.request, storage, secrets, version: 'test' })
    await settled(library.open())
    return library
  }
  const made = {
    storage, secrets, server: asked, panel: { ...panel },
    tmdb: (() => '{"results":[]}') as World['tmdb'],
    other: (() => undefined) as World['other'],
    library: await open(),
    reopened: open,
  }
  return made
}

export const XTREAM: NewSource = { name: 'Panel', url: PANEL, ...ACCOUNT }

export async function add(library: Library, form: NewSource = XTREAM): Promise<RefreshOutcome> {
  const adding = library.sources.add(form)
  if (!adding) throw new Error('incomplete')
  return settled(adding)
}

/** A panel with [panel] on it, watched by somebody. */
export async function watching(panel: Record<string, Reply>): Promise<World> {
  const made = await world(panel)
  const someone = await made.library.profiles.add('Someone', null)
  if (someone) await made.library.profiles.select(someone.id)
  await add(made.library)
  return made
}

export interface Item {
  readonly name: string
  readonly shelf?: string
  /** Millis. */
  readonly added?: number
}

const ACTIONS = {
  LIVE: ['get_live_streams', 'get_live_categories', 1000],
  VOD: ['get_vod_streams', 'get_vod_categories', 2000],
  SERIES: ['get_series', 'get_series_categories', 3000],
} as const

/** What a panel answers for [items], whose ids are 1001, 2001 or 3001 and on. */
export function listed(kind: MediaKind, items: readonly (Item | string)[], shelves?: readonly string[]): Record<string, string> {
  const all = items.map((item): Item => (typeof item === 'string' ? { name: item } : item))
  const names = shelves ?? [...new Set(all.map((item) => item.shelf ?? 'All'))]
  const [streams, categories, base] = ACTIONS[kind]
  return {
    [streams]: JSON.stringify(all.map(({ name, shelf = 'All', added }, index) => ({
      [kind === 'SERIES' ? 'series_id' : 'stream_id']: base + index + 1,
      name,
      category_id: String(names.indexOf(shelf)),
      ...(added === undefined ? {} : { added: String(added / 1000) }),
    }))),
    [categories]: JSON.stringify(names.map((name, index) => ({ category_id: String(index), category_name: name }))),
  }
}

export const namesOf = (channels: readonly Channel[]) => channels.map((channel) => channel.name)

export function named(library: Library, name: string): Channel {
  for (const kind of ['LIVE', 'VOD', 'SERIES'] as const) {
    const channel = library.catalogue.browse(kind, null).find((it) => it.name === name)
    if (channel) return channel
  }
  throw new Error(`no ${name}`)
}

export function watchedEntry(channel: Channel, position: number, rest: Partial<HistoryEntry> = {}): HistoryEntry {
  return {
    key: channel.key, sourceId: channel.sourceId, kind: channel.kind, title: channel.name, artworkUrl: null, position,
    duration: 100, watchedAt: 0, seriesKey: null, season: null, episode: null, ...rest,
  }
}
