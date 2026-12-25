/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { type Answer, failed, type Failure, failureOf, type Fetch, ok } from '../failure'
import { parseList } from '../json'
import type { Credentials, FilmDetails, MediaKind, SeriesDetails } from '../model'
import { createPace, type Pace } from '../work'
import {
  type Batch, type Broadcast, readAccount, readBatch, readChannel, type ReadEntry, readFilm, readFilmDetails,
  readGuide, readSeries, readSeriesDetails, readShelves,
} from './read'

/** Asks an Xtream panel. Ported from `XtreamClient.kt` and `XtreamSource.kt`. */
export interface Panel {
  load(base: string, credentials: Credentials): Promise<Answer<PanelCatalogue>>
  /** Null when the panel answered with something that says nothing about the account. */
  health(base: string, credentials: Credentials): Promise<AccountHealth | null>
  guide(base: string, credentials: Credentials, streamId: string, full: boolean): Promise<Answer<readonly Broadcast[]>>
  series(base: string, credentials: Credentials, id: string): Promise<Answer<SeriesDetails>>
  film(base: string, credentials: Credentials, id: string): Promise<Answer<FilmDetails>>
}

export interface PanelCatalogue extends Batch {
  readonly liveFormats: readonly string[] | null
  /** Kinds the panel failed to answer about. What is stored of them stays (BUG-071). */
  readonly unread: readonly MediaKind[]
}

/** What the panel says about the account, asked when something does not play. */
export type AccountHealth =
  | { readonly state: 'ok'; readonly expiresAt: number | null; readonly active: number | null; readonly max: number | null }
  | { readonly state: 'expired'; readonly at: number | null }
  | { readonly state: 'disabled' | 'rejected' | 'blocked' | 'unreachable' | 'offline' }
  | { readonly state: 'error'; readonly status: number }

/**
 * Which panels have refused this device, and until when.
 *
 * By address and not for the app as a whole (BUG-078), and kept between launches: starting the app again is the
 * first thing somebody tries, and asking again is what makes the refusal longer.
 */
export interface Blocks {
  isBlocked(base: string): boolean
  block(base: string, until: number): void
}

const TIMEOUT = 30_000
const HEALTH_TIMEOUT = 5_000
const BACKOFF = 15 * 60_000
/** What panels answer to a device that asked too often. The 46x are one panel software's own. */
const BLOCKED: ReadonlySet<number> = new Set([429, 460, 461, 462, 463, 469])

