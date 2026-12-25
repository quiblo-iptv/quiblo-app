/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { KeyState, RemoteKey } from './platform'

/** What a phone presses, as `deskKey` reads it. */
export const PHONE_KEYS: Partial<Record<RemoteKey, string>> = {
  up: 'ArrowUp',
  down: 'ArrowDown',
  left: 'ArrowLeft',
  right: 'ArrowRight',
  ok: 'Enter',
  back: 'Escape',
  playPause: 'MediaPlayPause',
  rewind: 'MediaRewind',
  forward: 'MediaFastForward',
  channelUp: 'ChannelUp',
  channelDown: 'ChannelDown',
}

/** A press as a keyboard's own, with its beginning and its end, so that one held on the phone is held here. */
export function press(key: RemoteKey, state: KeyState): void {
  const name = PHONE_KEYS[key]
  const target = document.activeElement ?? document.body
  target.dispatchEvent(new KeyboardEvent(state === 'up' ? 'keyup' : 'keydown', {
    key: name, code: name, repeat: state === 'repeat', bubbles: true, cancelable: true,
  }))
}
