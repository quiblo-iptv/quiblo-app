// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Library, PickAnswer, PickCard, PickFrom, Picks } from '../../src/core/library'
import { Home } from '../../src/ui/home'
import { PickScreen } from '../../src/ui/pick'
import { listen } from '../../src/ui/remote'
import type { Held, Screen } from './fakes'
import { at, category, channel, choose, fakeLibrary, keys, layOutInOrder, show, source } from './fakes'

/** Pick for me (FEAT-055). */
beforeAll(layOutInOrder)
beforeEach(() => { vi.useFakeTimers() })
let screen: Screen
afterEach(async () => {
  await screen.close()
  vi.useRealTimers()
})

const card = (id: number, name: string, kind: 'VOD' | 'SERIES' = 'VOD'): PickCard =>
  ({ channel: channel(id, name, { kind }), reason: { why: 'AT_RANDOM' } })
const ALL = ['One', 'Two', 'Three', 'Four', 'Five'].map((name, i) => card(i + 1, name))
const SHELF = [6, 7].map((id) => ({ ...card(id, `Shelf ${id}`), reason: { why: 'FROM_CATEGORY', title: 'Drama' } as const }))
const held: Held = {
  sources: [source(1, 'Mine')],
  categories: { VOD: ['New', 'Old', 'Drama'].map((title) => category(title, { kind: 'VOD', displayTitle: `The ${title}` })) },
}

/** Keeps the answers, as the real one does, and deals what it is given once. */
function library(hands: (from: PickFrom) => readonly PickCard[] = () => ALL): Library & { asked: PickFrom[] } {
  let answers: readonly PickAnswer[] = []
  const asked: PickFrom[] = []
  const say = (next: readonly PickAnswer[]) => {
    answers = next
    // Any topic the screen hears will do to have it drawn again.
    void made.settings.set('seekSeconds', 10)
  }
  const isIn = (cards: readonly PickCard[], one: PickCard) => cards.some((it) => it.channel.id === one.channel.id)
  const picks: Picks = {
    deal: async (_, from, except) => {
      asked.push(from)
      return hands(from).filter((it) => !isIn(except, it))
    },
    answers: () => answers,
    wanted: () => answers.filter((it) => it.isWanted).map((it) => it.card),
    answer: (one, isWanted) => say([...answers, { card: one, isWanted, at: 0 }]),
    takeBack: () => {
      const last = answers[answers.length - 1]
      say(answers.slice(0, -1))
      return last?.card ?? null
    },
    forgetRefusals: () => say(answers.filter((it) => it.isWanted)),
    startOver: () => say([]),
    open: (cards) => cards.filter((it) => !isIn(answers.map((answer) => answer.card), it)),
  }
  const made = Object.assign(fakeLibrary({ picks }, held), { asked })
  return made
}

