/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Credentials, LiveFormat } from '../model'

/**
 * Addresses of an Xtream panel. Ported from `XtreamUrl.kt`.
 *
 * What is stored for a title is a locator, `xtream:movie/12.mp4`, and never an address, because an address has the
 * password in it. It becomes one when it is played.
 */

/** Scheme, host and port of whatever somebody typed, or null when it holds none. */
export function normalizePanel(input: string): string | null {
  const trimmed = input.trim().replace(/\/+$/, '')
  if (!trimmed) return null
  const withScheme = trimmed.includes('://') ? trimmed : `http://${trimmed}`
  const separator = withScheme.indexOf('://')
  const scheme = withScheme.slice(0, separator).toLowerCase()
  if (scheme !== 'http' && scheme !== 'https') return null
  const authority = withScheme.slice(separator + 3).split('/')[0]?.split('?')[0] ?? ''
  const match = /^(\[[^\]]+\]|[^\s:[\]]+)(?::(\d+))?$/.exec(authority.slice(authority.lastIndexOf('@') + 1))
  return match?.[1] ? `${scheme}://${match[1].toLowerCase()}${match[2] ? `:${match[2]}` : ''}` : null
}

export function liveLocator(streamId: string): string {
  return `xtream:live/${streamId}`
}

export function filmLocator(streamId: string, extension: string | null): string {
  return `xtream:movie/${streamId}.${extension ?? 'mp4'}`
}

export function episodeLocator(episodeId: string, extension: string | null): string {
  return `xtream:series/${episodeId}.${extension ?? 'mp4'}`
}

export type LiveExtension = 'm3u8' | 'ts'

/** HLS when the provider says the account may have it. Some accounts are given one of the two and no other (BUG-043). */
export function liveExtension(format: LiveFormat, allowed: readonly string[] | null): LiveExtension {
  if (format === 'AUTO') return allowed?.includes('m3u8') ? 'm3u8' : 'ts'
  return format === 'HLS' ? 'm3u8' : 'ts'
}

/** The address behind a locator, or null when it is not one: then it is an address already. */
export function resolveLocator(
  base: string,
  { username, password }: Credentials,
  locator: string,
  extension: LiveExtension,
): string | null {
  const match = /^xtream:(live|movie|series)\/([^/]*)$/.exec(locator)
  const file = match?.[2]
  if (!match || !file?.trim()) return null
  const account = `${asPathSegment(username)}/${asPathSegment(password)}`
  return `${base}/${match[1]}/${account}/${file}${match[1] === 'live' ? `.${extension}` : ''}`
}

/**
 * Panels compare the raw path, so what may stand in it unescaped has to (BUG-083). `encodeURIComponent` escapes
 * seven characters more than that.
 */
function asPathSegment(text: string): string {
  return encodeURIComponent(text).replace(/%(?:24|26|2B|2C|3B|3D|3A|40)/g, decodeURIComponent)
}
