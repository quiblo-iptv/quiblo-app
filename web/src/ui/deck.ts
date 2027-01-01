/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useRef, useState } from 'preact/hooks'
import type { PickCard, PickFrom } from '../core/library'
import { useLibrary, useTopics } from './hooks'
import type { PickKind } from './navigation'

/** What Pick for me has on the table: `PickViewModel.kt`. */
export interface Deck {
  readonly kind: PickKind
  readonly from: PickFrom
  readonly genres: readonly string[]
  /** What can be drawn from without opening the whole list. */
  readonly shortcuts: readonly PickFrom[]
  /** What is still to be answered, the top card first. */
  readonly cards: readonly PickCard[]
  /** What was said yes to, in the order it was said. Never more than three. */
  readonly wanted: readonly PickCard[]
  /** Whether anything was turned down tonight, which is what "show them again" would show. */
  readonly hasRefusals: boolean
  /** There is nothing on the table because the cards are still being dealt. */
  readonly isDealing: boolean
  /** The one that was chosen, once one is. */
  readonly tonight: PickCard | null
  show(kind: PickKind): void
  drawFrom(from: PickFrom): void
  answer(card: PickCard, isWanted: boolean): void
  undo(): void
  choose(card: PickCard | null): void
  showAgain(): void
  startOver(): void
}

export const PICKS_WANTED = 3
/** Another hand is dealt when fewer than this are left: a large catalogue takes a moment to read. */
const IN_HAND = 8
/** The top three genres available for this kind. */
const SHORTCUTS = 3
export const QUIBLO: PickFrom = { deck: 'QUIBLO' }
const ANYTHING: PickFrom = { deck: 'ANYTHING' }

export const isSameDeck = (a: PickFrom, b: PickFrom) =>
  a.deck === b.deck && (a.deck !== 'GENRE' || b.deck !== 'GENRE' || a.genre === b.genre)

/** What was asked for. One that is made anew is the same question, dealt again. */
interface Game { readonly kind: PickKind; readonly from: PickFrom }
interface Pile { readonly of: Game; readonly cards: readonly PickCard[]; readonly isOver: boolean }

export function useDeck(opened: PickKind): Deck {
  const { picks } = useLibrary()
  useTopics('picks', 'watched', 'titles', 'catalogue', 'categories', 'settings', 'profiles')
  const [game, setGame] = useState<Game>({ kind: opened, from: QUIBLO })
  const [dealt, setDealt] = useState<Pile>(() => {
    const cached = picks.cachedDeck(opened, QUIBLO)
    return { of: game, cards: cached?.cards ?? [], isOver: cached?.isOver ?? false }
  })
  const [tonight, setTonight] = useState<PickCard | null>(null)
  const { kind, from } = game
  const cachedForGame = dealt.of === game ? null : picks.cachedDeck(kind, from)
  const pile: Pile = dealt.of === game
    ? dealt
    : { of: game, cards: cachedForGame?.cards ?? [], isOver: cachedForGame?.isOver ?? false }
  const cards = picks.open(pile.cards)
  const answers = picks.answers(kind)
  const wanted = picks.wanted(kind).slice(0, PICKS_WANTED)

  // One deal answers every answer given while it was being dealt, so there is only ever one.
  const dealing = useRef<Game | null>(null)
  useEffect(() => {
    if (pile.isOver || cards.length >= IN_HAND || dealing.current === game) return
    dealing.current = game
    const lay = (more: readonly PickCard[]) => {
      if (dealing.current !== game) return
      dealing.current = null
      setDealt((held) => {
        const base = held.of === game ? held.cards : (picks.cachedDeck(kind, from)?.cards ?? [])
        const nextCards = [...base, ...more]
        const nextOver = !more.length
        picks.rememberDeck(kind, from, nextCards, nextOver)
        return { of: game, cards: nextCards, isOver: nextOver }
      })
    }
    picks.deal(kind, from, [...pile.cards, ...answers.map((it) => it.card)]).then(lay, () => lay([]))
  })

  const again = () => {
    setTonight(null)
    setGame({ kind, from })
  }
  const genres = picks.genres(kind)
  const shortcuts: PickFrom[] = [QUIBLO, ANYTHING]
  for (const genre of genres.slice(0, SHORTCUTS)) shortcuts.push({ deck: 'GENRE', genre })
  // The one chosen out of the list joins them, or nothing on the screen would say where the cards come from.
  if (!shortcuts.some((it) => isSameDeck(it, from))) shortcuts.push(from)
  return {
    kind, from, genres, shortcuts, cards, wanted, tonight,
    hasRefusals: answers.some((it) => !it.isWanted),
    isDealing: !cards.length && !pile.isOver,
    // The other kind, from the beginning: a genre of films is reset when switching kinds.
    show: (other) => {
      setTonight(null)
      setGame({ kind: other, from: QUIBLO })
    },
    drawFrom: (next) => { if (!isSameDeck(next, from)) setGame({ kind, from: next }) },
    answer: (card, isWanted) => picks.answer(card, isWanted),
    // Back on top whatever it was drawn from. From three yeses it is the third, which makes this the way back.
    undo: () => {
      const taken = picks.takeBack(kind)
      if (taken) {
        const nextCards = [taken, ...pile.cards.filter((it) => it.channel.key !== taken.channel.key)]
        picks.rememberDeck(kind, from, nextCards, pile.isOver)
        setDealt({ ...pile, cards: nextCards })
      }
    },
    choose: setTonight,
    showAgain: () => {
      picks.forgetRefusals(kind)
      again()
    },
    startOver: () => {
      picks.startOver(kind)
      again()
    },
  }
}
