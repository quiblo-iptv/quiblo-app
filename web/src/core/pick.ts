/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { CatalogueStore } from './catalogue'
import type { FeedStore } from './feeds'
import type { CachedPickDeck, PickAnswer, PickCard, PickFrom, PickReason, Picks } from './library'
import type { MetadataStore } from './metadata'
import type { Channel, MediaKind } from './model'
import type { Context, ProfileStore } from './profileData'
import type { Suggestions } from './suggestions'
import { anyOf, isSameTitle, keyOf, mayBe, type TitleKey } from './titles/key'
import { breathe } from './work'

/**
 * Pick for me: something to watch, one title at a time (FEAT-055). Ported from `PickRepository.kt`.
 *
 * Deals the cards and remembers what was said to them. Which card is on top, and what three yeses lead to, is the
 * screen's.
 *
 * Nothing that has been answered for is ever dealt: watched, marked as seen, or turned down for good. Nor anything out
 * of a category or a writing system the viewer has hidden, because this is the app proposing something.
 *
 * On the device and nowhere else, and not for long. The answers and dealt decks are held in memory for one evening:
 * a film somebody was too tired for on Monday belongs back in the deck on Friday.
 */
const HAND = 30
/** How many cards one watched title may put in a hand. More than in a row: each is looked at alone. */
const PER_SEED = 8
const EVENING = 12 * 60 * 60_000
const MIN_METADATA_FOR_GENRES = 20

const STANDARD_GENRES = [
  'Action', 'Adventure', 'Animation', 'Anime', 'Comedy', 'Crime', 'Documentary', 'Drama', 'Family', 'Fantasy',
  'History', 'Horror', 'Kids', 'Music', 'Mystery', 'Romance', 'Sci-Fi', 'Thriller', 'War', 'Western',
] as const

const GENRE_KEYWORDS: Readonly<Record<string, readonly string[]>> = {
  Comedy: ['Comedy', 'Comedies'],
  Documentary: ['Documentary', 'Documentaries'],
  Kids: ['Kids', 'Children'],
  Music: ['Music', 'Musical', 'Musicals'],
  'Sci-Fi': ['Sci-Fi', 'Sci Fi', 'Scifi', 'Science Fiction'],
  Thriller: ['Thriller', 'Thrillers'],
}

