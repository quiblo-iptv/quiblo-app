/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { linesAt, parseSubtitles, plainLines } from '../../src/player/subtitles'

describe('subtitle files', () => {
  it('reads SRT with Windows line ends, commas and no hour', () => {
    const cues = parseSubtitles('1\r\n00:00:01,500 --> 00:00:03,000\r\nOne\r\nTwo\r\n\r\n2\r\n01:00:00,000 --> 01:00:01,000\r\nLate\r\n')
    expect(cues).toEqual([
      { start: 1500, end: 3000, lines: ['One', 'Two'] },
      { start: 3_600_000, end: 3_601_000, lines: ['Late'] },
    ])
  })

  it('reads WebVTT with its notes, names and settings', () => {
    const cues = parseSubtitles('WEBVTT\n\nNOTE not this\n\nSTYLE\n::cue { color: red }\n\nintro\n00:01.000 --> 00:02.000 align:start\n<v Ann>Hello</v> &amp; <i>bye</i>\n')
    expect(cues).toEqual([{ start: 1000, end: 2000, lines: ['Hello & bye'] }])
  })

  it('says what overlaps at a moment, and nothing between', () => {
    const cues = parseSubtitles('1\n00:00:01,000 --> 00:00:04,000\nA\n\n2\n00:00:02,000 --> 00:00:03,000\nB\n')
    expect(linesAt(cues, 2500)).toEqual(['A', 'B'])
    expect(linesAt(cues, 3500)).toEqual(['A'])
    expect(linesAt(cues, 5000)).toEqual([])
  })

  it('is empty for something that is not one', () => {
    expect(parseSubtitles('<!doctype html><p>Not found</p>')).toEqual([])
    expect(parseSubtitles('')).toEqual([])
  })

  it('takes the marks out of a line', () => {
    expect(plainLines('<b>مرحبا</b>\n{\\an8}<font color="#fff">you</font>')).toEqual(['مرحبا', 'you'])
  })
})
