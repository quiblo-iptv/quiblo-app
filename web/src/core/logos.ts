/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Fetch } from './failure'
import { firstText, objects, parseList, text } from './json'
import type { Storage } from './library'
import type { Channel } from './model'
import { wordReplacer } from './titles/words'

/**
 * Pictures for channels whose playlist has none, from the list iptv-org publishes.
 * Ported from `ChannelLogoRepository.kt`, `IptvOrgClient.kt` and `ChannelNameMatching.kt`.
 *
 * It contacts a host the viewer never typed in, so nothing may make one of these until the viewer has switched the
 * feature on (AC-NFR-03, AC-WEB-06). The whole list is fetched once and looked up here: no channel's name leaves
 * the device.
 */
export interface ChannelLogos {
  logoFor(channel: Channel): Promise<string | null>
  /** When the viewer switches it off. */
  clear(): Promise<void>
}

const BASE = 'https://iptv-org.github.io/api/'
const STORED = 'logos'
const KEPT = 14 * 24 * 60 * 60_000
/** A failure is not tried again for each channel on the screen (BUG-088). */
const RETRY = 15 * 60_000
const TIMEOUT = 60_000

interface Index {
  readonly at: number
  readonly logos: ReadonlyMap<string, string>
}

export function createChannelLogos(fetch: Fetch, storage: Storage, now: () => number): ChannelLogos {
  let held: Index | null = null
  let failedAt = -Infinity
  let running: Promise<Index | null> | null = null

  async function index(): Promise<Index | null> {
    held ??= await storage.get<Index>(STORED) ?? null
    if (held && now() - held.at < KEPT) return held
    if (now() - failedAt < RETRY) return held
    const logos = await fetchIndex(fetch)
    if (!logos?.size) {
      failedAt = now()
      return held
    }
    held = { at: now(), logos }
    await storage.set(STORED, held)
    return held
  }

  return {
    async logoFor(channel) {
      const { logos } = await (running ??= index().finally(() => { running = null })) ?? {}
      if (!logos) return null
      const byId = channel.tvgId && logos.get(channel.tvgId.toLowerCase())
      return byId || (logos.get(logoKey(channel.name)) ?? null)
    },
    async clear() {
      held = null
      failedAt = -Infinity
      await storage.remove(STORED)
    },
  }
}

async function fetchIndex(fetch: Fetch): Promise<ReadonlyMap<string, string> | null> {
  const list = async (name: string) => {
    const response = await fetch({ url: BASE + name, timeoutMs: TIMEOUT })
    return response.status === 200 ? parseList(await response.text()) : null
  }
  try {
    const channels = await list('channels.json')
    return channels?.length ? buildLogoIndex(channels, await list('logos.json') ?? []) : null
  } catch {
    return null
  }
}

export function buildLogoIndex(channels: readonly unknown[], logos: readonly unknown[]): ReadonlyMap<string, string> {
  // Fewer tags is the plainer picture: the others are for a dark background, a season, a sister channel.
  const byChannel = new Map<string, { url: string; tags: number }>()
  for (const logo of objects(logos)) {
    const id = text(logo.channel)
    const url = text(logo.url)
    const tags = Array.isArray(logo.tags) ? logo.tags.length : 0
    if (id && url && tags < (byChannel.get(id)?.tags ?? Infinity)) byChannel.set(id, { url, tags })
  }
  const index = new Map<string, string>()
  const add = (key: string, url: string) => {
    if (key && !index.has(key)) index.set(key, url)
  }
  const entries = objects(channels)
  // A channel that has closed gives its name up to one that has not.
  for (const isClosed of [false, true]) {
    for (const channel of entries) {
      const id = text(channel.id)
      if (!id || (text(channel.closed) !== null) !== isClosed) continue
      const url = firstText(channel.logo, byChannel.get(id)?.url)
      if (!url) continue
      add(id.toLowerCase(), url)
      const others: readonly unknown[] = Array.isArray(channel.alt_names) ? channel.alt_names : []
      for (const name of [channel.name, ...others]) add(logoKey(text(name) ?? ''), url)
    }
  }
  return index
}

const REGION = /^\s*(?:[|[(]\s*[a-z]{2,4}\s*[|\])]|[a-z]{2,4}\s*[:|]|[a-z]{2,4}\s+[-–]\s+)\s*/
const withoutQuality = wordReplacer(
  '4k|8k|uhd|fhd|shd|hd|sd|hq|hevc|h ?26[45]|x ?26[45]|1080p?|720p?|480p?|2160p?|raw|backup|alt|vip|multi|plus1',
  '',
  'g',
)

/** What two spellings of one channel's name have in common. */
export function logoKey(name: string): string {
  const plain = name.toLowerCase().replace(REGION, ' ').replace(/[[(][^\])]*[\])]/g, ' ')
  return withoutQuality(plain).replace(/[^\p{Ll}\p{Lo}\p{Nd}]+/gu, '')
}
