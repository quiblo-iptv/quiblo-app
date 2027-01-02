/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { barsAround, brightnessAt } from '../../src/ui/picture-light'

describe('The light around a film (BUG-148)', () => {
  it('finds the bars above and below a film, and beside a 4:3 channel', () => {
    const film = barsAround(2.39, 1920, 1080)
    expect(film?.isStacked).toBe(true)
    expect(film?.bar).toBeCloseTo((1080 - 1920 / 2.39) / 2)
    expect(barsAround(4 / 3, 1920, 1080)).toEqual({ isStacked: false, bar: 240 })
  })

  it('has nothing to light round a picture that fills the screen, or one that is not there yet', () => {
    expect(barsAround(16 / 9, 1920, 1080)).toBeNull()
    expect(barsAround(1920 / 1088, 1920, 1080)).toBeNull()
    expect(barsAround(NaN, 1920, 1080)).toBeNull()
    expect(barsAround(16 / 9, 0, 0)).toBeNull()
  })

  it('is dimmer than the picture where they meet, dims all the way out, and ends', () => {
    const light = [0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.9].map(brightnessAt)
    expect(light[0]).toBeLessThan(1)
    expect(light[0]).toBeGreaterThan(0.5)
    expect([...light].sort((a, b) => b - a)).toEqual(light)
    expect(light.slice(-2)).toEqual([0, 0])
  })
})
