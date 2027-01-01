/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RefObject } from 'preact'
import { createContext } from 'preact'
import { useContext } from 'preact/hooks'
import type { Channel, WatchOrigin } from '../core/model'
import type { PlayRequest } from '../platform/platform'

/** What Pick for me can be asked for. Nobody is stuck for a channel in the same way. */
export type PickKind = 'VOD' | 'SERIES'

/** What can be on top of the tabs: `TvOverlay` in `TvApp.kt`. */
export type Overlay =
  | { readonly kind: 'playing'; readonly request: PlayRequest }
  | { readonly kind: 'film'; readonly channel: Channel; readonly origin: WatchOrigin }
  | { readonly kind: 'series'; readonly channel: Channel; readonly origin: WatchOrigin }
  | { readonly kind: 'pick'; readonly of: PickKind }
  | { readonly kind: 'settings' }
  | { readonly kind: 'sources' }
  | { readonly kind: 'phone' }
  | { readonly kind: 'remote-app' }

export interface Navigation {
  push(overlay: Overlay): void
  pop(): void
  replaceTop(overlay: Overlay): void
  /** A channel is played at once, among [items]; a film or a series opens its page. */
  open(items: readonly Channel[], index: number, origin: WatchOrigin): void
  /** What was playing last, for the page the player goes back to. Whoever uses it clears it. */
  readonly returned: RefObject<PlayRequest | null>
}

export const NavigationContext = createContext<Navigation>(null as unknown as Navigation)
export const useNavigation = () => useContext(NavigationContext)

export function overlayFor(items: readonly Channel[], index: number, origin: WatchOrigin): Overlay | null {
  const channel = items[index]
  if (!channel) return null
  switch (channel.kind) {
    case 'LIVE': return { kind: 'playing', request: { channel, queue: items, startAt: 0, origin } }
    case 'SERIES': return { kind: 'series', channel, origin }
    default: return { kind: 'film', channel, origin }
  }
}
