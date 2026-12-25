/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { withoutLanguageTag } from './language'
import { isLetterOrDigit, isWordAt } from './words'

/**
 * The year a title came out, when its provider wrote it. Ported from `core/common/ReleaseYear.kt`.
 *
 * Not every year in a title is that one (BUG-082). `Blade Runner 2049` and `1917` carry one that is part of the
 * name. A bracket that opens with a year is the date; otherwise it is the last year written, with something of the
 * title before it; and it has happened, or is about to.
 */
const ANY_BRACKETED = /[[({][^[\](){}]*[\])}]/g
const BRACKETED_YEAR = /[[({]\s*((?:19|20)\d{2})([^[\](){}]*)[\])}]/g
const YEAR = /(?:19|20)\d{2}/g
const MAYBE_YEAR = /(?:19|20)\d\d/

export function releaseYear(title: string, currentYear = new Date().getFullYear()): number | null {
  if (!MAYBE_YEAR.test(title)) return null
  return bracketedYear(title, currentYear) ?? bareYear(title, currentYear)?.year ?? null
}

/** The title without its bracketed groups and its year. A bare year stays when a bracket gives one: `1984 (2020)`. */
export function withoutReleaseYear(title: string, currentYear = new Date().getFullYear()): string {
  const body = withoutBrackets(title)
  if (!MAYBE_YEAR.test(body)) return body
  const bare = bracketedYear(title, currentYear) === null ? bareYear(body, currentYear) : null
  return bare ? body.slice(0, bare.index) + body.slice(bare.index + 4) : body
}

export function withoutBrackets(title: string): string {
  return title.replace(ANY_BRACKETED, ' ')
}

function bracketedYear(title: string, currentYear: number): number | null {
  let last: number | null = null
  BRACKETED_YEAR.lastIndex = 0
  for (let match = BRACKETED_YEAR.exec(title); match; match = BRACKETED_YEAR.exec(title)) {
    const year = Number(match[1])
    if (year <= currentYear + 1 && !isWordAt(match[2] ?? '', 0)) last = year
  }
  return last
}

function bareYear(title: string, currentYear: number): { year: number; index: number } | null {
  let last: { year: number; index: number } | null = null
  YEAR.lastIndex = 0
  for (let match = YEAR.exec(title); match; match = YEAR.exec(title)) {
    const { index } = match
    const year = Number(match[0])
    if (isWordAt(title, index - 1) || isWordAt(title, index + 4)) continue
    if (year <= currentYear + 1 && startsBefore(title, index, match[0])) last = { year, index }
  }
  return last
}

/** Whether anything of the title comes before the year: a word, and not only the language it is in. */
function startsBefore(title: string, index: number, year: string): boolean {
  const upToYear = withoutLanguageTag(withoutBrackets(title.slice(0, index + 4)))
  let start = 0
  while (start < upToYear.length && !isLetterOrDigit(upToYear.charAt(start))) start++
  return !upToYear.startsWith(year, start)
}

const EARLIEST_YEAR = 1895
const LATEST_YEAR = 2100

/**
 * The year out of whatever a provider calls a release date: `2021-10-22`, `22/10/2021`, `0000-00-00`.
 * Ported from `core/model/ReleaseYear.kt`. Four digits standing alone, so that `1080p` is no year.
 */
export function releaseYearIn(value: string | null | undefined): number | null {
  if (!value) return null
  for (const run of value.match(/\d+/g) ?? []) {
    const year = Number(run)
    if (run.length === 4 && year >= EARLIEST_YEAR && year <= LATEST_YEAR) return year
  }
  return null
}
