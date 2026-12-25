/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { type Answer, failed, failureOf, type Fetch, ok } from './failure'
import { UNGROUPED } from './model'
import type { Listing } from './listing'
import { breathe } from './work'

/** Reads a playlist. Ported from `M3uParser.kt` and `M3uSource.kt`. */
export interface Playlist {
  readonly listings: readonly Listing[]
  readonly skipped: number
  readonly hadHeader: boolean
}

const EXTINF = '#EXTINF:'
const EXTGRP = '#EXTGRP:'
const LINES = 4000

/**
 * Takes a playlist as it is, because half of them break some rule: no header, a stray quote, an entry with no
 * address. An entry that cannot be read is counted and the ones around it are kept.
 */
export async function parsePlaylist(source: string): Promise<Playlist> {
  const listings: Listing[] = []
  let skipped = 0
  let hadHeader = false
  let pending: Entry | null = null
  let pendingGroup: string | null = null

  let lines = 0
  for (let start = source.charCodeAt(0) === 0xfeff ? 1 : 0, end = 0; start < source.length; start = end + 1) {
    end = source.indexOf('\n', start)
    if (end < 0) end = source.length
    const line = source.slice(start, end).trim()
    if (++lines % LINES === 0) await breathe()

    if (!line) continue
    if (line.startsWith('#')) {
      const tag = line.slice(0, 8).toUpperCase()
      if (tag === EXTINF) {
        if (pending) skipped++
        pending = parseEntry(line.slice(EXTINF.length))
        if (!pending) skipped++
        pendingGroup = null
      } else if (tag === EXTGRP) {
        pendingGroup = line.slice(EXTGRP.length).trim() || null
      } else if (line.startsWith('#EXTM3U')) {
        hadHeader = true
      }
    } else if (pending) {
      if (pending.name) {
        listings.push({
          kind: 'LIVE',
          name: pending.name,
          streamUrl: line,
          tvgId: filled(pending.attributes['tvg-id']),
          logoUrl: filled(pending.attributes['tvg-logo']),
          group: filled(pending.attributes['group-title']) ?? pendingGroup ?? UNGROUPED,
          categoryIndex: null,
          providerStreamId: null,
          addedAt: null,
        })
      } else {
        skipped++
      }
      pending = null
      pendingGroup = null
    }
  }
  return { listings, skipped: pending ? skipped + 1 : skipped, hadHeader }
}

interface Entry {
  readonly name: string
  readonly attributes: Readonly<Record<string, string>>
}

const ATTRIBUTE = /([A-Za-z0-9_.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g

function parseEntry(body: string): Entry | null {
  const comma = unquotedComma(body)
  if (comma < 0) return null
  const attributes: Record<string, string> = {}
  body.slice(0, comma).replace(ATTRIBUTE, (_, key: string, double?: string, single?: string) => {
    attributes[key.toLowerCase()] = double ?? single ?? ''
    return ''
  })
  return { name: body.slice(comma + 1).trim(), attributes }
}

/** The comma before the name. A group called `News, Sport` has one of its own. */
function unquotedComma(text: string): number {
  let quote = ''
  for (let i = 0; i < text.length; i++) {
    const character = text.charAt(i)
    if (quote) {
      if (character === quote) quote = ''
    } else if (character === '"' || character === "'") quote = character
    else if (character === ',') return i
  }
  return -1
}

function filled(value: string | undefined): string | null {
  return value?.trim() ? value : null
}

const TIMEOUT = 30_000

export async function loadPlaylist(fetch: Fetch, url: string): Promise<Answer<Playlist>> {
  try {
    const response = await fetch({ url, timeoutMs: TIMEOUT })
    if (response.status === 404) return failed('not-found')
    if (response.status < 200 || response.status > 299) return failed({ status: response.status })
    const body = await response.text()
    // A login page is what an expired link often answers with, and it is not a playlist with nothing in it.
    if (/^\ufeff?\s*<(!doctype html|html)/i.test(body.slice(0, 1024))) return failed('not-a-playlist')
    const playlist = await parsePlaylist(body)
    if (playlist.listings.length) return ok(playlist)
    return failed(playlist.skipped || playlist.hadHeader ? 'empty' : 'not-a-playlist')
  } catch (error) {
    return failed(failureOf(error))
  }
}