const GENRE_REGEXES = new Map<string, RegExp>(
  STANDARD_GENRES.map((genre) => {
    const words = (GENRE_KEYWORDS[genre] ?? [genre]).map((w) => w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|')
    return [genre, new RegExp(`(?:^|[^\\p{L}\\p{N}])(?:${words})(?:$|[^\\p{L}\\p{N}])`, 'iu')]
  }),
)

function normalizeMetadataGenre(raw: string): readonly string[] {
  switch (raw) {
    case 'Science Fiction': return ['Sci-Fi']
    case 'Action & Adventure': return ['Action', 'Adventure']
    case 'Sci-Fi & Fantasy': return ['Sci-Fi', 'Fantasy']
    case 'War & Politics': return ['War']
    case 'TV Movie': return []
    default: return [raw]
  }
}

function matchesGenreKeyword(groupTitle: string, genre: string): boolean {
  if (!groupTitle.trim()) return false
  const regex = GENRE_REGEXES.get(genre)
    ?? new RegExp(`(?:^|[^\\p{L}\\p{N}])${genre.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}(?:$|[^\\p{L}\\p{N}])`, 'iu')
  return regex.test(groupTitle)
}

type Pile = 'liked' | 'popular' | 'other'
/** Two of every three are what they may like. */
const ORDER: readonly Pile[] = ['liked', 'liked', 'popular', 'liked', 'liked', 'other']

interface Parts {
  readonly profile: ProfileStore
  readonly catalogue: CatalogueStore
  readonly suggestions: Suggestions
  readonly feeds: FeedStore
  readonly metadata: MetadataStore
  readonly activeSource: () => number | null
}

export function createPicks(
  { events, now }: Context, { profile, catalogue, suggestions, feeds, metadata, activeSource }: Parts,
): Picks {
  // One viewer, one playlist, films or series: what the answers and cached decks are about.
  const answers = new Map<string, readonly PickAnswer[]>()
  const decks = new Map<string, { readonly deck: CachedPickDeck; readonly at: number }>()
  const table = (kind: MediaKind) => `${profile.id}/${activeSource()}/${kind}`
  const deckKey = (kind: MediaKind, from: PickFrom) =>
    `${table(kind)}/${from.deck === 'GENRE' ? `GENRE:${from.genre}` : from.deck}`
  const tonight = (kind: MediaKind) => (answers.get(table(kind)) ?? []).filter((it) => now() - it.at < EVENING)
  const clearDecksFor = (kind: MediaKind) => {
    const prefix = `${table(kind)}/`
    for (const key of [...decks.keys()]) {
      if (key.startsWith(prefix)) decks.delete(key)
    }
  }
  const say = (kind: MediaKind, all: readonly PickAnswer[]) => {
    answers.set(table(kind), all)
    events.emit('picks')
  }

  function channelMatchesGenre(channel: Channel, kind: 'VOD' | 'SERIES', genre: string): boolean {
    const meta = metadata.cached(channel.name, kind)
    if (meta && meta.genres.some((raw) => normalizeMetadataGenre(raw).includes(genre))) return true
    return matchesGenreKeyword(channel.group, genre)
  }

  /**
   * Quiblo's own deck: mostly what this viewer may like, with two other things let in. What people are watching,
   * because it is the one recommendation that does not come from them. And a title that has nothing to do with either,
   * said to be so, because a deck of nothing but more of the same is the suggestions row again.
   *
   * Somebody this app has learnt nothing about yet gets what is popular, and after that, or without it, the whole
   * catalogue shuffled. Each card says which of these it is.
   */
  async function suggested(kind: 'VOD' | 'SERIES', isOpen: (title: TitleKey) => boolean, except: readonly TitleKey[]) {
    const shelves = new Set(catalogue.catalogue.categories(kind).map((it) => it.title))
    const popular = (await feeds.popular(kind)).filter((it) => shelves.has(it.group) && isOpen(keyOf(it)))
    await breathe()
    const liked = suggestions.suggest({ kind, perSeed: PER_SEED, except })
    if (!liked.length && !popular.length) return null
    const named = new Set([...liked.map((it) => it.channel.id), ...popular.map((it) => it.id)])
    const others = shuffled(catalogue.shown(kind), (it) => !named.has(it.id) && isOpen(keyOf(it)))
    const piles: Readonly<Record<Pile, PickCard[]>> = {
      liked: liked.map(({ channel, becauseOf }) => ({ channel, reason: { why: 'BECAUSE_OF', title: becauseOf } })),
      popular: popular.map((channel) => ({ channel, reason: { why: 'POPULAR' } })),
      other: first(HAND, others).map((channel) => ({ channel, reason: { why: 'DIFFERENT' } })),
    }
    const hand = createHand()
    // Ends with the last suggestion and the last popular title. The others are for among them: a run of nothing else
    // is the catalogue shuffled, and the next hand says so.
    while (!hand.isFull() && (piles.liked.length || piles.popular.length)) {
      for (const pile of ORDER) {
        const card = piles[pile].shift()
        if (card) hand.add(card)
      }
    }
    return hand.cards
  }

  return {
    genres(kind) {
      if (kind === 'LIVE' || activeSource() === null) return []
      const counts = new Map<string, number>()
      const described = metadata.described().filter((it) => it.kind === kind)
      for (const entry of described) {
        for (const raw of entry.metadata.genres) {
          for (const genre of normalizeMetadataGenre(raw.trim())) {
            if (genre) counts.set(genre, (counts.get(genre) ?? 0) + 1)
          }
        }
      }
      const detected = new Set<string>()
      if (described.length < MIN_METADATA_FOR_GENRES) {
        for (const category of catalogue.catalogue.categories(kind)) {
          if (category.itemCount <= 0) continue
          for (const genre of STANDARD_GENRES) {
            if (!counts.has(genre) && matchesGenreKeyword(category.title, genre)) detected.add(genre)
          }
        }
      }
      const byCount = [...counts.entries()]
        .sort((a, b) => (b[1] - a[1]) || a[0].localeCompare(b[0]))
        .map(([genre]) => genre)
      return [...byCount, ...[...detected].sort()]
    },
    cachedDeck(kind, from) {
      const key = deckKey(kind, from)
      const entry = decks.get(key)
      if (!entry) return null
      if (now() - entry.at >= EVENING) {
        decks.delete(key)
        return null
      }
      return entry.deck
    },
    rememberDeck(kind, from, cards, isOver) {
      decks.set(deckKey(kind, from), { deck: { cards, isOver }, at: now() })
    },
    async deal(kind, from, except) {
      if (kind === 'LIVE' || activeSource() === null) return []
      // Every one of these goes through the whole catalogue, and the screen has just been opened.
      await breathe()
      const dealt = except.map((it) => keyOf(it.channel))
      const [isSettled, isDealt] = [suggestions.settled(), anyOf(dealt)]
      const isOpen = (title: TitleKey) => !isSettled(title) && !isDealt(title)
      if (from.deck === 'QUIBLO') {
        const own = await suggested(kind, isOpen, dealt)
        if (own) return own
      }
      const reason: PickReason = from.deck === 'GENRE' ? { why: 'FROM_GENRE', genre: from.genre } : { why: 'AT_RANDOM' }
      const pile = catalogue.catalogue.browse(kind, null)
      const hand = createHand()
      for (const channel of shuffled(pile, (it) => isOpen(keyOf(it)) && (from.deck !== 'GENRE' || channelMatchesGenre(it, kind, from.genre)))) {
        hand.add({ channel, reason })
        if (hand.isFull()) break
      }
      return hand.cards
    },
    answers: tonight,
    wanted(kind) {
      const isDismissed = suggestions.dismissed()
      return tonight(kind).flatMap(({ card, isWanted }) => (isWanted && !isDismissed(keyOf(card.channel)) ? [card] : []))
    },
    answer: (card, isWanted) =>
      say(card.channel.kind, [...tonight(card.channel.kind), { card, isWanted, at: now() }]),
    takeBack(kind) {
      const said = tonight(kind)
      const last = said[said.length - 1]
      if (last) say(kind, said.slice(0, -1))
      return last?.card ?? null
    },
    forgetRefusals(kind) {
      clearDecksFor(kind)
      say(kind, tonight(kind).filter((it) => it.isWanted))
    },
    startOver(kind) {
      clearDecksFor(kind)
      say(kind, [])
    },
    open(held) {
      const isDismissed = suggestions.dismissed()
      return held.filter(({ channel }) => !isDismissed(keyOf(channel)) &&
        !tonight(channel.kind).some((it) => isSameTitle(keyOf(it.card.channel), keyOf(channel))))
    },
  }
}

/** What has been dealt of one hand. One card a title, whatever number of copies the provider lists. */
function createHand() {
  const dealt: TitleKey[] = []
  const hand: PickCard[] = []
  return {
    cards: hand as readonly PickCard[],
    isFull: () => hand.length >= HAND,
    add(card: PickCard) {
      const title = keyOf(card.channel)
      if (hand.length >= HAND || dealt.some((it) => mayBe(it, title))) return
      dealt.push(title)
      hand.push(card)
    },
  }
}

function first<T>(count: number, from: Iterable<T>): T[] {
  const taken: T[] = []
  for (const it of from) {
    taken.push(it)
    if (taken.length === count) break
  }
  return taken
}

/** [items] in an order nobody chose, and no more of it worked out than is read: a hand is thirty out of all of them. */
function* shuffled(items: readonly Channel[], isIn: (channel: Channel) => boolean): Generator<Channel> {
  const pile = items.slice()
  for (let last = pile.length - 1; last >= 0; last--) {
    const at = Math.floor(Math.random() * (last + 1))
    const channel = pile[at] as Channel
    pile[at] = pile[last] as Channel
    if (isIn(channel)) yield channel
  }
}
