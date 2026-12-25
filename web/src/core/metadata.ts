/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { DescribedTitles } from './catalogue'
import type { MetadataRefresh, Secrets, Titles } from './library'
import type { MediaKind, TitleMetadata } from './model'
import type { Context } from './profileData'
import { SEPARATOR } from './shelf'
import { type TitleIdentity, titleIdentity } from './titles/identity'
import type { Tmdb, TmdbAnswer, TmdbKind } from './tmdb'
import { createQueue, remembered } from './work'

/**
 * What The Movie Database said, for a fortnight. Ported from `TitleMetadataRepository.kt`.
 *
 * "There is no such film" is an answer and is kept as one. A refusal is not, and leaves everything as it was: a
 * quarter of an hour without a connection must not cost a fortnight without posters.
 */
interface Held extends TitleIdentity {
  readonly kind: TmdbKind
  readonly at: number
  /** Null for a title the service does not know. */
  readonly metadata: TitleMetadata | null
  /** From the search alone, without the cast and the certificate. */
  readonly isPartial: boolean
}

interface Subject extends TitleIdentity {
  readonly id: string
  readonly name: string
  readonly kind: TmdbKind
}

const LIFETIME = 14 * 24 * 60 * 60_000
const EARLIEST_YEAR = 1888
const LATEST_YEAR = 2100
/** One title more rewrites one of these and not everything that is known. */
const SHARDS = 32
const SAVE_AFTER = 1_000
/** A grid of posters is answered one at a time, and is drawn again for a few at once. */
const TELL_AFTER = 400

export interface MetadataStore extends DescribedTitles,
  Pick<Titles, 'hasKey' | 'saveKey' | 'clearKey' | 'cached' | 'metadata' | 'refreshMetadata'> {
  open(): Promise<void>
  key(): string | null
  /** Good enough for a tile: one request where [metadata] takes two. */
  preview(title: string, kind: MediaKind): Promise<TitleMetadata | null>
  /** Everything there is an answer about, however old. */
  described(): readonly (TitleIdentity & { readonly kind: TmdbKind; readonly metadata: TitleMetadata })[]
}

