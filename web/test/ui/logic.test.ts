/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import type { Programme } from '../../src/core/model'
import { beam } from '../../src/ui/brand'
import { dayLabel, monthLabel } from '../../src/ui/dates'
import { guideTimeline } from '../../src/ui/guide'
import { POSTER, posterHeight, posterWidthFor } from '../../src/ui/poster'
import { nearest } from '../../src/ui/remote'
import { asClock, Scrub } from '../../src/ui/scrub'
import { subtitleLook } from '../../src/ui/tracks'
// @ts-expect-error a script, which has no types of its own
import { generate, target } from '../../scripts/strings.mjs'

/** What the Android app does and this one has to do too, against the numbers its own tests have. */

describe('the words', () => {
  it('are the ones the television has', () => {
    const copy = readFileSync(target, 'utf8').replace(/\r\n/g, '\n')
    expect(copy, 'run `npm run strings`').toBe(generate().replace(/\r\n/g, '\n'))
  })
})

describe('a generated face', () => {
  it('is the one Android draws from the same seed', () => {
    expect(beam('Mahmoud#0')).toEqual({
      background: '#F0AB3D', wrapper: '#C20D90', ink: '#fff', x: 8, y: 8, rotate: 194, scale: 1.2, isCircle: false,
      isMouthOpen: false, eyeSpread: 4, mouthSpread: 2, faceRotate: 4, faceX: 4, faceY: 4,
    })
  })

  it('moves about its tile as Android\'s does', () => {
    expect(beam('Sara#0')).toMatchObject({ x: 2, y: 6, faceX: -6, faceY: 4, wrapper: '#F0AB3D', ink: '#000' })
    expect(beam('quiblo#0')).toMatchObject({ rotate: 299, faceRotate: -9, faceX: 4.5, faceY: 4.5 })
  })
})

describe('the day something was watched', () => {
  const day = (text: string) => new Date(text).getTime()
  const now = day('2026-12-28T12:00:00')
  it('has a word for today, and a year only when its month could be another', () => {
    expect(dayLabel(day('2026-12-28T00:05:00'), now)).toBeNull()
    expect(dayLabel(day('2026-12-27T23:55:00'), now)).toBe('27 December')
    expect(dayLabel(day('2026-01-03T12:00:00'), now)).toBe('3 January')
    expect(dayLabel(day('2025-12-28T12:00:00'), now)).toBe('28 December 2025')
    expect(monthLabel(day('2026-11-02T12:00:00'), now)).toBe('November')
    expect(monthLabel(day('2025-11-02T12:00:00'), now)).toBe('November 2025')
    expect(monthLabel(day('2025-12-31T12:00:00'), day('2026-01-01T12:00:00'))).toBe('December')
  })
})

describe('the timeline', () => {
  const origin = 600_000
  const duration = 7_200_000
  const scrub = () => new Scrub(5000)
  const nudge = (it: Scrub, times: number, direction: 1 | -1 = 1, from = origin) => {
    for (let i = 0; i < times; i++) it.nudge(direction, from, duration)
  }

  it('adds one press to the next', () => {
    const it = scrub()
    nudge(it, 3)
    expect(it.target).toBe(origin + 15_000)
    nudge(it, 1, -1)
    expect(it.target).toBe(origin + 10_000)
  })

  it('goes faster the longer it is pressed, and never off either end', () => {
    const it = scrub()
    nudge(it, 12)
    expect(it.target).toBeGreaterThan(origin + 12 * 5000)
    nudge(it, 200)
    expect(it.target).toBe(duration)
    nudge(it, 400, -1)
    expect(it.target).toBe(0)
  })

  it('asks once, and keeps its mark until the film has come to it', () => {
    const it = scrub()
    nudge(it, 1)
    expect(it.commit()).toBe(origin + 5000)
    expect(it.commit()).toBeNull()
    it.settle(origin)
    expect(it.target).toBe(origin + 5000)
    it.settle(origin + 4000)
    expect(it.target).toBeNull()
  })

  it('writes the time as a clock', () => {
    expect([0, 65_000, 3_725_000].map(asClock)).toEqual(['0:00', '1:05', '1:02:05'])
  })
})

describe('the guide', () => {
  const hour = 3_600_000
  const now = 1_000 * hour
  const programme = (title: string, start: number, end: number): Programme =>
    ({ channelKey: 'one', title, description: null, start: now + start * hour, end: now + end * hour })
  const shown = (...programmes: Programme[]) =>
    guideTimeline(programmes, now).map((it) => [it.programme?.title ?? null, Math.round(it.width * 13)])

  it('puts what is on where the clock is, and says what is missing', () => {
    expect(shown(programme('Now', 0, 1), programme('Later', 2, 3)))
      .toEqual([[null, 1], ['Now', 1], [null, 1], ['Later', 1], [null, 9]])
  })

  it('cuts what began before it, and keeps two programmes from covering each other', () => {
    expect(shown(programme('Film', -3, 1), programme('Match', 0, 2))).toEqual([['Film', 2], ['Match', 1], [null, 10]])
  })

  it('marks the one that is on', () => {
    const blocks = guideTimeline([programme('Before', -1, 0), programme('Now', 0, 1), programme('After', 1, 2)], now)
    expect(blocks.filter((it) => it.isNow).map((it) => it.programme?.title)).toEqual(['Now'])
  })

  it('is empty when nothing it was given falls in it', () => {
    expect(shown(programme('Yesterday', -5, -4), programme('Nothing', 1, 1))).toEqual([])
  })
})

describe('where an arrow leads', () => {
  const box = (left: number, top: number, width = 10, height = 10) => ({ left, top, right: left + width, bottom: top + height })

  it('is the nearest thing that way, and nothing when there is none', () => {
    const rects = [box(20, 0), box(40, 0), box(0, 20)]
    expect(nearest(box(0, 0), rects, 'right')).toBe(0)
    expect(nearest(box(0, 0), rects, 'down')).toBe(2)
    expect(nearest(box(0, 0), rects, 'left')).toBe(-1)
  })

  it('is what lies ahead before what is closer and to the side', () => {
    expect(nearest(box(0, 0), [box(60, 12), box(5, 20)], 'down')).toBe(1)
  })

  it('stays in its row when it goes sideways', () => {
    expect(nearest(box(0, 0), [box(20, 40)], 'right')).toBe(-1)
  })

  it('reaches a neighbour that a focused poster has grown over', () => {
    expect(nearest(box(-1, -1, 12, 12), [box(10, 0)], 'right')).toBe(0)
  })
})

it('gives white letters an edge of their own when nothing is behind them', () => {
  const style = { textSize: 'MEDIUM', textColor: 'WHITE', background: 'TRANSPARENT', backgroundOpacity: 'NONE' } as const
  expect(subtitleLook(style)['textShadow']).not.toBe('none')
  expect(subtitleLook({ ...style, background: 'BLACK', backgroundOpacity: 'SOLID' })['textShadow']).toBe('none')
})

describe('a poster in Search', () => {
  it('is as wide as leaves room for its name below it', () => {
    // Under the field and its strip there are 288dp, and the television draws them 113dp wide.
    expect(Math.round(posterWidthFor(288))).toBe(113)
    expect(posterHeight(posterWidthFor(288)) + 48).toBeLessThanOrEqual(288)
  })

  it('is neither larger than a poster elsewhere nor too small to know', () => {
    expect(posterWidthFor(2000)).toBe(POSTER.width)
    expect(posterWidthFor(0)).toBe(100)
  })
})
