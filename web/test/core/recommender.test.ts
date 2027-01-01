/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { type Asking, type Candidate, type Facts, keywordsOf, NO_FACTS, suggest, type Suggestion, type Watched } from '../../src/core/recommender'

/** Ported from `RecommenderTest.kt`. */
const NOW = 1_780_000_000_000
const WEEK = 7 * 24 * 60 * 60_000
const EVENING = 21
const MORNING = 8

const facts = (genres: readonly string[], rest: Partial<Facts> = {}): Facts => ({ ...NO_FACTS, genres, ...rest })
const ANIME = facts(['Animation', 'Action & Adventure'], { language: 'ja' })
const COMEDY = facts(['Comedy'])
const HORROR = facts(['Horror'])

const watched = (title: string, about: Facts, rest: Partial<Watched> = {}): Watched => ({
  title, facts: about, kind: 'SERIES', year: null, shelf: null, fraction: 1, watchedAt: NOW - WEEK, plays: 1, hour: EVENING, origin: 'ROW',
  isFavourite: false, opinion: 'NONE', ...rest,
})
const candidate = (id: number, title: string, about: Facts, rest: Partial<Candidate> = {}): Candidate =>
  ({ id, title, facts: about, kind: 'SERIES', year: null, shelf: null, ...rest })
const idsOf = (row: readonly Suggestion[]) => row.map((it) => it.id)
const learnt = (count: number, about: Facts = ANIME) =>
  Array.from({ length: count }, (_, i) => watched(`learned ${i + 1}`, about, { watchedAt: NOW - 4 * WEEK }))
const learned = (...more: Watched[]) => [...more, ...learnt(5)]
const ask = (seen: readonly Watched[], from: readonly Candidate[], hour = 0, asking: Asking = {}) =>
  suggest(seen, from, NOW, hour, undefined, asking)
const many = (count: number, about: Facts) => Array.from({ length: count }, (_, i) => candidate(i + 1, `candidate ${i + 1}`, about))

