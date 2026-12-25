/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Programme } from '../core/model'

/** `GuideTimeline.kt`: a channel's listings on a line of time, with what is missing as a gap. */
export interface GuideBlock {
  readonly programme: Programme | null
  /** Of the whole line, from 0 to 1. */
  readonly width: number
  readonly isNow: boolean
}

const HOUR = 3_600_000
export const HOURS_BEHIND = 1
export const HOURS_AHEAD = 12

export const guideWindow = (now: number): readonly [number, number] => [now - HOURS_BEHIND * HOUR, now + HOURS_AHEAD * HOUR]

export function guideTimeline(programmes: readonly Programme[], now: number): readonly GuideBlock[] {
  const [from, to] = guideWindow(now)
  const span = to - from
  const blocks: GuideBlock[] = []
  let cursor = from
  const gap = (until: number) => blocks.push({ programme: null, width: (until - cursor) / span, isNow: false })
  const ordered = programmes.filter((it) => it.end > it.start).sort((a, b) => a.start - b.start)
  for (const programme of ordered) {
    const start = Math.max(programme.start, cursor)
    const end = Math.min(programme.end, to)
    if (end <= start) continue
    if (start > cursor) gap(start)
    blocks.push({ programme, width: (end - start) / span, isNow: programme.start <= now && now < programme.end })
    cursor = end
  }
  if (blocks.length && cursor < to) gap(to)
  return blocks
}

export function clockTime(millis: number): string {
  const time = new Date(millis)
  return `${two(time.getHours())}:${two(time.getMinutes())}`
}

const two = (value: number) => (value < 10 ? `0${value}` : String(value))