export function createMetadata({ storage, events, now }: Context, secrets: Secrets, tmdb: Tmdb): MetadataStore {
  const held = new Map<string, Held>()
  const asking = new Map<string, Promise<TmdbAnswer>>()
  const queue = createQueue(4)
  let key: string | null = null
  let version = 0
  let loaded: Promise<void> = Promise.resolve()

  // --- Kept ----------------------------------------------------------------------------------------------------

  const unsaved = new Set<number>()
  let telling: ReturnType<typeof setTimeout> | null = null

  function put(subject: Subject, metadata: TitleMetadata | null, isPartial: boolean) {
    const { searchTitle, year, kind } = subject
    held.set(subject.id, { searchTitle, year, kind, at: now(), metadata, isPartial })
    version++
    if (!unsaved.size) setTimeout(() => void save(), SAVE_AFTER)
    unsaved.add(shardOf(subject.id))
    telling ??= setTimeout(() => {
      telling = null
      events.emit('titles')
    }, TELL_AFTER)
  }

  function save() {
    const shards = [...unsaved]
    unsaved.clear()
    return Promise.all(shards.map((shard) =>
      storage.set(`metadata/${shard}`, new Map([...held].filter(([id]) => shardOf(id) === shard)))))
  }

  async function load() {
    const names = await storage.keys('metadata/')
    for (const shard of await Promise.all(names.map((name) => storage.get<Map<string, Held>>(name)))) {
      // What was answered while this was being read is newer.
      shard?.forEach((it, id) => { if (!held.has(id)) held.set(id, it) })
    }
    version++
    if (names.length) events.emit('titles')
  }

  async function forget() {
    await loaded
    held.clear()
    unsaved.clear()
    version++
    await Promise.all((await storage.keys('metadata/')).map((name) => storage.remove(name)))
  }

  // --- Asked ---------------------------------------------------------------------------------------------------

  const subjects = new Map<string, Subject | null>()
  /** Null for a channel, and for a name that names nothing. */
  function subjectOf(title: string, kind: MediaKind): Subject | null {
    if (kind === 'LIVE') return null
    const memo = kind + SEPARATOR + title
    let subject = subjects.get(memo)
    if (subject === undefined) {
      const identity = titleIdentity(title)
      subject = identity.searchTitle
        ? { ...identity, kind, name: title, id: [kind, identity.searchTitle, identity.year ?? 0].join(SEPARATOR) }
        : null
      if (subjects.size > 5_000) subjects.clear()
      subjects.set(memo, subject)
    }
    return subject
  }

  const fresh = (subject: Subject) => {
    const answer = held.get(subject.id)
    return answer && now() - answer.at < LIFETIME ? answer : undefined
  }

  function ask(subject: Subject, isPartial: boolean): Promise<TmdbAnswer> {
    const id = subject.id + (isPartial ? '?' : '')
    const running = asking.get(subject.id) ?? asking.get(id)
    if (running) return running
    const asked = queue(async (): Promise<TmdbAnswer> => {
      const usedKey = key
      if (!usedKey) return { state: 'refused', reason: 'unavailable' }
      const answer = await (isPartial ? tmdb.summary : tmdb.lookup)(usedKey, subject.name, subject.kind, subject.year)
      // Asked with a key that has been taken out meanwhile, and what it brought went with it.
      if (usedKey === key && answer.state !== 'refused') {
        put(subject, answer.state === 'found' ? answer.metadata : null, answer.state === 'found' && answer.isPartial)
      }
      return answer
    }).then((answer) => {
      asking.delete(id)
      return answer
    })
    asking.set(id, asked)
    return asked
  }

  async function answered(title: string, kind: MediaKind, isPartial: boolean): Promise<TitleMetadata | null> {
    const subject = subjectOf(title, kind)
    if (!subject || !key) return null
    await loaded
    const known = fresh(subject)
    if (known && (!known.metadata || isPartial || !known.isPartial)) return known.metadata
    const answer = await ask(subject, isPartial)
    if (answer.state === 'found') return answer.metadata
    // The half that is known is better than nothing when the other half is refused.
    return answer.state === 'refused' ? known?.metadata ?? null : null
  }

  // --- For the search ------------------------------------------------------------------------------------------

  const known = remembered((_version: number) =>
    [...held.values()].filter((it): it is Held & { readonly metadata: TitleMetadata } => it.metadata !== null))
  const filters = remembered((titles: ReturnType<typeof known>) => {
    const genres = new Set(titles.flatMap((it) => it.metadata.genres))
    const years = new Set(titles.flatMap((it) => yearOf(it) ?? []))
    return {
      genres: [...genres].sort(),
      years: [...years].filter((year) => year >= EARLIEST_YEAR && year <= LATEST_YEAR).sort((a, b) => b - a),
    }
  })

  return {
    async open() {
      key = (await secrets.tmdbKey())?.trim() || null
      // Not waited for. A tile without its poster for a moment is better than a launch that takes longer.
      loaded = load()
    },
    key: () => key,
    get hasKey() {
      return key !== null
    },
    async saveKey(entered) {
      const cleaned = entered.trim()
      if (!cleaned) return 'rejected'
      const answer = await tmdb.validate(cleaned)
      if (answer !== 'accepted') return answer
      if (cleaned !== key) {
        key = cleaned
        await secrets.setTmdbKey(cleaned)
        await forget()
      }
      events.emit('titles', 'feeds')
      return answer
    },
    async clearKey() {
      key = null
      await secrets.setTmdbKey(null)
      await forget()
      events.emit('titles', 'feeds')
    },
    cached(title, kind) {
      const subject = subjectOf(title, kind)
      return (subject && fresh(subject)?.metadata) ?? null
    },
    metadata: (title, kind) => answered(title, kind, false),
    preview: (title, kind) => answered(title, kind, true),
    async refreshMetadata(title, kind): Promise<MetadataRefresh> {
      const subject = subjectOf(title, kind)
      if (!subject || !key) return 'no-match'
      await loaded
      const answer = await ask(subject, false)
      if (answer.state === 'refused') return answer.reason
      // Somebody is waiting for this one.
      events.emit('titles')
      return answer.state === 'found' ? 'updated' : 'no-match'
    },
    described: () => known(version),
    filters: () => (key ? filters(known(version)) : { genres: [], years: [] }),
    matching(kind, genre, year) {
      const wanted = genre?.toLowerCase()
      return known(version).filter((it) =>
        it.kind === kind &&
        (year === null || yearOf(it) === year) &&
        (!wanted || it.metadata.genres.some((name) => name.toLowerCase() === wanted)))
    },
  }
}

function yearOf(it: { readonly metadata: TitleMetadata; readonly year: number | null }): number | null {
  return it.metadata.releaseYear ?? it.year
}

function shardOf(id: string): number {
  let hash = 0
  for (let i = 0; i < id.length; i++) hash = (hash * 31 + id.charCodeAt(i)) | 0
  return (hash >>> 0) % SHARDS
}
