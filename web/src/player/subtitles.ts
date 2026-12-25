/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/** One subtitle and when it is on the screen, in milliseconds. */
export interface Cue {
  readonly start: number
  readonly end: number
  readonly lines: readonly string[]
}

/**
 * Reads SubRip and WebVTT, by the one thing they share: a line with an arrow between two times.
 *
 * Neither the header nor the numbering is asked for. Providers serve WebVTT named `.srt`, files with the numbers
 * missing and files with two of them, and every line of those can still be read.
 */
export function parseSubtitles(text: string): Cue[] {
  const rows = text.replace(/^\ufeff/, '').replace(/\r\n?/g, '\n').split('\n')
  const cues: Cue[] = []
  for (let at = 0; at < rows.length; at++) {
    const times = TIMES.exec(rows[at] ?? '')
    if (!times) continue
    const start = millis(times[1] ?? '')
    const end = millis(times[2] ?? '')
    const words: string[] = []
    // A blank line ends a cue. So does the next one's time, where somebody forgot the blank line.
    while (at + 1 < rows.length && rows[at + 1]?.trim() && !TIMES.test(rows[at + 1] ?? '')) words.push(rows[++at] ?? '')
    const isNumberOfTheNext = TIMES.test(rows[at + 1] ?? '') && /^\d+$/.test(words[words.length - 1]?.trim() ?? '')
    if (words.length > 1 && isNumberOfTheNext) words.pop()
    const lines = plainLines(words.join('\n'))
    if (end > start && lines.length > 0) cues.push({ start, end, lines })
  }
  return cues.sort((a, b) => a.start - b.start)
}

const TIME = '((?:\\d+:)?\\d{1,2}:\\d{1,2}(?:[.,]\\d{1,3})?)'
const TIMES = new RegExp(`^\\s*${TIME}\\s*-->\\s*${TIME}`)

function millis(time: string): number {
  const [clock = '', fraction = ''] = time.split(/[.,]/)
  const seconds = clock.split(':').reduce((total, part) => total * 60 + Number(part), 0)
  return seconds * 1000 + Number(`${fraction}000`.slice(0, 3))
}

const ENTITIES: Readonly<Record<string, string>> = {
  amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: '\u00a0', lrm: '\u200e', rlm: '\u200f',
}

/** A cue's words with the markup taken out: the app draws them in the style the viewer chose, and no other. */
export function plainLines(text: string): string[] {
  return text
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<\/?[a-z\d][^>]*>/gi, '')
    // `{\an8}` and its kind, which are orders to another program.
    .replace(/\{\\[^}]*\}/g, '')
    .replace(/&(?:#(\d+)|([a-z]+));/gi, (whole, number: string | undefined, name: string | undefined) =>
      number ? String.fromCodePoint(Math.min(Number(number), 0x10ffff)) : ENTITIES[(name ?? '').toLowerCase()] ?? whole)
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line !== '')
}

/**
 * The lines on screen at [position]. Two cues at once are both shown, the earlier one above.
 *
 * Found by halving and not by looking through: this is asked several times a second, on a slow machine, of a file
 * with two thousand cues in it.
 */
export function linesAt(cues: readonly Cue[], position: number): readonly string[] {
  let low = 0
  let high = cues.length
  while (low < high) {
    const middle = (low + high) >> 1
    if ((cues[middle] as Cue).start <= position) low = middle + 1
    else high = middle
  }
  const lines: string[] = []
  for (let at = Math.max(0, low - OVERLAP); at < low; at++) {
    const cue = cues[at] as Cue
    if (cue.end > position) lines.push(...cue.lines)
  }
  return lines
}

/** How many cues back one may still be showing. */
const OVERLAP = 8
