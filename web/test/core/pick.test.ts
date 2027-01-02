/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { PickCard, PickFrom } from '../../src/core/library'
import type { MediaKind } from '../../src/core/model'
import { listed, named, namesOf, NOW, settled, watching, type World } from './world'

/** Pick for me (FEAT-055). Ported from `PickRepositoryTest.kt`. */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers() })

const ANYTHING: PickFrom = { deck: 'ANYTHING' }
const QUIBLO: PickFrom = { deck: 'QUIBLO' }
const deal = ({ library }: World, from: PickFrom, except: readonly PickCard[] = [], kind: MediaKind = 'VOD') =>
  settled(library.picks.deal(kind, from, except))
const cardNames = (cards: readonly PickCard[]) => namesOf(cards.map((it) => it.channel))
const cardOf = ({ library }: World, name: string): PickCard => ({ channel: named(library, name), reason: { why: 'AT_RANDOM' } })

describe('a deck', () => {
  it('holds films when films were asked for, and never one that was answered for', async () => {
    const made = await watching({ ...listed('VOD', ['Alpha', 'Bravo', 'Charlie', 'Echo']), ...listed('SERIES', ['Delta']) })
    await made.library.seen.toggle(named(made.library, 'Bravo'))
    await made.library.titles.setOpinion('Echo', 'VOD', 'DOWN')
    expect(cardNames(await deal(made, ANYTHING)).sort()).toEqual(['Alpha', 'Charlie'])
    const left = await deal(made, ANYTHING, [cardOf(made, 'Alpha')])
    expect(left).toEqual([{ channel: named(made.library, 'Charlie'), reason: { why: 'AT_RANDOM' } }])
    expect(cardNames(await deal(made, ANYTHING, [], 'SERIES'))).toEqual(['Delta'])
  })

  it('can be one genre, and says so', async () => {
    const made = await watching(listed('VOD', [{ name: 'Alpha', shelf: 'EN | Drama Films' }, { name: 'Bravo', shelf: 'UK - Comedy' }]))
    expect(made.library.picks.genres('VOD')).toEqual(['Comedy', 'Drama'])
    const from: PickFrom = { deck: 'GENRE', genre: 'Comedy' }
    expect(await deal(made, from)).toEqual([{ channel: named(made.library, 'Bravo'), reason: { why: 'FROM_GENRE', genre: 'Comedy' } }])
    await made.library.catalogue.hideCategory('VOD', 'UK - Comedy', true)
    expect(await deal(made, from)).toEqual([])
  })

  it('has one card for one film in three qualities', async () => {
    const made = await watching(listed('VOD', ['Alpha (2020)', 'Alpha (2020) 4K', 'Alpha 1080p']))
    expect(await deal(made, ANYTHING)).toHaveLength(1)
  })

  it('is thirty at most, in an order nobody chose', async () => {
    const made = await watching(listed('VOD', Array.from({ length: 200 }, (_, i) => `Film number ${i}`)))
    const one = cardNames(await deal(made, ANYTHING))
    expect([one.length, new Set(one).size]).toEqual([30, 30])
    expect(cardNames(await deal(made, ANYTHING))).not.toEqual(one)
  })

  it('passes over what cannot be read, however much of it there is', async () => {
    const made = await watching(listed('VOD', [...Array.from({ length: 300 }, (_, i) => `فيلم ${i}`), 'Alpha', 'Bravo']))
    await made.library.settings.set('hiddenScripts', ['Arabic'])
    expect(cardNames(await deal(made, ANYTHING)).sort()).toEqual(['Alpha', 'Bravo'])
  })
})

