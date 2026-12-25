/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { isLanguageTag, withoutLanguageTag } from './language'
import { isAscii, wordReplacer } from './words'
import { releaseYear } from './year'

/**
 * What a title is called, once a provider's own notes are off it. Ported from `source/tmdb/TitleCleanup.kt`.
 *
 * Used twice: to ask The Movie Database, and to tell that two listings are one title.
 */
const BRACKETED = /[[(][^\])]*[\])]/g
const NON_TITLE_CHARACTERS = /[|_\-–—:]+/g
const WHITESPACE = /\s+/g
const BARE_TAG = /^[A-Z]{2,3}$/
const ACCENTS = /\p{Mn}+/gu
const NOT_LATIN = /[^\0-\x7f]/gu
const LATIN_LETTER = /^(?=[\p{Lu}\p{Ll}])\p{Script=Latin}$/u
const OTHER_SCRIPT = /(?=\p{L})\P{Script=Latin}/u
const WORD = /\p{L}{2,}/gu

/** Words that number something and name nothing. */
const NUMBERING: ReadonlySet<string> =
  new Set(['SEASON', 'SERIES', 'EPISODE', 'EP', 'EPS', 'PART', 'VOL', 'VOLUME', 'CHAPTER'])

const withoutQuality = wordReplacer(
  '4k|8k|uhd|fhd|hd|sd|hq|hevc|h ?26[45]|x ?26[45]|av1|10 ?bit|1080p?|720p?|480p?|2160p?|' +
    'pure|remux|blu ?ray|brrip|bdrip|webrip|web ?dl|hdrip|dvdrip|cam|hdts|' +
    'multi|dual|dubbed|subbed|vostfr|vo|vf|sub|atmos|dts|ac3|aac',
  'مترجم|مدبلج',
  'gi',
)

/** Empty when nothing is left that names a title: a search for "S01" finds something, and it is wrong. */
export function cleanedForSearch(title: string): string {
  const words = withoutQuality(
    withoutAccents(withoutLanguageTag(title.replace(BRACKETED, ' '))).replace(NON_TITLE_CHARACTERS, ' '),
  )
  const cleaned = withoutLanguageTag(latinOnly(words).replace(WHITESPACE, ' ').trim()).trim()
  if (BARE_TAG.test(cleaned)) return ''
  if (!isAscii(words) && OTHER_SCRIPT.test(words) && !namesSomething(cleaned)) return ''
  return cleaned
}

function withoutAccents(text: string): string {
  return isAscii(text) ? text : text.normalize('NFD').replace(ACCENTS, '')
}

function latinOnly(text: string): string {
  return isAscii(text) ? text : text.replace(NOT_LATIN, (character) => (LATIN_LETTER.test(character) ? character : ' '))
}

function namesSomething(text: string): boolean {
  return (text.match(WORD) ?? []).some((word) => {
    const upper = word.toUpperCase()
    return !NUMBERING.has(upper) && !isLanguageTag(upper)
  })
}

export interface TitleIdentity {
  readonly searchTitle: string
  readonly year: number | null
}

/** What two copies of one title have in common, whatever quality and language each is in. */
export function titleIdentity(title: string, currentYear?: number): TitleIdentity {
  const year = releaseYear(title, currentYear)
  const cleaned = cleanedForSearch(title).toLowerCase()
  return { searchTitle: year === null ? cleaned : withoutYear(cleaned, year), year }
}

/** A film that is called by its year keeps it, or it would be called nothing. */
function withoutYear(cleaned: string, year: number): string {
  return cleaned.split(String(year)).join(' ').replace(WHITESPACE, ' ').trim() || cleaned
}

/** What an opinion is kept under. A title in another script has no search title and still has to be told apart (BUG-081). */
export function suggestionKey(title: string): string {
  return titleIdentity(title).searchTitle || title.trim().toLowerCase()
}
