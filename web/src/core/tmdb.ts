/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Fetch } from './failure'
import { type Json, objectOrNull, objects, text } from './json'
import type { TitleMetadata } from './model'
import { cleanedForSearch } from './titles/identity'
import { releaseYearIn } from './titles/year'
import { createPace, inStableOrder, type Pace } from './work'

/** Asks The Movie Database, with the viewer's own key. Ported from `TmdbClient.kt` and `TmdbDto.kt`. */
export type TmdbKind = 'VOD' | 'SERIES'

/**
 * A refusal is not an answer about the title, and the two must never be mixed: what is remembered as "no such
 * film" is not asked again for a fortnight.
 */
export type TmdbAnswer =
  | { readonly state: 'found'; readonly metadata: TitleMetadata; readonly isPartial: boolean }
  | { readonly state: 'no-match' }
  | { readonly state: 'refused'; readonly reason: Refusal }

export type Refusal = 'rate-limited' | 'key-rejected' | 'unavailable'

export interface PopularTitle {
  readonly rank: number
  readonly title: string
  readonly year: number | null
  readonly posterUrl: string | null
}

export interface Tmdb {
  /** Search alone: a poster, a score and genres for one request. */
  summary(key: string, title: string, kind: TmdbKind, year: number | null): Promise<TmdbAnswer>
  /** Search and then the title's own page, for the cast and the certificate. */
  lookup(key: string, title: string, kind: TmdbKind, year: number | null): Promise<TmdbAnswer>
  popular(key: string, kind: TmdbKind): Promise<readonly PopularTitle[] | Refusal>
  validate(key: string): Promise<'accepted' | 'rejected' | 'unreachable'>
}

const BASE = 'https://api.themoviedb.org/3'
const IMAGES = 'https://image.tmdb.org/t/p'
const POSTER = `${IMAGES}/w780`
const BACKDROP = `${IMAGES}/original`
const TIMEOUT = 30_000

const PATHS = {
  VOD: { path: 'movie', year: 'year', append: 'credits,release_dates' },
  SERIES: { path: 'tv', year: 'first_air_date_year', append: 'credits,content_ratings' },
} as const

const NO_MATCH: TmdbAnswer = { state: 'no-match' }

export function createTmdb(fetch: Fetch, pace: Pace = createPace(125, 16)): Tmdb {
  const genres = new Map<TmdbKind, Promise<ReadonlyMap<number, string>>>()

  async function ask(key: string, path: string, query: Readonly<Record<string, string>> = {}): Promise<Json | Refusal> {
    await pace.take()
    try {
      // The long key is a token and goes in a header. The short one is a parameter.
      const isToken = key.split('.').length === 3
      const search = Object.entries(isToken ? query : { api_key: key, ...query })
        .map(([name, value]) => `${name}=${encodeURIComponent(value)}`).join('&')
      const response = await fetch({
        url: `${BASE}${path}${search && `?${search}`}`,
        headers: isToken ? { Authorization: `Bearer ${key}` } : undefined,
        timeoutMs: TIMEOUT,
      })
      if (response.status === 429) {
        pace.spend()
        return 'rate-limited'
      }
      if (response.status === 401 || response.status === 403) return 'key-rejected'
      if (response.status !== 200) return 'unavailable'
      return objectOrNull(JSON.parse(await response.text())) ?? 'unavailable'
    } catch {
      return 'unavailable'
    }
  }

  async function search(key: string, title: string, kind: TmdbKind, year: number | null): Promise<Json | TmdbAnswer> {
    const query = cleanedForSearch(title)
    if (!query) return NO_MATCH
    const { path, year: parameter } = PATHS[kind]
    const answer = await ask(key, `/search/${path}`, {
      query,
      include_adult: 'false',
      ...(year === null ? {} : { [parameter]: String(year) }),
    })
    if (typeof answer === 'string') return { state: 'refused', reason: answer }
    return objects(answer.results)[0] ?? NO_MATCH
  }

  /** Asked for once. An empty list is not remembered, or one bad answer would cost every film its genre. */
  function genreNames(key: string, kind: TmdbKind): Promise<ReadonlyMap<number, string>> {
    const held = genres.get(kind)
    if (held) return held
    const asked = ask(key, `/genre/${PATHS[kind].path}/list`).then((answer) => {
      const names = new Map<number, string>()
      for (const genre of typeof answer === 'string' ? [] : objects(answer.genres)) {
        const name = text(genre.name)
        if (typeof genre.id === 'number' && name) names.set(genre.id, name)
      }
      if (!names.size) genres.delete(kind)
      return names
    })
    genres.set(kind, asked)
    return asked
  }

  return {
    async summary(key, title, kind, year) {
      const hit = await search(key, title, kind, year)
      if (isAnswer(hit)) return hit
      const ids = Array.isArray(hit.genre_ids) ? hit.genre_ids : []
      const names = ids.length ? await genreNames(key, kind) : new Map<number, string>()
      return {
        state: 'found',
        isPartial: true,
        metadata: {
          ...common(hit, kind),
          genres: ids.flatMap((id: unknown) => names.get(id as number) ?? []),
          releaseYear: releaseYearIn(text(hit.release_date)) ?? releaseYearIn(text(hit.first_air_date)),
        },
      }
    },

    async lookup(key, title, kind, year) {
      const hit = await search(key, title, kind, year)
      if (isAnswer(hit)) return hit
      if (typeof hit.id !== 'number') return NO_MATCH
      const { path, append } = PATHS[kind]
      const details = await ask(key, `/${path}/${hit.id}`, { append_to_response: append })
      if (typeof details === 'string') return { state: 'refused', reason: details }
      return { state: 'found', isPartial: false, metadata: kind === 'VOD' ? film(details) : series(details) }
    },

    async popular(key, kind) {
      const answer = await ask(key, `/${PATHS[kind].path}/popular`)
      if (typeof answer === 'string') return answer
      return objects(answer.results).flatMap((entry, index) => {
        const title = text(entry.title) ?? text(entry.name)
        if (typeof entry.id !== 'number' || !title) return []
        return [{
          rank: index + 1,
          title,
          year: releaseYearIn(text(entry.release_date)) ?? releaseYearIn(text(entry.first_air_date)),
          posterUrl: picture(POSTER, entry.poster_path),
        }]
      })
    },

    async validate(key) {
      const answer = await ask(key, '/configuration')
      if (typeof answer !== 'string') return 'accepted'
      return answer === 'key-rejected' ? 'rejected' : 'unreachable'
    },
  }
}