const open = async (made: Library = library(), of: 'VOD' | 'SERIES' = 'VOD') => {
  screen = await show(<PickScreen of={of} />, { library: made })
}
const pass = (millis: number) => act(async () => { await vi.advanceTimersByTimeAsync(millis) })
/** An answer, and the card's way off the screen. */
const say = async (...pressed: ('left' | 'right')[]) => {
  for (const key of pressed) {
    await keys(key)
    await pass(240)
  }
}
/** A key that goes down once and repeats, through the page's own listener. */
async function holdRight() {
  const stop = listen((event) => (event.key === 'ArrowRight' ? 'right' : null), () => {})
  for (let i = 0; i < 10; i++) {
    await act(async () => { document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', repeat: i > 0 })) })
    await pass(240)
  }
  stop()
}
const top = () => document.activeElement?.getAttribute('aria-label')
const words = () => screen.root.textContent ?? ''

describe('the cards', () => {
  it('have the remote at once, and the next one is there after each answer', async () => {
    await open()
    expect(top()).toBe('One')
    expect(words()).toContain('Drawn at random')
    await say('left')
    expect([top(), words().includes('0 of 3')]).toEqual(['Two', true])
    await say('right')
    expect([top(), words().includes('1 of 3')]).toEqual(['Three', true])
  })

  it('take one answer from a press, however long the key is held or often it is pressed meanwhile', async () => {
    await open()
    await keys('left', 'left', 'right')
    await pass(240)
    expect(top()).toBe('Two')
    await holdRight()
    expect(top()).toBe('Three')
  })

  it('come back with Down, and not when there is nothing to take back', async () => {
    await open()
    await keys('down')
    expect(top()).toBe('One')
    await say('left', 'right')
    await keys('down')
    expect(top()).toBe('Two')
    await keys('down')
    expect(top()).toBe('One')
  })

  it('are answered with a mouse on the words below them', async () => {
    await open()
    const hint = (text: string) => Array.from(screen.root.querySelectorAll<HTMLElement>('.pick-keys span')).find((it) => it.textContent?.includes(text))
    await act(async () => { hint('I’d watch it')?.click() })
    await pass(240)
    expect([top(), words().includes('1 of 3')]).toEqual(['Two', true])
  })

  it('give OK to the one on top, which is then tonight\'s', async () => {
    const made = library()
    made.history.resumePosition = () => 40
    await open(made)
    await keys('ok')
    expect([at(), words().includes('Tonight')]).toEqual(['Play', true])
    await keys('ok')
    expect(screen.navigation.push).toHaveBeenCalledWith({ kind: 'playing', request: { channel: ALL[0]?.channel, startAt: 40, origin: 'ROW' } })
    await keys('back')
    expect(top()).toBe('One')
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })

  it('open the page of a series, which has no one thing to play', async () => {
    const series = card(9, 'Harbour', 'SERIES')
    await open(library(() => [series]), 'SERIES')
    await keys('ok')
    expect(at()).toBe('See episodes')
    await keys('ok')
    expect(screen.navigation.push).toHaveBeenCalledWith({ kind: 'series', channel: series.channel, origin: 'ROW' })
  })
})

describe('what they are drawn from', () => {
  it('is Quiblo, chance, the first two categories, and the one that was chosen', async () => {
    const made = library((from) => (from.deck === 'CATEGORY' ? SHELF : ALL))
    await open(made)
    const chips = () => Array.from(screen.root.querySelectorAll('.pick-sources .chip')).map((it) => it.textContent)
    expect(chips()).toEqual(['Quiblo suggests', 'Anything', 'The New', 'The Old', 'All categories…'])
    await keys('up')
    expect(at()).toBe('Quiblo suggests')
    await choose('All categories…')
    expect(at()).toBe('The New')
    await choose('The Drama')
    // Not the card: whoever is choosing what to draw from is not done choosing because the cards have come.
    expect(at()).toBe('The Drama')
    expect(chips()).toContain('The Drama')
    expect(words()).toContain('From The Drama')
    expect(made.asked.map((it) => it.deck).filter((it, i, all) => it !== all[i - 1])).toEqual(['QUIBLO', 'CATEGORY'])
    await choose('Shelf 6')
    expect(words()).toContain('Tonight')
  })

  it('is left as it was when the list is closed', async () => {
    await open()
    await keys('up')
    await choose('All categories…')
    await keys('back')
    expect(at()).toBe('All categories…')
    expect(screen.navigation.pop).not.toHaveBeenCalled()
  })
})

describe('three yeses', () => {
  it('are one to choose, by hand or by Quiblo', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0.5)
    await open()
    await say('right', 'left', 'right', 'right')
    expect([at(), words().includes('Three you’d watch')]).toEqual(['Let Quiblo choose', true])
    await keys('ok')
    const lit = () => screen.root.querySelector('.pick-choice.lit')?.textContent
    expect(lit()).toBe('One')
    await pass(130)
    expect(lit()).toBe('Three')
    // Nothing else can be said while it goes round.
    await keys('ok')
    for (let i = 0; i < 6; i++) await pass(130)
    expect([lit(), words().includes('Tonight')]).toEqual(['Three', false])
    await pass(420 + 130)
    expect([words().includes('Tonight'), screen.root.querySelector('h1')?.textContent]).toEqual([true, 'Three'])
    vi.restoreAllMocks()
  })

  it('lose the last of them with Back, and all of them when it is started over', async () => {
    await open()
    await say('right', 'right', 'right')
    await keys('back')
    expect([top(), words().includes('2 of 3')]).toEqual(['Three', true])
    await say('right')
    await choose('Start over')
    expect([top(), words().includes('0 of 3')]).toEqual(['One', true])
  })
})

describe('the end of them', () => {
  it('offers what was turned down again', async () => {
    await open(library(() => ALL.slice(0, 2)))
    await say('left', 'left')
    expect([at(), words().includes('That’s all of them')]).toEqual(['Show them again', true])
    await keys('ok')
    expect(top()).toBe('One')
  })

  it('says so when everything in a category was answered for, and offers Quiblo\'s own', async () => {
    await open(library((from) => (from.deck === 'CATEGORY' ? [] : ALL)))
    await keys('up')
    await choose('The New')
    expect(words()).toContain('Nothing new here')
    await choose('Let Quiblo suggest')
    expect(top()).toBe('One')
  })
})

it('is on Home, for each kind there is any of', async () => {
  const film = channel(1, 'One', { logoUrl: 'http://example.invalid/one.jpg' })
  const made = fakeLibrary({
    catalogue: { isEmpty: (kind) => kind !== 'VOD', recentlyAdded: () => ({ items: [film], orderedByDate: true }) },
  }, held)
  screen = await show(<Home />, { library: made })
  expect(words()).toContain('Can’t decide?')
  expect(words()).not.toContain('Random series')
  expect(screen.root.querySelector('.fan img')?.getAttribute('src')).toBe(film.logoUrl)
  await act(async () => { screen.root.querySelector<HTMLElement>('.pick-tile')?.click() })
  expect(screen.navigation.push).toHaveBeenCalledWith({ kind: 'pick', of: 'VOD' })
})
