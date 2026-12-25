/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { MediaKind } from './model'

/** One entry as a provider sent it, before it is anything's neighbour. What a refresh turns into a `Channel`. */
export interface Listing {
  readonly kind: MediaKind
  readonly name: string
  readonly streamUrl: string
  readonly tvgId: string | null
  readonly logoUrl: string | null
  readonly group: string
  /** Where its category stood in the provider's own list, which the items in it do not tell. */
  readonly categoryIndex: number | null
  readonly providerStreamId: string | null
  readonly addedAt: number | null
}

/** What a listing is remembered by. The address only when there is nothing better: providers change those. */
export function stableKey(listing: { readonly tvgId: string | null; readonly streamUrl: string }): string {
  return listing.tvgId?.trim() ? listing.tvgId : listing.streamUrl
}
