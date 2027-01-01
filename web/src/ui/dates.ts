/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { t } from './strings'

/** The day something was watched, in words: `WatchedDates.kt`. */

/** A title page's own line: "Watched today", "Watched 28 December". */
export function watchedLine(at: number, now = Date.now()): string {
  const day = dayLabel(at, now)
  return day ? t('watched_on', day) : t('watched_today')
}

/** What the same thing says under a poster, where the list has already said that it is about what was watched. */
export const watchedNote = (at: number, now = Date.now()): string => dayLabel(at, now) ?? t('watched_note_today')

/** The day, or null for today, which has a word of its own. */
export function dayLabel(at: number, now: number): string | null {
  const day = new Date(at)
  if (day.toDateString() === new Date(now).toDateString()) return null
  return written(day, { day: 'numeric', month: 'long', ...yearIfNeeded(at, now) })
}

export const monthLabel = (at: number, now: number): string => written(new Date(at), { month: 'long', ...yearIfNeeded(at, now) })

/** Two things that were seen in one month have the same one. */
export function monthOf(at: number): number {
  const day = new Date(at)
  return day.getFullYear() * 12 + day.getMonth()
}

/** A month's name can only mean the last one of that name. In January, last December needs no year. */
const yearIfNeeded = (at: number, now: number) => (monthOf(now) - monthOf(at) > 11 ? { year: 'numeric' as const } : {})

/** In English, as every word beside it is. The machine's own language would put one foreign word in each line. */
const written = (day: Date, parts: Intl.DateTimeFormatOptions) => day.toLocaleDateString('en-GB', parts)
