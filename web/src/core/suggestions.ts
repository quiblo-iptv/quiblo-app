/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { type CatalogueStore, KINDS } from './catalogue'
import { habitsOf, hourOf, type HistoryStore, type PlayedTitle, STRENGTH, titleKey } from './history'
import type { MetadataStore } from './metadata'
import { type Channel, type HistoryEntry, type MediaKind, type Opinion, UNGROUPED } from './model'
import type { HeldOpinion, ProfileStore, WatchEvent } from './profileData'
import { type Candidate, type Facts, factsOf, NO_FACTS, suggest, type Suggestion, type Watched } from './recommender'
import { anyOf, keyOf, type TitleKey, titleKeyOf } from './titles/key'
import type { WatchedStore } from './watched'
import { remembered } from './work'

/**
 * Everything one viewer has told the app about titles, put before the scorer. Ported from
 * `RecommendationRepository.kt`.
 *
 * What is difficult about a suggestion is in `recommender.ts`. This only reads: what was played, what was marked as
 * seen, what was starred, what was said with a thumb, and what there is.
 */
export interface Asked {
  readonly kind?: MediaKind
  readonly limit?: number
  readonly perSeed?: number
  /** Titles already put in front of them, for a deck that wants the ones after those. */
  readonly except?: readonly TitleKey[]
}

export interface Suggestions {
  /** What this viewer would probably like of the active source, best first. */
  suggest(asked?: Asked): readonly (Suggestion & { readonly channel: Channel })[]
  /** Whether a title has been answered for: played, seen, or turned down for good. */
  settled(): (title: TitleKey) => boolean
  /** The same for the two that are said on purpose. A tile has to leave its row as they are said. */
  dismissed(): (title: TitleKey) => boolean
  /** When each title was last played, by the name a suggestion gives as its cause. */
  lastPlayed(): ReadonlyMap<string, number>
}

interface Parts {
  readonly profile: ProfileStore
  readonly catalogue: CatalogueStore
  readonly history: HistoryStore
  readonly watched: WatchedStore
  readonly metadata: MetadataStore
  readonly activeSource: () => number | null
}