export function createPanel(fetch: Fetch, blocks: Blocks, now: () => number, pace: Pace = createPace(400, 8)): Panel {
  async function ask<T>(
    base: string,
    credentials: Credentials,
    query: Readonly<Record<string, string>>,
    read: (body: string) => T | Promise<T>,
    timeoutMs = TIMEOUT,
  ): Promise<Answer<T>> {
    if (blocks.isBlocked(base)) return failed('blocked')
    try {
      await pace.take()
      const parameters = { username: credentials.username, password: credentials.password, ...query }
      const search = Object.entries(parameters).map(([key, value]) => `${key}=${encodeURIComponent(value)}`).join('&')
      const response = await fetch({ url: `${base}/player_api.php?${search}`, timeoutMs })
      const refusal = refusalOf(response.status)
      if (refusal === 'blocked') blocks.block(base, now() + BACKOFF)
      if (refusal) return failed(refusal)
      const body = await response.text()
      return body.trimStart().startsWith('<') ? failed('not-a-playlist') : ok(await read(body))
    } catch (error) {
      return failed(error instanceof SyntaxError ? 'not-a-playlist' : failureOf(error))
    }
  }

  const list = (base: string, credentials: Credentials, action: string) => ask(base, credentials, { action }, parseList)

  /**
   * [entries] on their shelves.
   *
   * Titles whose shelves could not be read are a failure and not one long shelf of everything, which would bring
   * the viewer's hidden categories back (BUG-033).
   */
  async function shelved(
    base: string, credentials: Credentials, entries: readonly unknown[], categories: string, read: ReadEntry,
  ): Promise<Answer<Batch>> {
    if (!entries.length) return ok({ listings: [], skipped: 0 })
    const shelves = await list(base, credentials, categories)
    return shelves.ok ? ok(await readBatch(entries, readShelves(shelves.value), read)) : shelves
  }

  /** Films and series. A panel without them answers 404, and one in trouble does not cost us the ones we have. */
  async function optional(
    base: string, credentials: Credentials, streams: string, categories: string, read: ReadEntry,
  ): Promise<Answer<Batch & { readonly unread: Failure | null }>> {
    const entries = await list(base, credentials, streams)
    if (entries.ok) {
      const batch = await shelved(base, credentials, entries.value, categories, read)
      return batch.ok ? ok({ ...batch.value, unread: null }) : batch
    }
    if (entries.failure === 'blocked') return entries
    return ok({ listings: [], skipped: 0, unread: entries.failure === 'not-found' ? null : entries.failure })
  }

  return {
    async load(base, credentials) {
      const account = await ask(base, credentials, {}, (body) => readAccount(JSON.parse(body), now()))
      if (!account.ok) return account
      if (!account.value?.isAccepted) return failed('unauthorised')
      if (account.value.isDisabled) return failed('disabled')
      if (account.value.isExpired) return failed('expired')

      const channels = await list(base, credentials, 'get_live_streams')
      if (!channels.ok) return channels
      const live = await shelved(base, credentials, channels.value, 'get_live_categories', readChannel)
      if (!live.ok) return live
      const films = await optional(base, credentials, 'get_vod_streams', 'get_vod_categories', readFilm)
      if (!films.ok) return films
      const series = await optional(base, credentials, 'get_series', 'get_series_categories', readSeries)
      if (!series.ok) return series

      const listings = [...live.value.listings, ...films.value.listings, ...series.value.listings]
      if (!listings.length) return failed(films.value.unread ?? series.value.unread ?? 'empty')
      return ok({
        listings,
        skipped: live.value.skipped + films.value.skipped + series.value.skipped,
        liveFormats: account.value.liveFormats,
        unread: [...(films.value.unread ? ['VOD' as const] : []), ...(series.value.unread ? ['SERIES' as const] : [])],
      })
    },

    async health(base, credentials) {
      const account = await within(HEALTH_TIMEOUT, ask(
        base, credentials, {}, (body) => readAccount(JSON.parse(body), now()), HEALTH_TIMEOUT,
      ))
      if (!account) return { state: 'unreachable' }
      if (!account.ok) return healthOf(account.failure)
      const { value } = account
      if (!value?.isAccepted) return { state: 'rejected' }
      if (value.isDisabled) return { state: 'disabled' }
      if (value.isExpired) return { state: 'expired', at: value.expiresAt }
      return { state: 'ok', expiresAt: value.expiresAt, active: value.activeConnections, max: value.maxConnections }
    },

    guide: (base, credentials, streamId, full) => ask(
      base,
      credentials,
      { action: full ? 'get_simple_data_table' : 'get_short_epg', stream_id: streamId },
      (body) => readGuide(JSON.parse(body)),
    ),
    series: (base, credentials, id) =>
      ask(base, credentials, { action: 'get_series_info', series_id: id }, (body) => readSeriesDetails(JSON.parse(body))),
    film: (base, credentials, id) =>
      ask(base, credentials, { action: 'get_vod_info', vod_id: id }, (body) => readFilmDetails(JSON.parse(body), base)),
  }
}

function refusalOf(status: number): Failure | null {
  if (status >= 200 && status <= 299) return null
  if (status === 401 || status === 403) return 'unauthorised'
  if (status === 404) return 'not-found'
  return BLOCKED.has(status) ? 'blocked' : { status }
}

function healthOf(failure: Failure): AccountHealth | null {
  if (typeof failure === 'object') return { state: 'error', status: failure.status }
  switch (failure) {
    case 'blocked': return { state: 'blocked' }
    case 'unauthorised': return { state: 'rejected' }
    case 'not-found': return { state: 'error', status: 404 }
    case 'offline': return { state: 'offline' }
    case 'timeout': case 'unreachable': case 'cut-off': return { state: 'unreachable' }
    default: return null
  }
}

/** Waiting for a turn counts too: somebody is looking at a black screen meanwhile. */
function within<T>(millis: number, promise: Promise<T>): Promise<T | null> {
  return new Promise((resolve) => {
    const timer = setTimeout(() => resolve(null), millis)
    void promise.then((value) => {
      clearTimeout(timer)
      resolve(value)
    })
  })
}
