/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Topic } from './library'

/** Tells the screens what changed. */
export interface Events {
  on(topics: readonly Topic[], listener: () => void): () => void
  emit(...topics: Topic[]): void
}

/** Calls each listener once for everything that changed together, after it has all changed. */
export function createEvents(): Events {
  const listeners = new Set<{ readonly topics: readonly Topic[]; readonly call: () => void }>()
  let changed = new Set<Topic>()
  const flush = () => {
    const topics = changed
    changed = new Set()
    for (const listener of [...listeners]) {
      if (listeners.has(listener) && listener.topics.some((topic) => topics.has(topic))) listener.call()
    }
  }
  return {
    on(topics, call) {
      const listener = { topics, call }
      listeners.add(listener)
      return () => { listeners.delete(listener) }
    },
    emit(...topics) {
      if (!changed.size) void Promise.resolve().then(flush)
      for (const topic of topics) changed.add(topic)
    },
  }
}