export function createSuggestions(
  now: () => number, { profile, catalogue, history, watched, metadata, activeSource }: Parts,
): Suggestions {
  const known = remembered(knownFacts)
  const habits = remembered((events: readonly WatchEvent[], source: number) => habitsOf(events, source))
  const refused = remembered((opinions: ReadonlyMap<string, HeldOpinion | Opinion>) =>
    [...opinions].flatMap(([name, held]) => {
      if (wordOf(held) !== 'DOWN') return []
      const kinds: readonly MediaKind[] = typeof held === 'string' ? ['VOD', 'SERIES'] : [held.kind]
      return kinds.map((kind): TitleKey => ({ kind, name, year: null }))
    }))
  const identified = remembered((titles: readonly PlayedTitle[]) =>
    titles.map((it) => ({ ...it, is: titleKeyOf(it.latest.kind, it.latest.title) })))
  const played = () => identified(history.played())
  /** Not what was starred: wanting to see something is the opposite of having answered for it. */
  const answered = (): readonly TitleKey[] =>
    [...played().map((it) => it.is), ...watched.all().map((it) => it.is), ...refused(profile.get('opinions'))]
  const dismissed = remembered((seen: ReturnType<WatchedStore['all']>, down: readonly TitleKey[]) =>
    anyOf([...seen.map((it) => it.is), ...down]))

  /**
   * All of it as evidence, each title once, by whoever knows the most of it.
   *
   * What was played says how much of it, how often, at what hour and from where. What was marked as seen says that it
   * was watched, and when. A star says it was wanted and a thumb that it was liked, whether or not the title was ever
   * opened here (BUG-145).
   */
  function seeds(source: number, facts: KnownFacts, shelves: ReadonlyMap<string, string | null>): Watched[] {
    const opinions = profile.get('opinions')
    const starred = profile.get('favourites').filter((it) => it.sourceId === source)
    const starredKeys = new Set(starred.map((it) => it.key))
    const told = new Set<string>()
    const all: Watched[] = []

    const tell = (is: TitleKey, rest: Pick<Watched, 'watchedAt'> & Partial<Watched>) => {
      const id = is.kind + is.name
      if (told.has(id)) return
      told.add(id)
      const held = opinions.get(is.name)
      const isOfKind = held === undefined || typeof held === 'string' || held.kind === is.kind
      all.push({
        title: is.name, kind: is.kind, year: is.year, facts: facts(is), shelf: shelves.get(id) ?? null,
        fraction: 1, plays: 1, hour: hourOf(rest.watchedAt), origin: 'ROW', isFavourite: false,
        opinion: isOfKind ? wordOf(held) : 'NONE', ...rest,
      })
    }

    for (const title of played()) tell(title.is, asPlayed(title, source, starredKeys))
    for (const it of watched.all()) tell(it.is, { watchedAt: it.at, isFavourite: starredKeys.has(it.key) })
    for (const { key, at } of starred) {
      const channel = catalogue.catalogue.find(source, key)
      // A starred channel says something true about somebody and nothing a film database can act on.
      if (channel && channel.kind !== 'LIVE') tell(keyOf(channel), { watchedAt: at, origin: 'FAVOURITE', isFavourite: true })
    }
    opinions.forEach((held, name) => {
      if (typeof held !== 'string') tell({ kind: held.kind, name, year: null }, { watchedAt: held.at })
    })
    return all
  }

  /**
   * A series by the whole of it (BUG-145): the furthest anybody got into one of its episodes is how much they watched
   * of it. Somebody thirty episodes in who has just opened the next is not somebody who watched three per cent.
   */
  function asPlayed({ latest, parts }: PlayedTitle, source: number, starred: ReadonlySet<string>) {
    const mark = watched.find(latest.sourceId, titleKey(latest), latest.kind, latest.title)
    const own = habits(profile.get('events'), source)
    const ways = [...parts.map((it) => it.key), titleKey(latest)].map((key) => own.get(key))
    return {
      fraction: mark ? 1 : Math.max(...parts.map(fractionOf)),
      watchedAt: Math.max(latest.watchedAt, mark?.at ?? 0),
      plays: Math.max(...parts.map((it) => own.get(it.key)?.plays ?? 1)),
      hour: own.get(latest.key)?.hour ?? hourOf(latest.watchedAt),
      origin: STRENGTH.find((origin) => ways.some((it) => it?.origin === origin)) ?? 'ROW' as const,
      isFavourite: starred.has(titleKey(latest)),
    }
  }

  return {
    suggest({ kind, limit, perSeed, except = [] } = {}) {
      const source = activeSource()
      const described = metadata.described()
      // Nobody has been told anything about any title, or about this viewer.
      if (source === null || !described.length) return []
      const facts = known(described)
      const shelves = new Map<string, string | null>()
      const byId = new Map<number, Channel>()
      const candidates: Candidate[] = []
      for (const each of KINDS) {
        for (const channel of each === 'LIVE' ? [] : catalogue.shown(each)) {
          const is = keyOf(channel)
          // A playlist that files nothing anywhere has one shelf, and being on it says nothing.
          const shelf = channel.group && channel.group !== UNGROUPED ? channel.group : null
          if (!shelves.has(each + is.name)) shelves.set(each + is.name, shelf)
          if (kind && kind !== each) continue
          byId.set(channel.id, channel)
          candidates.push({ id: channel.id, kind: each, title: is.name, year: is.year, facts: facts(is), shelf })
        }
      }
      const found = suggest(seeds(source, facts, shelves), candidates, now(), hourOf(now()), limit, {
        settled: [...answered(), ...except], ...(perSeed ? { perSeed } : {}),
      })
      return found.flatMap((it) => {
        const channel = byId.get(it.id)
        return channel ? [{ ...it, channel }] : []
      })
    },
    settled: () => anyOf(answered()),
    dismissed: () => dismissed(watched.all(), refused(profile.get('opinions'))),
    lastPlayed() {
      const last = new Map<string, number>()
      for (const { latest, is } of played()) last.set(is.name, Math.max(latest.watchedAt, last.get(is.name) ?? 0))
      return last
    },
  }
}

type KnownFacts = (title: TitleKey) => Facts

/**
 * What The Movie Database has said, by name and year (BUG-145). By name alone, of two films with one name the last one
 * read spoke for both.
 *
 * The year that is asked for first, then the answer filed under none, and never another year's, which is another
 * film's. A title that gives no year takes the first there is, because there is usually one.
 */
function knownFacts(described: ReturnType<MetadataStore['described']>): KnownFacts {
  type Row = (typeof described)[number]
  const byName = new Map<string, Row[]>()
  for (const row of described) {
    const held = byName.get(row.kind + row.searchTitle)
    if (held) held.push(row)
    else byName.set(row.kind + row.searchTitle, [row])
  }
  // Each plot is taken apart once, and only those of titles there are.
  const made = new Map<Row, Facts>()
  return ({ kind, name, year }) => {
    const rows = byName.get(kind + name)
    const row = rows && (rows.find((it) => it.year === year) ?? rows.find((it) => it.year === null) ??
      (year === null ? rows[0] : undefined))
    if (!row) return NO_FACTS
    let facts = made.get(row)
    if (!facts) made.set(row, facts = factsOf(row.metadata, row.year))
    return facts
  }
}

export function wordOf(held: HeldOpinion | Opinion | undefined): Opinion {
  return typeof held === 'string' ? held : held?.opinion ?? 'NONE'
}

/** A length nobody knows is a whole viewing: that it was opened is the one thing there is to go by. */
function fractionOf({ position, duration }: HistoryEntry): number {
  return duration > 0 ? Math.min(1, Math.max(0, position / duration)) : 1
}