function isAnswer(hit: Json | TmdbAnswer): hit is TmdbAnswer {
  return 'state' in hit
}

function common(entry: Json, kind: TmdbKind): TitleMetadata {
  return {
    overview: text(entry.overview),
    genres: objects(entry.genres).flatMap((genre) => text(genre.name) ?? []),
    ageRating: null,
    // Zero is how the service writes "nobody has voted", and no film is that bad.
    rating: positive(entry.vote_average),
    author: null,
    authorLabel: kind === 'VOD' ? 'DIRECTOR' : 'CREATOR',
    topCast: [],
    posterUrl: picture(POSTER, entry.poster_path),
    backdropUrl: picture(BACKDROP, entry.backdrop_path),
    releaseYear: null,
    runtimeMinutes: null,
    originalLanguage: text(entry.original_language),
    popularity: positive(entry.popularity),
  }
}

function film(details: Json): TitleMetadata {
  const credits = objectOrNull(details.credits)
  return {
    ...common(details, 'VOD'),
    ageRating: certificate(details),
    author: text(objects(credits?.crew).find((member) => member.job === 'Director')?.name),
    topCast: leads(credits),
    releaseYear: releaseYearIn(text(details.release_date)),
    runtimeMinutes: positive(details.runtime),
  }
}

function series(details: Json): TitleMetadata {
  const ratings = objects(objectOrNull(details.content_ratings)?.results)
  const rated = ratings.find((entry) => entry.iso_3166_1 === 'US') ?? ratings.find((entry) => text(entry.rating))
  return {
    ...common(details, 'SERIES'),
    ageRating: text(rated?.rating),
    author: objects(details.created_by).map((creator) => text(creator.name)).find(Boolean) ?? null,
    topCast: leads(objectOrNull(details.credits)),
    releaseYear: releaseYearIn(text(details.first_air_date)),
  }
}

/** The American certificate, or the first country's that has one. */
function certificate(details: Json): string | null {
  const countries = objects(objectOrNull(details.release_dates)?.results)
  const given = (country: Json | undefined) =>
    objects(country?.release_dates).map((release) => text(release.certification)).find(Boolean) ?? null
  return given(countries.find((country) => country.iso_3166_1 === 'US') ?? countries.find(given))
}

const LEADS = 5

function leads(credits: Json | null): string[] {
  const order = (member: Json) => (typeof member.order === 'number' ? member.order : Infinity)
  return inStableOrder(objects(credits?.cast), (a, b) => (order(a) === order(b) ? 0 : order(a) - order(b)))
    .flatMap((member) => text(member.name) ?? [])
    .slice(0, LEADS)
}

function positive(value: unknown): number | null {
  return typeof value === 'number' && value > 0 ? value : null
}

function picture(base: string, path: unknown): string | null {
  const name = text(path)
  return name && base + name
}
