/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { entriesOf, firstText, type Json, objectOrNull, text, truth, whole } from '../json'
import type { Listing } from '../listing'
import { type Episode, type FilmDetails, type SeriesDetails, type SubtitleFile, UNGROUPED } from '../model'
import { languageCodeOf } from '../subtitles'
import { releaseYearIn } from '../titles/year'
import { inStableOrder, mapSlowly } from '../work'
import { decodedGuideText } from './guideText'
import { episodeLocator, filmLocator, liveLocator } from './url'

/** Panels' answers as the app's own things. Ported from `XtreamDto.kt` and the mapping in `XtreamSource.kt`. */
const SECOND = 1000

export interface Account {
  readonly isAccepted: boolean
  readonly isDisabled: boolean
  readonly isExpired: boolean
  readonly expiresAt: number | null
  readonly activeConnections: number | null
  readonly maxConnections: number | null
  /** Lower case (BUG-043), or null when the panel does not say. */
  readonly liveFormats: readonly string[] | null
}

/** Null when the answer has no account in it, which is how some panels say that the password is wrong. */
export function readAccount(answer: unknown, now: number): Account | null {
  const user = objectOrNull(objectOrNull(answer)?.user_info)
  if (!user) return null
  const status = text(user.status)?.toLowerCase()
  const expiresAt = instant(user.exp_date)
  const formats = user.allowed_output_formats
  return {
    isAccepted: truth(user.auth) !== false,
    isDisabled: status === 'banned' || status === 'disabled',
    isExpired: status === 'expired' || (expiresAt !== null && expiresAt < now),
    expiresAt,
    activeConnections: whole(user.active_cons),
    maxConnections: whole(user.max_connections),
    liveFormats: Array.isArray(formats)
      ? formats.flatMap((format) => text(format)?.toLowerCase() ?? [])
      : null,
  }
}

export interface Shelf {
  readonly title: string
  readonly index: number
}

export function readShelves(categories: readonly unknown[]): ReadonlyMap<string | null, Shelf> {
  const shelves = new Map<string | null, Shelf>()
  categories.forEach((entry, index) => {
    const category = objectOrNull(entry)
    const id = text(category?.category_id)
    if (!shelves.has(id)) shelves.set(id, { title: text(category?.category_name) ?? UNGROUPED, index })
  })
  return shelves
}

export interface Batch {
  readonly listings: readonly Listing[]
  readonly skipped: number
}

export type ReadEntry = (entry: Json) => Omit<Listing, 'group' | 'categoryIndex'> | null

export async function readBatch(
  entries: readonly unknown[],
  shelves: ReadonlyMap<string | null, Shelf>,
  read: ReadEntry,
): Promise<Batch> {
  const listings = (await mapSlowly(entries, (entry) => {
    const object = objectOrNull(entry)
    const listing = object && read(object)
    if (!listing) return null
    const shelf = shelves.get(text(object.category_id))
    return { ...listing, group: shelf?.title ?? UNGROUPED, categoryIndex: shelf?.index ?? null }
  })).filter((listing): listing is Listing => listing !== null)
  return { listings, skipped: entries.length - listings.length }
}

export const readChannel: ReadEntry = (entry) => {
  const id = text(entry.stream_id)
  const name = text(entry.name)
  if (!id || !name) return null
  return {
    kind: 'LIVE',
    name,
    streamUrl: liveLocator(id),
    tvgId: text(entry.epg_channel_id) ?? `xtream-live-${id}`,
    logoUrl: text(entry.stream_icon),
    providerStreamId: id,
    addedAt: null,
  }
}

export const readFilm: ReadEntry = (entry) => {
  const id = text(entry.stream_id)
  const name = text(entry.name)
  if (!id || !name) return null
  return {
    kind: 'VOD',
    name,
    streamUrl: filmLocator(id, text(entry.container_extension)),
    tvgId: `xtream-vod-${id}`,
    logoUrl: text(entry.stream_icon),
    providerStreamId: id,
    addedAt: instant(entry.added),
  }
}

export const readSeries: ReadEntry = (entry) => {
  const id = firstText(entry.series_id, entry.id, entry.stream_id)
  const name = firstText(entry.name, entry.title)
  if (!id || !name) return null
  return {
    kind: 'SERIES',
    name,
    // A series has nothing of its own to play.
    streamUrl: '',
    tvgId: `xtream-series-${id}`,
    logoUrl: firstText(entry.cover, entry.stream_icon),
    providerStreamId: id,
    addedAt: instant(whole(entry.added) ?? entry.last_modified),
  }
}

/** A panel counts in seconds, and writes zero for never. */
function instant(value: unknown): number | null {
  const seconds = whole(value)
  return seconds !== null && seconds > 0 ? seconds * SECOND : null
}

