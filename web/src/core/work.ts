/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/** Doing a lot without the screen noticing, and asking a server for a lot without it noticing either. */

/** How many items are worked through before the page gets a turn. About 10 ms of titles on a slow television. */
export const SLICE = 2000

/** Lets the page draw and answer the remote. */
export function breathe(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

/** `Array.map` over a catalogue. */
export async function mapSlowly<T, R>(items: readonly T[], map: (item: T, index: number) => R): Promise<R[]> {
  const result: R[] = []
  for (let i = 0; i < items.length; i++) {
    if (i > 0 && i % SLICE === 0) await breathe()
    result.push(map(items[i] as T, i))
  }
  return result
}

/** Sorted, with what is equal left in the order it came. `Array.sort` does not promise that before Chromium 70. */
export function inStableOrder<T>(items: readonly T[], compare: (a: T, b: T) => number): T[] {
  return items.map((item, index) => ({ item, index }))
    .sort((a, b) => compare(a.item, b.item) || a.index - b.index)
    .map((it) => it.item)
}

export interface Pace {
  /** Resolves when it is this caller's turn. */
  take(): Promise<void>
  /** The server said it is too much: nobody goes until a token has grown back. */
  spend(): void
}

/**
 * A token bucket. Ported from `PanelRateLimiter.kt` and `TmdbRateLimiter.kt`.
 *
 * The balance goes below zero, so that callers who arrive together leave one by one and not all at once. The clock
 * is the one that never jumps: a television corrects its time a minute after it starts.
 */
export function createPace(
  millisPerToken: number,
  burst: number,
  clock: () => number = () => performance.now(),
  pause: (millis: number) => Promise<void> = (millis) => new Promise((resolve) => setTimeout(resolve, millis)),
): Pace {
  let tokens = burst
  let last = clock()
  const refill = () => {
    const time = clock()
    if (time <= last) return
    tokens = Math.min(burst, tokens + (time - last) / millisPerToken)
    last = time
  }
  return {
    async take() {
      refill()
      tokens -= 1
      if (tokens < 0) await pause(Math.floor(-tokens * millisPerToken))
    },
    spend() {
      refill()
      tokens = 0
    },
  }
}

/** At most [limit] of the given tasks at once, in the order they came. */
export function createQueue(limit: number): <T>(task: () => Promise<T>) => Promise<T> {
  let running = 0
  const waiting: (() => void)[] = []
  return async (task) => {
    if (running >= limit) await new Promise<void>((resolve) => waiting.push(resolve))
    else running++
    try {
      return await task()
    } finally {
      const next = waiting.shift()
      if (next) next()
      else running--
    }
  }
}

/** [make], which works its answer out again only when something it is made from is another thing than last time. */
export function remembered<A extends readonly unknown[], R>(make: (...from: A) => R): (...from: A) => R {
  let last: { readonly from: A; readonly result: R } | null = null
  return (...from) => {
    if (!last || from.some((it, index) => it !== last?.from[index])) last = { from, result: make(...from) }
    return last.result
  }
}
