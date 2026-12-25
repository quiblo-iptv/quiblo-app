/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { createEvents } from '../../src/core/events'
import { createPace, createQueue, inStableOrder, mapSlowly, SLICE } from '../../src/core/work'

/** Ported from `PanelRateLimiterTest.kt` and `TmdbRateLimiterTest.kt`, with what only this port has. */
describe('a pace', () => {
  it('lets a few go at once, and those after them one by one', async () => {
    let clock = 0
    const waits: number[] = []
    const pace = createPace(100, 3, () => clock, async (millis) => { waits.push(millis) })
    for (let i = 0; i < 5; i++) await pace.take()
    expect(waits).toEqual([100, 200])
    clock = 10_000
    for (let i = 0; i < 3; i++) await pace.take()
    expect(waits).toHaveLength(2)
  })

  it('stops everybody when the server has said that it is too much, and does not mind a clock that goes back', async () => {
    let clock = 1_000
    const waits: number[] = []
    const pace = createPace(100, 3, () => clock, async (millis) => { waits.push(millis) })
    pace.spend()
    clock = 0
    await pace.take()
    expect(waits).toEqual([100])
  })
})

describe('a queue', () => {
  it('has so many at work and no more, and goes on after a failure', async () => {
    const queue = createQueue(2)
    let atWork = 0
    let most = 0
    const work = (index: number) => queue(async () => {
      most = Math.max(most, ++atWork)
      await new Promise((resolve) => setTimeout(resolve, 1))
      atWork--
      if (index === 0) throw new Error('no')
      return index
    })
    const results = await Promise.all([0, 1, 2, 3, 4].map((index) => work(index).catch(() => 'failed')))
    expect([results, most]).toEqual([['failed', 1, 2, 3, 4], 2])
  })
})

describe('a long list', () => {
  it('is worked through with pauses, and in its order', async () => {
    let turns = 0
    const timer = setInterval(() => turns++, 0)
    const result = await mapSlowly(Array.from({ length: SLICE * 5 }, (_, i) => i), (item) => item * 2)
    clearInterval(timer)
    expect([result.length, result[7]]).toEqual([SLICE * 5, 14])
    expect(turns).toBeGreaterThan(0)
  })

  it('keeps the order of what is equal', () => {
    const items = Array.from({ length: 50 }, (_, index) => ({ of: index % 3, index }))
    const sorted = inStableOrder(items, (a, b) => a.of - b.of)
    expect(sorted.filter((it) => it.of === 1).map((it) => it.index)).toEqual(items.filter((it) => it.of === 1).map((it) => it.index))
  })
})

describe('an event', () => {
  it('is told once for all that happened at once, and not after somebody stopped listening', async () => {
    const events = createEvents()
    const heard: string[] = []
    events.on(['history'], () => { heard.push('one') })
    const stop = events.on(['history', 'guide'], () => { heard.push('two') })
    events.emit('history')
    events.emit('guide', 'history')
    expect(heard).toEqual([])
    await Promise.resolve()
    expect(heard).toEqual(['one', 'two'])
    stop()
    events.emit('guide')
    await Promise.resolve()
    expect(heard).toHaveLength(2)
  })
})
