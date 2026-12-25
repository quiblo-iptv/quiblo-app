/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { MediaKind, Opinion, TitleMetadata, WatchOrigin } from './model'

/**
 * What to watch next, out of what the provider has. Ported from `Recommender.kt`, which argues for every number here.
 *
 * On this device alone: nobody is told what somebody watches. It picks up to five titles that were liked, and for
 * each of them up to four that are like it, and it can always say because of which.
 */
export interface Facts {
  readonly genres: readonly string[]
  readonly keywords: ReadonlySet<string>
  readonly language: string | null
  readonly releaseYear: number | null
  readonly runtimeMinutes: number | null
  readonly rating: number | null
  readonly popularity: number | null
}

export const NO_FACTS: Facts = {
  genres: [], keywords: new Set(), language: null, releaseYear: null, runtimeMinutes: null, rating: null, popularity: null,
}

export interface Watched {
  /** The title's identity, as [Candidate.title]. */
  readonly title: string
  readonly kind: MediaKind
  readonly facts: Facts
  readonly fraction: number
  readonly watchedAt: number
  readonly plays: number
  readonly hour: number
  readonly origin: WatchOrigin
  readonly isFavourite: boolean
  readonly opinion: Opinion
}

export interface Candidate {
  readonly id: number
  readonly title: string
  readonly kind: MediaKind
  readonly facts: Facts
}

export interface Suggestion {
  readonly id: number
  readonly becauseOf: string
}

const SEEDS = 5
const PER_SEED = 4
const LIMIT = 20
const ENOUGH_TITLES = 5
const ENOUGH_LIKED = 3
const LIKED = 0.6
const SATURATION = 0.5
const DAY = 24 * 60 * 60_000
const HALF_LIFE_DAYS = 30
const WEIGHTS = {
  genre: 0.32, keyword: 0.22, form: 0.16, language: 0.11, year: 0.07, runtime: 0.05, popularity: 0.04, quality: 0.03,
}

export function suggest(
  watched: readonly Watched[], candidates: readonly Candidate[], now: number, hour: number, limit = LIMIT,
): Suggestion[] {
  if (!hasLearnedEnough(watched)) return []
  const seeds = watched
    .filter((it) => it.opinion !== 'DOWN' && it.facts.genres.length)
    .map((title, order) => ({ title, order, weight: weightOf(title, now, hour) }))
    .sort((a, b) => b.weight - a.weight || a.order - b.order)
    .slice(0, SEEDS)
  if (!seeds.length) return []

  // One that was seen or refused is no suggestion, and of a film that is listed three times one is enough.
  const seen = new Set(watched.map((it) => it.title))
  const offered = new Set<string>()
  const open = candidates
    .filter((it) => !seen.has(it.title) && !offered.has(it.kind + it.title) && offered.add(it.kind + it.title))
    .map((it) => ({ ...it, genres: lowered(it.facts.genres), isTaken: false }))
  const rarity = rarityOf(open)
  // How alike two titles are does not change from round to round. How tired of a genre we are does.
  const likeness = seeds.map((seed) => open.map((it) => seed.weight * affinity(seed.title, it, rarity)))

  const chosen: Suggestion[] = []
  const fatigue = new Map<string, number>()
  for (let round = 0; round < PER_SEED; round++) {
    seeds.forEach((seed, index) => {
      if (chosen.length >= limit) return
      let best: (typeof open)[number] | undefined
      let bestScore = 0
      open.forEach((it, at) => {
        if (it.isTaken) return
        const score = (likeness[index]?.[at] ?? 0) * freshness(it.genres, fatigue)
        if (score > bestScore || (score === bestScore && best && it.id < best.id)) {
          best = it
          bestScore = score
        }
      })
      if (!best) return
      best.isTaken = true
      chosen.push({ id: best.id, becauseOf: seed.title.title })
      for (const genre of best.genres) fatigue.set(genre, (fatigue.get(genre) ?? 1) * SATURATION)
    })
  }
  return chosen
}

/** Below this it would be guessing, and an empty row says so better. */
function hasLearnedEnough(watched: readonly Watched[]): boolean {
  const titles = new Map<string, Watched>()
  for (const it of watched) if (!titles.has(it.title)) titles.set(it.title, it)
  const liked = [...titles.values()].filter((it) => it.fraction >= LIKED || it.isFavourite || it.opinion === 'UP')
  return titles.size >= ENOUGH_TITLES && liked.length >= ENOUGH_LIKED
}

