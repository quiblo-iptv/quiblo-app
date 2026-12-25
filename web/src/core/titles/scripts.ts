/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { TitleScript } from '../model'
import { isAscii, wordReplacer } from './words'
import { withoutBrackets, withoutReleaseYear } from './year'

/**
 * Which writing a title is in, and which way it reads. Ported from `TitleScript.kt` and `TextDirection.kt`.
 *
 * The bits are the ones Kotlin stores. A title is hidden when *any* of its letters is in a hidden script.
 */
const BITS: Readonly<Record<TitleScript, number>> = {
  Latin: 1, Arabic: 2, Hebrew: 4, Cyrillic: 8, Greek: 16, Han: 32, Kana: 64, Hangul: 128, Devanagari: 256, Thai: 512,
}

const SCRIPTS: readonly (readonly [RegExp, number])[] = [
  [/\p{Script=Latin}/u, BITS.Latin],
  [/\p{Script=Arabic}/u, BITS.Arabic],
  [/\p{Script=Hebrew}/u, BITS.Hebrew],
  [/\p{Script=Cyrillic}/u, BITS.Cyrillic],
  [/\p{Script=Greek}/u, BITS.Greek],
  [/\p{Script=Han}/u, BITS.Han],
  [/[\p{Script=Hiragana}\p{Script=Katakana}]/u, BITS.Kana],
  [/\p{Script=Hangul}/u, BITS.Hangul],
  [/\p{Script=Devanagari}/u, BITS.Devanagari],
  [/\p{Script=Thai}/u, BITS.Thai],
]

const LETTER = /\p{L}/u

/** What each letter met so far belongs to. A catalogue has a few hundred different ones and millions of them. */
const known = new Map<number, number>()

function scriptOf(codePoint: number): number {
  let bit = known.get(codePoint)
  if (bit === undefined) {
    const character = String.fromCodePoint(codePoint)
    bit = LETTER.test(character) ? SCRIPTS.find(([script]) => script.test(character))?.[1] ?? 0 : 0
    known.set(codePoint, bit)
  }
  return bit
}

export function scriptsMask(scripts: readonly TitleScript[]): number {
  return scripts.reduce((mask, script) => mask | BITS[script], 0)
}

/** The scripts a title is written in, without the tags behind it: `[EN]` does not make an Arabic title Latin. */
export function scriptMask(title: string): number {
  const text = withoutTrailingTags(title)
  if (isAscii(text)) return /[a-z]/i.test(text) ? BITS.Latin : 0
  let mask = 0
  eachOutsideIsolates(text, (codePoint) => {
    mask |= scriptOf(codePoint)
    return false
  })
  return mask
}

const TRAILING_TAG = /\s*[[({][^[\](){}]*[\])}]\s*$/

function withoutTrailingTags(title: string): string {
  let trimmed = title.trim()
  while (/[\])}]$/.test(trimmed)) {
    const stripped = trimmed.replace(TRAILING_TAG, '').trim()
    if (stripped === trimmed) break
    trimmed = stripped
  }
  return trimmed
}

const displayMarkers = wordReplacer(
  '4k|uhd|fhd|hd|sd|hq|hevc|h26[45]|x26[45]|av1|10bit|1080p|720p|2160p|bluray|multi|dual|dubbed|subbed|sub|' +
    'vo|vf|web-?dl|web|cam|ts',
  'مترجم|مدبلج',
  'gi',
)
const displayLanguage = wordReplacer('AR|EN|FR', '', 'g')

/**
 * What parted the decoration from the title, once it is gone: the bar in `EN | The Matrix`. `-30-` is a film, and a
 * bar that is still half of a tag stays: `|DE| Dark`.
 */
const PARTING_BEFORE = /^(?:\|(?!\s?[A-Z]{2,3}\s?\|)\s*|[:–—-]\s+)+/
const PARTING_AFTER = /(?:\s*(?<!\|\s?[A-Z]{2,3}\s?)\||\s+[:–—-])+$/

/** The name as a tile shows it. Falls back rather than leaving a tile with no name. */
export function cleanedForDisplay(title: string, currentYear?: number): string {
  const cleaned = displayLanguage(displayMarkers(withoutReleaseYear(title, currentYear))).replace(/\s+/g, ' ').trim()
    .replace(PARTING_BEFORE, '').replace(PARTING_AFTER, '')
  return cleaned || withoutBrackets(title).trim() || title.trim()
}

const RIGHT_TO_LEFT =
  /[\p{Script=Arabic}\p{Script=Hebrew}\p{Script=Syriac}\p{Script=Thaana}\p{Script=Nko}\p{Script=Adlam}]/u

/** The direction of the first letter that has one, or null when nothing in the text does. */
export function firstStrongDirection(text: string): 'ltr' | 'rtl' | null {
  let found: 'ltr' | 'rtl' | null = null
  eachOutsideIsolates(text, (codePoint) => {
    if (codePoint === 0x200e) found = 'ltr'
    else if (codePoint === 0x200f || codePoint === 0x061c) found = 'rtl'
    else {
      const character = String.fromCodePoint(codePoint)
      if (LETTER.test(character)) found = RIGHT_TO_LEFT.test(character) ? 'rtl' : 'ltr'
    }
    return found !== null
  })
  return found
}

/** Every code point that is not inside a directional isolate, until [visit] has seen enough. */
function eachOutsideIsolates(text: string, visit: (codePoint: number) => boolean) {
  let depth = 0
  for (let i = 0; i < text.length; i++) {
    const codePoint = text.codePointAt(i) ?? 0
    if (codePoint > 0xffff) i++
    if (codePoint >= 0x2066 && codePoint <= 0x2068) depth++
    else if (codePoint === 0x2069) depth = Math.max(0, depth - 1)
    else if (depth === 0 && visit(codePoint)) return
  }
}