export function readSeriesDetails(answer: unknown): SeriesDetails {
  const root = objectOrNull(answer)
  const info = objectOrNull(root?.info)
  const bySeason = readEpisodes(root?.episodes)
  const names = new Map<number, string | null>()
  for (const entry of entriesOf(root?.seasons)) {
    const season = objectOrNull(entry)
    const number = whole(season?.season_number)
    if (number !== null && !names.has(number)) names.set(number, text(season?.name))
  }
  // Seasons the panel has episodes of and does not list come after the ones it does.
  for (const number of [...bySeason.keys()].sort((a, b) => a - b)) if (!names.has(number)) names.set(number, null)
  return {
    title: text(info?.name) ?? '',
    overview: text(info?.plot),
    coverUrl: text(info?.cover),
    releaseYear: releaseYearIn(firstText(info?.releaseDate, info?.release_date)),
    seasons: [...names].map(([number, name]) => ({
      number,
      name: name ?? `Season ${number}`,
      episodes: inStableOrder(bySeason.get(number) ?? [], (a, b) => a.number - b.number),
    })),
  }
}

/** By season number: an object of lists, one flat list, or a list of lists, as the panel likes (BUG-077). */
function readEpisodes(value: unknown): ReadonlyMap<number, Episode[]> {
  const seasons = new Map<number, Episode[]>()
  const add = (entry: unknown, season: number | null, fallback: number) => {
    const object = objectOrNull(entry)
    if (!object) return
    const number = season ?? whole(object.season) ?? fallback
    const held = seasons.get(number) ?? []
    seasons.set(number, held)
    const episode = readEpisode(object, number, held.length + 1)
    if (episode) held.push(episode)
  }
  if (Array.isArray(value)) {
    value.forEach((entry: unknown, index) => {
      if (Array.isArray(entry)) for (const episode of entry) add(episode, null, index + 1)
      else add(entry, null, 1)
    })
  } else {
    const object = objectOrNull(value) ?? {}
    for (const key of Object.keys(object)) {
      const season = /^[+-]?\d+$/.test(key) ? Number(key) : 1
      for (const episode of entriesOf(object[key])) add(episode, season, season)
    }
  }
  return seasons
}

function readEpisode(entry: Json, season: number, position: number): Episode | null {
  const id = text(entry.id)
  if (!id) return null
  const info = objectOrNull(entry.info)
  const number = whole(entry.episode_num) ?? position
  const seconds = whole(info?.duration_secs) ?? clockSeconds(text(info?.duration))
  return {
    id,
    title: text(entry.title) ?? `Episode ${number}`,
    season,
    number,
    streamUrl: episodeLocator(id, text(entry.container_extension)),
    imageUrl: text(info?.movie_image),
    durationSeconds: seconds !== null && seconds > 0 ? seconds : null,
  }
}

/** `01:02:03` or `02:03`. */
function clockSeconds(value: string | null): number | null {
  if (!value || !/^\d+(:\d+){1,2}$/.test(value)) return null
  return value.split(':').reduce((total, part) => total * 60 + Number(part), 0)
}

export function readFilmDetails(answer: unknown, base: string): FilmDetails {
  const root = objectOrNull(answer)
  // An empty list is how a panel written in PHP says that it has nothing (BUG-077).
  const info = objectOrNull(root?.info)
  return {
    title: text(objectOrNull(root?.movie_data)?.name) ?? '',
    overview: firstText(info?.plot, info?.description),
    coverUrl: firstText(info?.cover_big, info?.movie_image),
    releaseDate: firstText(info?.releasedate, info?.release_date),
    genre: text(info?.genre),
    rating: text(info?.rating),
    cast: firstText(info?.cast, info?.actors),
    director: text(info?.director),
    durationSeconds: whole(info?.duration_secs),
    subtitles: Array.isArray(info?.subtitles) ? info.subtitles.flatMap((entry) => readSubtitle(entry, base) ?? []) : [],
  }
}

function readSubtitle(entry: unknown, base: string): SubtitleFile | null {
  if (typeof entry === 'string') {
    const url = entry.trim()
    // Some panels list the languages and not the files. A name with neither in it is no address.
    return /[/.]/.test(url) ? { url: absolute(url, base), label: null, language: null } : null
  }
  const object = objectOrNull(entry)
  const url = firstText(object?.url, object?.link, object?.file, object?.src, object?.path)
  if (!object || !url) return null
  const language = firstText(object.language, object.lang, object.iso639)
  return {
    url: absolute(url, base),
    label: firstText(object.label, object.title, object.name),
    language: language && languageCodeOf(language),
  }
}

function absolute(url: string, base: string): string {
  return /^https?:\/\//i.test(url) ? url : `${base}/${url.replace(/^\/+/, '')}`
}

export interface Broadcast {
  readonly title: string
  readonly description: string | null
  readonly start: number
  readonly end: number
}

export function readGuide(answer: unknown): Broadcast[] {
  const listings = objectOrNull(answer)?.epg_listings
  return (Array.isArray(listings) ? listings : []).flatMap((entry: unknown) => {
    const listing = objectOrNull(entry)
    const start = whole(listing?.start_timestamp)
    const end = whole(listing?.stop_timestamp)
    const title = readable(listing?.title)
    if (start === null || end === null || end <= start || !title) return []
    return [{ title, description: readable(listing?.description), start: start * SECOND, end: end * SECOND }]
  })
}

function readable(value: unknown): string | null {
  const source = text(value)
  const decoded = source && decodedGuideText(source)
  return decoded?.trim() ? decoded : null
}