describe('a deck of Quiblo\'s own', () => {
  const SEEN = Array.from({ length: 5 }, (_, i) => `Seen ${i}`)
  const LIKE = Array.from({ length: 8 }, (_, i) => `Like ${i}`)
  const REST = Array.from({ length: 40 }, (_, i) => `Rest ${i}`)

  /** A database that describes the seen and the alike, and a ranking of [popular]. */
  async function known(popular: readonly string[]) {
    const made = await watching(listed('VOD', [...SEEN, ...LIKE, ...REST.map((name) => ({ name, shelf: 'Rest' }))]))
    const described = [...SEEN, ...LIKE]
    made.tmdb = (path, url) => {
      if (path === '/configuration') return '{}'
      if (path.startsWith('/search')) {
        const index = described.indexOf(url.searchParams.get('query') ?? '')
        return JSON.stringify({ results: index < 0 ? [] : [{ id: index + 1 }] })
      }
      if (path.includes('/popular') || path.includes('/trending')) {
        return JSON.stringify({ results: popular.map((title, index) => ({ id: 100 + index, title, name: title })) })
      }
      return JSON.stringify({ genres: [{ name: 'Drama' }] })
    }
    await settled(made.library.titles.saveKey('key'))
    for (const name of described) await settled(made.library.titles.metadata(name, 'VOD'))
    return made
  }
  const learn = async ({ library }: World) => { for (const name of SEEN) await library.seen.toggle(named(library, name)) }

  it('leads with what they may like, and lets in what is popular and one that is neither', async () => {
    const made = await known(['Rest 1', 'Rest 2'])
    await learn(made)
    const cards = await deal(made, QUIBLO)
    expect(cards.slice(0, 6).map((it) => it.reason.why)).toEqual(['BECAUSE_OF', 'BECAUSE_OF', 'POPULAR', 'BECAUSE_OF', 'BECAUSE_OF', 'DIFFERENT'])
    expect(cardNames(cards)[2]).toBe('Rest 1')
    const liked = cards.filter((it) => it.reason.why === 'BECAUSE_OF')
    expect(cardNames(liked).sort()).toEqual(LIKE)
    expect(new Set(cardNames(cards)).size).toBe(cards.length)
    // The next hand has none of them in it, and when nothing is left to suggest it says it was drawn blind.
    const next = await deal(made, QUIBLO, cards)
    expect(cardNames(next).filter((name) => cardNames(cards).includes(name))).toEqual([])
    expect(new Set(next.map((it) => it.reason.why))).toEqual(new Set(['AT_RANDOM']))
  })

  it('is what is popular for somebody nothing is known about, but not what they have seen or put away', async () => {
    const made = await known(['Rest 1', 'Like 1'])
    const popular = async () => cardNames((await deal(made, QUIBLO)).filter((it) => it.reason.why === 'POPULAR'))
    expect(await popular()).toEqual(['Rest 1', 'Like 1'])
    await made.library.seen.toggle(named(made.library, 'Like 1'))
    expect(await popular()).toEqual(['Rest 1'])
    await made.library.catalogue.hideCategory('VOD', 'Rest', true)
    expect(await popular()).toEqual([])
  })

  it('is drawn blind when there is nothing to go by, and says so', async () => {
    const made = await watching(listed('VOD', ['Alpha', 'Bravo']))
    expect((await deal(made, QUIBLO)).map((it) => it.reason.why)).toEqual(['AT_RANDOM', 'AT_RANDOM'])
  })
})

describe('an answer', () => {
  it('is kept in order, taken back from the end, and let back in', async () => {
    const made = await watching({ ...listed('VOD', ['Alpha', 'Bravo', 'Charlie']), ...listed('SERIES', ['Delta']) })
    const { picks } = made.library
    const [alpha, bravo, charlie] = ['Alpha', 'Bravo', 'Charlie'].map((name) => cardOf(made, name)) as [PickCard, PickCard, PickCard]
    const said = () => picks.answers('VOD').map((it) => [it.card.channel.name, it.isWanted])
    const heard = vi.fn()
    made.library.on(['picks'], heard)
    picks.answer(alpha, true)
    picks.answer(bravo, false)
    picks.answer(charlie, false)
    await Promise.resolve()
    expect(heard).toHaveBeenCalled()
    expect(picks.open([alpha, bravo, charlie])).toEqual([])
    expect(picks.takeBack('VOD')).toEqual(charlie)
    expect(said()).toEqual([['Alpha', true], ['Bravo', false]])
    expect(picks.open([alpha, bravo, charlie])).toEqual([charlie])
    expect(picks.answers('SERIES')).toEqual([])
    picks.forgetRefusals('VOD')
    expect(said()).toEqual([['Alpha', true]])
    expect(picks.wanted('VOD')).toEqual([alpha])
    picks.startOver('VOD')
    expect([said(), picks.takeBack('VOD')]).toEqual([[], null])
    // Marked on its own page while it lay on the table.
    await made.library.seen.toggle(alpha.channel)
    expect(picks.open([alpha, bravo])).toEqual([bravo])
    picks.answer(alpha, true)
    picks.answer(bravo, true)
    expect(picks.wanted('VOD')).toEqual([bravo])
  })

  it('is this viewer\'s and this evening\'s, and nothing is written down', async () => {
    const made = await watching(listed('VOD', ['Alpha']))
    const { library } = made
    const keys = await made.storage.keys('')
    library.picks.answer(cardOf(made, 'Alpha'), false)
    expect(await made.storage.keys('')).toEqual(keys)
    const other = await library.profiles.add('Other', null)
    await library.profiles.select(other?.id ?? 0)
    expect(library.picks.answers('VOD')).toEqual([])
    await library.profiles.select(1)
    expect(library.picks.answers('VOD')).toHaveLength(1)
    vi.setSystemTime(NOW + 13 * 60 * 60_000)
    expect(library.picks.answers('VOD')).toEqual([])
  })
})