describe('a suggestion', () => {
  it('is not made before there is something to go by', () => {
    expect(ask([watched('one piece', ANIME)], [candidate(1, 'naruto', ANIME)])).toEqual([])
    const browsed = Array.from({ length: 20 }, (_, i) => watched(`title ${i}`, facts(['Drama']), { fraction: 0.1 }))
    expect(ask(browsed, [candidate(1, 'another', facts(['Drama']))])).toEqual([])
  })

  it.each([['starred', { isFavourite: true }], ['liked', { opinion: 'UP' as const }]])(
    'is made for somebody who has only %s things', (_, said) => {
      const seen = [1, 2, 3, 4, 5].map((i) => watched(`title ${i}`, ANIME, { fraction: 0.1, ...said }))
      expect(ask(seen, [candidate(1, 'naruto', ANIME)])).toHaveLength(1)
    },
  )

  it('is alike in more than a genre', () => {
    const korean = facts(['Drama'], { language: 'ko' })
    expect(ask(learned(watched('squid game', korean)), [
      candidate(1, 'an american drama', facts(['Drama'], { language: 'en' })), candidate(2, 'another', korean),
    ])[0]?.id).toBe(2)
    expect(ask(learned(watched('a drama', facts(['Drama']))), [
      candidate(1, 'a chat show', facts(['Talk', 'Drama'])), candidate(2, 'another drama', facts(['Drama'])),
    ])[0]?.id).toBe(2)
    expect(ask(learned(watched('one piece', ANIME)), [
      candidate(1, 'the boys', facts(['Action & Adventure'], { language: 'en' })), candidate(2, 'naruto', ANIME),
    ])[0]?.id).toBe(2)
  })

  it('follows a rare word in the story', () => {
    const story = (...words: string[]) => facts(['Adventure'], { keywords: new Set(words) })
    const noise = Array.from({ length: 21 }, (_, i) => candidate(50 + i, `noise ${i}`, story('journey')))
    expect(ask(learned(watched('one piece', story('pirate', 'crew', 'treasure'))), [
      candidate(1, 'generic quest', story('journey')), candidate(2, 'black sails', story('pirate', 'crew', 'navy')), ...noise,
    ])[0]?.id).toBe(2)
  })

  const either = [candidate(1, 'a horror', HORROR), candidate(2, 'a comedy', COMEDY)]
  it.each<[string, Partial<Watched>, Partial<Watched>]>([
    ['was watched five times', { plays: 5 }, {}],
    ['was searched for', { origin: 'SEARCH' }, {}],
    ['was watched last week and not last year', {}, { watchedAt: NOW - 52 * WEEK }],
  ])('comes first for what %s', (_, comedy, horror) => {
    // Few enough that the older one is among the titles that propose anything at all.
    const row = ask([watched('one', COMEDY, comedy), watched('other', HORROR, horror), ...learnt(3)], either)
    expect(row.map((it) => it.id)).toEqual([2, 1])
  })

  it('depends on the time of day', () => {
    const seen = learned(watched('at night', COMEDY, { hour: EVENING }), watched('at breakfast', HORROR, { hour: MORNING }))
    expect(ask(seen, either, EVENING)[0]?.id).toBe(2)
    expect(ask(seen, either, MORNING)[0]?.id).toBe(1)
  })

  it('is never what was seen or refused, nor made because of it', () => {
    const row = ask(
      learned(watched('naruto', ANIME, { fraction: 0.2, opinion: 'DOWN' })),
      [candidate(1, 'naruto', ANIME), candidate(2, 'bleach', ANIME), candidate(3, 'learned 1', ANIME)],
    )
    expect(row.map((it) => it.id)).toEqual([2])
    expect(row[0]?.becauseOf).toMatch(/^learned/)
  })

  it('is one of at most four for one title', () => {
    const row = ask(learned(), many(40, ANIME))
    const causes = row.map((it) => it.becauseOf)
    expect(row).toHaveLength(20)
    expect(new Set(causes).size).toBe(5)
    for (const cause of causes) expect(causes.filter((it) => it === cause)).toHaveLength(4)
    expect(ask(learned(), many(40, ANIME))).toEqual(row)
  })

  it('leaves room for another genre', () => {
    // Both of them things this viewer watches: a genre nobody has shown an interest in is not variety.
    const row = ask(learned(watched('a thriller', facts(['Thriller', 'Comedy']))), [...many(10, facts(['Thriller'])), candidate(99, 'a comedy', COMEDY)])
    expect(row.map((it) => it.id)).toContain(99)
  })

  it('is one copy of a title, and a film is not a copy of a series', () => {
    const row = ask(learned(), [candidate(1, 'a', ANIME), candidate(2, 'a', ANIME), candidate(3, 'a', ANIME, { kind: 'VOD' })])
    expect(row.map((it) => it.id).sort()).toEqual([1, 3])
  })

  it('is nothing that nobody knows anything about', () => {
    expect(ask(learned(), [candidate(1, 'undescribed', NO_FACTS)])).toEqual([])
  })

  it('knows a genre on television by the name it has in a cinema (BUG-145)', () => {
    const space = facts(['Science Fiction'], { language: 'en' })
    expect(idsOf(ask(learnt(5, space), [
      candidate(1, 'a soap', facts(['Soap'], { language: 'en' })),
      candidate(2, 'a space series', facts(['Sci-Fi & Fantasy'], { language: 'en' })),
    ]))).toEqual([2])
  })

  it('is about something they watch, and not only from the same country and decade (BUG-145)', () => {
    const about = facts(['Animation'], { language: 'en', releaseYear: 2010, runtimeMinutes: 90 })
    expect(ask(learnt(5, about), [candidate(1, 'a western', { ...about, genres: ['Western'] })])).toEqual([])
  })

  it('is not one most people thought was bad, and may be one nobody has rated', () => {
    const row = ask(learned(), [3.1, 0, 7.4].map((rating, i) => candidate(i + 1, `rated ${rating}`, { ...ANIME, rating })))
    expect(idsOf(row).sort()).toEqual([2, 3])
  })

  it('can be the remake of what was seen, when both say their year', () => {
    const dune = (id: number, year: number | null) => candidate(id, 'dune', ANIME, { year })
    expect(idsOf(ask(learned(watched('dune', ANIME, { year: 1984 })), [dune(1, 1984), dune(2, null), dune(3, 2021)]))).toEqual([3])
    expect(idsOf(ask(learned(), [candidate(1, 'learned 1', ANIME, { kind: 'VOD' })]))).toEqual([1])
  })

  it('is never what was answered for, whatever that says about a taste', () => {
    const settled = [{ kind: 'SERIES', name: 'naruto', year: null }] as const
    expect(idsOf(ask(learned(), [candidate(1, 'naruto', ANIME), candidate(2, 'bleach', ANIME)], 0, { settled }))).toEqual([2])
  })

  it('is from the same shelf when nothing describes either (BUG-145)', () => {
    const shelf = 'أفلام عربية'
    const seen = learnt(5, NO_FACTS).map((it, i) => ({ ...it, title: `فيلم ${i}`, shelf }))
    expect(idsOf(ask(seen, [
      candidate(1, 'ليالي الصيف', NO_FACTS, { shelf }), candidate(2, 'مباراة الأسبوع', NO_FACTS, { shelf: 'رياضة' }),
      // Described, so its shelf is not asked: there is a better answer, and it is "nothing in common".
      candidate(3, 'night ferry', ANIME, { shelf }),
    ]))).toEqual([1])
  })

  it('is the closest and not the broadest', () => {
    const noise = Array.from({ length: 20 }, (_, i) => candidate(50 + i, `noise ${i}`, facts(['Western'])))
    const genres = ['Drama', 'Crime', 'Thriller', 'Mystery']
    const keywords = new Set(['heist'])
    expect(ask(learnt(5, facts(genres, { keywords })), [
      candidate(1, 'broad', facts(genres)), candidate(2, 'close', facts(genres.slice(0, 3), { keywords })), ...noise,
    ])[0]?.id).toBe(2)
  })

  it('is as many for one title as are asked for', () => {
    const causes = ask(learned(), many(60, ANIME), 0, { perSeed: 2 }).map((it) => it.becauseOf)
    expect(causes).toHaveLength(10)
  })
})

describe('the words of a story', () => {
  it('are the ones that say something', () => {
    expect([...keywordsOf("In 1999, the 'pirate' crew—and THEIR story: a treasure… crew!")]).toEqual(['pirate', 'crew', 'treasure'])
    expect(keywordsOf(null).size).toBe(0)
  })
})