function weightOf(it: Watched, now: number, hour: number): number {
  const recency = SATURATION ** (Math.max(0, now - it.watchedAt) / DAY / HALF_LIFE_DAYS)
  const repeat = 1 + 0.6 * Math.log(Math.max(1, it.plays))
  const found = it.origin === 'SEARCH' ? 1.4 : it.origin === 'FAVOURITE' ? 1.2 : 1
  const said = it.opinion === 'UP' ? 1.6 : it.isFavourite ? 1.3 : 1
  const apart = Math.abs(it.hour - hour)
  const timeOfDay = Math.min(apart, 24 - apart) <= 3 ? 1.15 : 1
  return clamp(it.fraction, 0.1, 1) * recency * repeat * found * said * timeOfDay
}

function affinity(seed: Watched, candidate: Candidate & { readonly genres: readonly string[] }, rarity: ReadonlyMap<string, number>): number {
  const mine = seed.facts
  const theirs = candidate.facts
  const genres = lowered(mine.genres)
  const shared = candidate.genres.filter((genre) => genres.includes(genre)).length
  let words = 0
  mine.keywords.forEach((word) => { if (theirs.keywords.has(word)) words += rarity.get(word) ?? 0 })
  const log = (value: number | null) => (value === null ? null : Math.log(value + 1))
  return WEIGHTS.genre * (shared && shared / Math.sqrt(candidate.genres.length)) +
    WEIGHTS.keyword * Math.min(words / 12, 1) +
    WEIGHTS.form * (formOf(seed.kind, mine) === formOf(candidate.kind, theirs) ? 1 : 0) +
    WEIGHTS.language * (mine.language !== null && mine.language === theirs.language ? 1 : 0) +
    WEIGHTS.year * closeness(mine.releaseYear, theirs.releaseYear, 20) +
    WEIGHTS.runtime * closeness(mine.runtimeMinutes, theirs.runtimeMinutes, 60) +
    WEIGHTS.popularity * closeness(log(mine.popularity), log(theirs.popularity), 4) +
    WEIGHTS.quality * clamp((theirs.rating ?? 0) / 10, 0, 1)
}

function formOf(kind: MediaKind, { genres, language }: Facts): string {
  const names = lowered(genres)
  if (names.some((genre) => genre === 'talk' || genre === 'news' || genre === 'reality')) return 'talk show'
  return names.includes('animation') && language === 'ja' ? 'anime' : kind
}

function freshness(genres: readonly string[], fatigue: ReadonlyMap<string, number>): number {
  if (!genres.length) return 1
  return genres.reduce((sum, genre) => sum + (fatigue.get(genre) ?? 1), 0) / genres.length
}

/** A word that is in every plot says nothing about any. */
function rarityOf(candidates: readonly Candidate[]): ReadonlyMap<string, number> {
  const counts = new Map<string, number>()
  for (const { facts } of candidates) facts.keywords.forEach((word) => counts.set(word, (counts.get(word) ?? 0) + 1))
  return new Map([...counts].map(([word, count]) => [word, Math.log(candidates.length / count)]))
}

function closeness(mine: number | null, theirs: number | null, span: number): number {
  return mine === null || theirs === null ? 0 : clamp(1 - Math.abs(mine - theirs) / span, 0, 1)
}

function clamp(value: number, low: number, high: number): number {
  return Math.min(high, Math.max(low, value))
}

function lowered(names: readonly string[]): string[] {
  return names.map((name) => name.toLowerCase())
}

export function factsOf(metadata: TitleMetadata, year: number | null): Facts {
  const { genres, overview, originalLanguage, releaseYear, runtimeMinutes, rating, popularity } = metadata
  return {
    genres, rating, popularity, runtimeMinutes,
    keywords: keywordsOf(overview),
    language: originalLanguage?.trim() ? originalLanguage : null,
    releaseYear: releaseYear ?? year,
  }
}

const SEPARATORS = /[\s.,;:!?"()[\]{}\-—/\\…]+/
const STOP_WORDS: ReadonlySet<string> = new Set((
  'about after again against their there these those which while with from into over under between before being ' +
  'been have has had that this they them then than when what will would could should must only also just more most ' +
  'some such very much many each every other another himself herself itself themselves story series film movie ' +
  'season episode episodes based life lives years year time world people young family friends back away down ' +
  'through where who whose him her his she find finds help helps make makes take takes come comes'
).split(' '))

export function keywordsOf(overview: string | null): ReadonlySet<string> {
  const words = (overview ?? '').toLowerCase().split(SEPARATORS)
    .map((word) => word.replace(/^['’]+|['’]+$/g, ''))
    .filter((word) => word.length >= 4 && !STOP_WORDS.has(word) && !/^\d+$/.test(word))
  return new Set(words.slice(0, 40))
}
