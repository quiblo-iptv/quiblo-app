// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, describe, expect, it } from 'vitest'
import { Glow } from '../../src/ui/pages'
import type { Screen } from './fakes'
import { show } from './fakes'

let screen: Screen
afterEach(() => screen.close())

describe('the travelling light', () => {
  it('is full in the middle and fades evenly to the ends of the arc Android has', async () => {
    screen = await show(<Glow radius={12} />)
    const wedges = [...screen.root.querySelectorAll('.light path')].map((it) => {
      const [, x, y] = it.getAttribute('d')?.match(/L(-?\d+) (-?\d+)/)?.map(Number) as [number, number, number]
      return { turn: Math.atan2(y, -x) / (2 * Math.PI), opacity: Number(it.getAttribute('opacity')) }
    })
    /** What wedges over one another come to, [turn] of a circuit from the middle. */
    const light = (turn: number) =>
      1 - wedges.filter((it) => it.turn > turn).reduce((dark, it) => dark * (1 - it.opacity), 1)

    // `ARC_START`, `ARC_PEAK` and `ARC_END` in `TravellingGlow.kt`: 0.42, 0.5 and 0.58 of a circuit.
    expect(light(0)).toBeCloseTo(1, 5)
    expect(light(0.04)).toBeCloseTo(0.5, 1)
    expect(light(0.06)).toBeCloseTo(0.25, 1)
    expect(light(0.0801)).toBe(0)
  })

  it('has an edge of its own for each of two on a screen', async () => {
    screen = await show(<><Glow radius={12} /><Glow radius={10} intensity={0.5} /></>)
    const masks = [...screen.root.querySelectorAll('mask')]
    expect(new Set(masks.map((it) => it.id)).size).toBe(2)
    expect(masks.map((it) => it.lastElementChild?.getAttribute('stroke-opacity'))).toEqual(['1', '0.5'])
  })
})
