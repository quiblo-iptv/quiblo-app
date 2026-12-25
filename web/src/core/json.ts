/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { breathe } from './work'

/**
 * Reading what panels call JSON. Ported from `source/xtream/dto/Flexible.kt`.
 *
 * One sends `"12"` where another sends `12`, an empty list where another sends an object, and none of them says so.
 * A field that is not what it should be is a field that is missing, never a reason to lose the answer it is in.
 */
export type Json = Readonly<Record<string, unknown>>

export function objectOrNull(value: unknown): Json | null {
  return typeof value === 'object' && value !== null && !Array.isArray(value) ? (value as Json) : null
}

/** The objects in a list. Whatever else is in it, and anything that is no list, is left out. */
export function objects(value: unknown): Json[] {
  return Array.isArray(value) ? value.map(objectOrNull).filter((entry): entry is Json => entry !== null) : []
}

/** The entries of a list, or of an object that is used as one. */
export function entriesOf(value: unknown): readonly unknown[] {
  if (Array.isArray(value)) return value
  const object = objectOrNull(value)
  return object ? Object.keys(object).map((key) => object[key]) : []
}

export function text(value: unknown): string | null {
  if (typeof value === 'string') return value.trim() || null
  return typeof value === 'number' || typeof value === 'boolean' ? String(value) : null
}

/** The first of [values] that says anything. */
export function firstText(...values: readonly unknown[]): string | null {
  for (const value of values) {
    const found = text(value)
    if (found !== null) return found
  }
  return null
}

const NUMBER = /^[+-]?(\d+\.?\d*|\.\d+)(e[+-]?\d+)?$/i

export function whole(value: unknown): number | null {
  const found = text(value)
  return found !== null && NUMBER.test(found) ? Math.trunc(Number(found)) : null
}

export function truth(value: unknown): boolean | null {
  switch (text(value)?.toLowerCase()) {
    case '1': case 'true': case 'yes': case 'active': return true
    case '0': case 'false': case 'no': return false
    default: return null
  }
}

/** Below this the whole is read at once, faster than a television draws a frame. */
const SMALL = 512 * 1024

/**
 * The entries of a top-level list, however long it is, without stopping the page.
 *
 * `JSON.parse` cannot be interrupted, and a panel's films are thirty megabytes of it. So the text is cut between
 * entries and read a piece at a time. Throws a `SyntaxError` when it is not a list.
 */
export async function parseList(source: string, piece = SMALL): Promise<unknown[]> {
  if (source.length <= piece) {
    const whole: unknown = JSON.parse(source)
    if (!Array.isArray(whole)) throw new SyntaxError('not a list')
    return whole
  }
  let at = skipSpace(source, 0)
  if (source[at] !== '[') throw new SyntaxError('not a list')
  let start = at + 1
  let depth = 0
  const items: unknown[] = []
  const take = (end: number) => {
    const part: unknown[] = JSON.parse(`[${source.slice(start, end)}]`)
    for (const item of part) items.push(item)
  }
  for (at += 1; at < source.length; at++) {
    switch (source.charCodeAt(at)) {
      case 0x22:
        at = endOfString(source, at)
        break
      case 0x7b: case 0x5b:
        depth++
        break
      case 0x7d:
        depth--
        break
      case 0x5d:
        if (depth-- > 0) break
        if (skipSpace(source, at + 1) !== source.length) throw new SyntaxError('more after the list')
        take(at)
        return items
      case 0x2c:
        if (depth === 0 && at - start >= piece) {
          take(at)
          start = at + 1
          await breathe()
        }
    }
  }
  throw new SyntaxError('the list does not end')
}

/** The closing quote of the string that opens at [open]. */
function endOfString(source: string, open: number): number {
  for (let quote = source.indexOf('"', open + 1); quote >= 0; quote = source.indexOf('"', quote + 1)) {
    let slashes = 0
    while (source.charCodeAt(quote - 1 - slashes) === 0x5c) slashes++
    if (slashes % 2 === 0) return quote
  }
  throw new SyntaxError('a string does not end')
}

function skipSpace(source: string, from: number): number {
  let at = from
  while (at < source.length && /\s/.test(source.charAt(at))) at++
  return at
}
