/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import {
  decodeSubtitle, languageCodeOf, sniffSubtitleFormat, subtitleCharset, subtitleFormatOfName, subtitleLanguageOfName,
} from '../../src/core/subtitles'

/** Ported from `SubtitleCharsetTest.kt` and `SubtitleFormatTest.kt`. */
const cue = (line: string) => `1\n00:00:01,000 --> 00:00:04,000\n${line}\n`
const utf8 = (text: string) => new TextEncoder().encode(text)

/** A page can only write UTF-8, so the other way round is looked up letter by letter. */
function bytesIn(charset: string, text: string): Uint8Array {
  const letters = new Map<string, number>()
  for (let byte = 255; byte >= 0; byte--) letters.set(new TextDecoder(charset).decode(new Uint8Array([byte])), byte)
  return new Uint8Array([...text].map((letter) => {
    const byte = letters.get(letter)
    if (byte === undefined) throw new Error(`${charset} has no ${letter}`)
    return byte
  }))
}

describe('the encoding of a subtitle file', () => {
  it('is what its byte order mark says, which is not part of the text', () => {
    expect(decodeSubtitle(utf8(`\ufeff${cue('Hello')}`))).toBe(cue('Hello'))
    const text = `\ufeff${cue('Hello')}`
    const wide = new Uint8Array([...text].flatMap((letter) => [letter.charCodeAt(0) & 0xff, letter.charCodeAt(0) >> 8]))
    expect(subtitleCharset(wide)).toBe('utf-16le')
    expect(decodeSubtitle(wide)).toBe(cue('Hello'))
  })

  it('is UTF-8 when it can be', () => {
    expect(subtitleCharset(utf8(cue('Hello')))).toBe('utf-8')
    expect(subtitleCharset(utf8(cue('الحلقة الأولى')))).toBe('utf-8')
  })

  it.each([
    ['windows-1256', 'الحلقة الأولى من هذا المسلسل تبدأ الليلة على الشاشة'],
    ['windows-1251', 'Это первая серия нашего сериала которая идёт сегодня'],
    ['windows-1255', 'זו הפרק הראשון של הסדרה שמתחיל הערב על המסך'],
    ['windows-1252', 'Où était-il passé pendant que la fête déjà commencée'],
  ])('is recognised as %s', (charset, line) => {
    expect(decodeSubtitle(bytesIn(charset, cue(line)))).toBe(cue(line))
  })

  it('is never a reason to throw', () => {
    expect(decodeSubtitle(new Uint8Array([0xff, 0x81, 0x8d, 0x90]))).not.toBe('')
  })
})

describe('the format of a subtitle file', () => {
  it.each([
    ['Dune.srt', 'srt'], ['Dune.VTT', 'vtt'], ['Dune.ssa', 'ass'], ['Dune.ass', 'ass'], ['Dune.dfxp', 'ttml'],
    ['http://panel.example.invalid/subs/12.srt?token=abc&x=1', 'srt'], ['Dune', null], ['Dune.mkv', null], ['', null],
  ])('by the name %s is %s', (name, format) => {
    expect(subtitleFormatOfName(name)).toBe(format)
  })

  it.each([
    ['WEBVTT\n\n1\n00:00:01.000 --> x', 'vtt'], ['\ufeffWEBVTT\n\n', 'vtt'], ['[Script Info]\nTitle: x', 'ass'],
    ['<?xml version="1.0"?><tt xmlns="">', 'ttml'], ['1\n00:00:01,000 --> 00:00:04,000\nHello', 'srt'],
    ['1\n00:00:01.000 --> 00:00:04.000\nHello', 'vtt'], ['This is a readme.\n', null], ['', null],
  ])('by the content %j is %s', (head, format) => {
    expect(sniffSubtitleFormat(head)).toBe(format)
  })
})

describe('the language of a subtitle file', () => {
  it.each([
    ['Dune.2021.ar.srt', 'ar'], ['Dune_ar.srt', 'ar'], ['Dune-ar.srt', 'ar'], ['Dune.ara.srt', 'ara'], ['Dune.EN.srt', 'en'],
    ['Dune.HD.srt', null], ['Dune.1080p.srt', null], ['Dune.forced.srt', null], ['Dune.srt', null], ['Dune', null],
  ])('in %s is %s', (name, language) => {
    expect(subtitleLanguageOfName(name)).toBe(language)
  })

  it('can be written out, as panels do', () => {
    expect(languageCodeOf('Arabic')).toBe('ar')
    expect(languageCodeOf('English')).toBe('en')
    expect(languageCodeOf('Unknown')).toBeNull()
  })
})
