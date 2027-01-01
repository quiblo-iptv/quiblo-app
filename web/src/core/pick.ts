/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { CatalogueStore } from './catalogue'
import type { FeedStore } from './feeds'
import type { PickAnswer, PickCard, PickReason, Picks } from './library'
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
 * On the device and nowhere else, and not for long. The answers are held in memory for one evening: a film somebody was
 * too tired for on Monday belongs back in the deck on Friday.
 */
const HAND = 30
/** How many cards one watched title may put in a hand. More than in a row: each is looked at alone. */
const PER_SEED = 8
const EVENING = 12 * 60 * 60_000

type Pile = 'liked' | 'popular' | 'other'
/** Two of every three are what they may like. */
const ORDER: readonly Pile[] = ['liked', 'liked', 'popular', 'liked', 'liked', 'other']

interface Parts {
  readonly profile: ProfileStore
  readonly catalogue: CatalogueStore
  readonly suggestions: Suggestions
  readonly feeds: FeedStore
  readonly activeSource: () => number | null
}

export function createPicks(
  { events, now }: Context, { profile, catalogue, suggestions, feeds, activeSource }: Parts,
): Picks {
  // One viewer, one playlist, films or series: what the answers are about.
  const answers = new Map<string, readonly PickAnswer[]>()
  const table = (kind: MediaKind) => `${profile.id}/${activeSource()}/${kind}`
  const tonight = (kind: MediaKind) => (answers.get(table(kind)) ?? []).filter((it) => now() - it.at < EVENING)
  const say = (kind: MediaKind, all: readonly PickAnswer[]) => {
    answers.set(table(kind), all)
    events.emit('picks')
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
      const reason: PickReason = from.deck === 'CATEGORY' ? { why: 'FROM_CATEGORY', title: from.title } : { why: 'AT_RANDOM' }
      const pile = catalogue.catalogue.browse(kind, from.deck === 'CATEGORY' ? from.title : null)
      const hand = createHand()
      for (const channel of shuffled(pile, (it) => isOpen(keyOf(it)))) {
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
    forgetRefusals: (kind) => say(kind, tonight(kind).filter((it) => it.isWanted)),
    startOver: (kind) => say(kind, []),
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
