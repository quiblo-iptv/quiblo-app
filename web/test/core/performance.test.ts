/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { beforeAll, describe, expect, it, vi } from 'vitest'
import type { Library } from '../../src/core/library'
import { listed, world, type World, XTREAM } from './world'

/**
 * A hundred thousand films, which some providers have. The limits are some twenty times what a desk computer takes,
 * so that a busy one does not fail them, and what they catch is work that is done again for each key press.
 */
const COUNT = 100_000
const PLAIN = { genre: null, year: null, includeHidden: false }
const WORDS = ['Night', 'River', 'Glass', 'Empire', 'Silent', 'Harbour', 'Winter', 'Machine', 'Orchard', 'Signal', 'Crown', 'Paper']
const word = (index: number) => WORDS[index % WORDS.length] ?? ''

let made: World
let library: Library

function took(work: () => unknown): number {
  const start = performance.now()
  work()
  return performance.now() - start
}

beforeAll(async () => {
  // Every film twice, in two qualities.
  made = await world(listed('VOD', Array.from({ length: COUNT }, (_, i) => ({
    name: `EN| The ${word(i >> 1)} ${word(i >> 5)} ${i >> 1} (${1950 + (i >> 1) % 70}) ${i % 2 ? '4K' : 'HD'}`,
    shelf: `Shelf ${(i >> 1) % 200}`,
    added: Date.UTC(2020, 0, 1) + i * 60_000,
  }))))
  library = made.library
  expect(await library.sources.add(XTREAM)).toMatchObject({ ok: true, count: COUNT })
}, 60_000)

describe('a hundred thousand films', () => {
  it('are on their shelves at once', async () => {
    expect(took(() => library.catalogue.rows('VOD', 40))).toBeLessThan(1_000)
    expect(took(() => { for (let i = 0; i < 1_000; i++) library.catalogue.rows('VOD', 40) })).toBeLessThan(100)
    expect(library.catalogue.browse('VOD', null)).toHaveLength(COUNT)
    await library.settings.set('mergeDuplicateTitles', true)
    expect(took(() => library.catalogue.rows('VOD', 40))).toBeLessThan(1_000)
    expect(library.catalogue.browse('VOD', null)).toHaveLength(COUNT / 2)
  })

  it('are searched as fast as somebody types', () => {
    library.catalogue.search('warm', PLAIN)
    // The last ones match nothing after a beginning that is everywhere, which is the slowest there is.
    const typed = ['t', 'th', 'the', 'the r', 'the river', 'the river 9', 'the river q', '49999', 'the night river q', 'zzz']
    const time = took(() => typed.forEach((term) => library.catalogue.search(term, PLAIN)))
    expect(time / typed.length).toBeLessThan(50)
    expect(library.catalogue.search('49999', PLAIN).films).toHaveLength(1)
  })

  it('are refreshed without holding the screen up, and without a write when nothing is new', async () => {
    const before = library.catalogue.browse('VOD', null)
    const set = vi.spyOn(made.storage, 'set')
    let longest = 0
    let last = performance.now()
    const beat = setInterval(() => {
      const time = performance.now()
      longest = Math.max(longest, time - last)
      last = time
    }, 1)
    await library.sources.refreshStale()
    clearInterval(beat)
    expect(longest).toBeLessThan(500)
    expect(set.mock.calls.map(([key]) => key)).toEqual(['sources'])
    expect(library.catalogue.browse('VOD', null)).toBe(before)
  }, 60_000)

  it('are there at the next launch', async () => {
    const start = performance.now()
    const again = await made.reopened()
    expect(again.catalogue.rows('VOD', 40)).toHaveLength(200)
    expect(performance.now() - start).toBeLessThan(2_000)
  })
})
