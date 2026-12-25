/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Answer } from './failure'
import type { Guide } from './library'
import type { Channel, Programme } from './model'
import type { Context } from './profileData'
import { createQueue, inStableOrder } from './work'
import type { Broadcast } from './xtream/read'

/**
 * What is on. Ported from `GuideRepository.kt`.
 *
 * Asked for one channel at a time, when somebody looks at it: a provider's whole guide is a hundred megabytes, and
 * one who asks for all of it, channel by channel, is blocked.
 */
interface Held {
  readonly programmes: readonly Programme[]
  readonly at: number
  readonly isFull: boolean
}

const SHORT_LIFETIME = 30 * 60_000
const FULL_LIFETIME = 6 * 60 * 60_000
const KEPT_AFTER = 24 * 60 * 60_000
const SAVE_AFTER = 2_000

export interface GuideStore {
  readonly guide: Guide
  open(sourceId: number | null): Promise<void>
  forget(sourceId: number): Promise<void>
}

/** [ask] is null for a source that has no guide to ask for. */
export function createGuide(
  { storage, events, now }: Context, ask: (channel: Channel, full: boolean) => Promise<Answer<readonly Broadcast[]> | null>,
): GuideStore {
  let source: number | null = null
  let held = new Map<string, Held>()
  /** When a channel was last asked for, whatever came of it: a channel without a guide is most of them. */
  const askedAt = new Map<string, number>()
  const asking = new Map<string, Promise<void>>()
  const queue = createQueue(3)
  const record = (sourceId: number) => `guide/${sourceId}`
  let saving = false

  const programmesOf = (channel: Channel) =>
    (channel.sourceId === source ? held.get(channel.key)?.programmes : undefined) ?? []

  function save() {
    if (saving) return
    saving = true
    setTimeout(() => {
      saving = false
      if (source === null) return
      const since = now() - KEPT_AFTER
      held.forEach((it, key) => {
        if (it.programmes.every((programme) => programme.end < since)) held.delete(key)
      })
      void storage.set(record(source), held)
    }, SAVE_AFTER)
  }

  async function fetch(channel: Channel, full: boolean) {
    const answer = await ask(channel, full)
    // A failure leaves what is held. Yesterday's plan for this evening is still a plan.
    if (!answer?.ok || channel.sourceId !== source) return
    const programmes = inStableOrder(answer.value, (a, b) => a.start - b.start)
      .map((it) => ({ ...it, channelKey: channel.key }))
    held.set(channel.key, { programmes, at: now(), isFull: full })
    events.emit('guide')
    save()
  }

  const isWithin = (instant: number | undefined, lifetime: number) =>
    instant !== undefined && now() >= instant && now() - instant < lifetime

  function isFresh(channel: Channel, full: boolean, id: string): boolean {
    const it = held.get(channel.key)
    if (full) return Boolean(it?.isFull) && isWithin(it?.at, FULL_LIFETIME)
    const coming = programmesOf(channel).filter((programme) => programme.end > now())
    return coming.length >= 2 || isWithin(askedAt.get(id), SHORT_LIFETIME)
  }

  return {
    guide: {
      nowNext: (channel) => programmesOf(channel).filter((it) => it.end > now()).slice(0, 2),
      schedule: (channel, from, to) => programmesOf(channel).filter((it) => it.end > from && it.start < to),
      async refresh(channel, full = false) {
        if (channel.kind !== 'LIVE' || channel.providerStreamId === null || channel.sourceId !== source) return false
        const id = `${channel.sourceId}/${full}/${channel.key}`
        let running = asking.get(id)
        if (!running && !isFresh(channel, full, id)) {
          askedAt.set(id, now())
          running = queue(() => fetch(channel, full)).catch(() => undefined).then(() => { asking.delete(id) })
          asking.set(id, running)
        }
        await running
        return programmesOf(channel).length > 0
      },
    },
    async open(sourceId) {
      source = sourceId
      held = new Map()
      const stored = sourceId === null ? undefined : await storage.get<Map<string, Held>>(record(sourceId))
      if (!stored || source !== sourceId) return
      stored.forEach((it, key) => { if (!held.has(key)) held.set(key, it) })
      events.emit('guide')
    },
    async forget(sourceId) {
      await storage.remove(record(sourceId))
    },
  }
}
