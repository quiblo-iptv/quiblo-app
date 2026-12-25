/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RemoteKey } from './platform'

/** `event.key` on a desk. Letters are left alone: they are for typing, and typing on a chosen field fills it in. */
const DESK: Readonly<Record<string, RemoteKey>> = {
  ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right', Enter: 'ok',
  Escape: 'back', Backspace: 'back', BrowserBack: 'back', GoBack: 'back',
  MediaPlayPause: 'playPause', MediaPlay: 'play', MediaPause: 'pause', MediaStop: 'stop',
  MediaTrackNext: 'next', MediaTrackPrevious: 'previous', MediaFastForward: 'forward', MediaRewind: 'rewind',
  PageUp: 'channelUp', PageDown: 'channelDown', ChannelUp: 'channelUp', ChannelDown: 'channelDown', Info: 'info',
}

/** `event.keyCode` on both makes of television, whose remotes give half of their keys no name. */
const TELEVISION: Readonly<Record<number, RemoteKey>> = {
  13: 'ok', 37: 'left', 38: 'up', 39: 'right', 40: 'down', 415: 'play', 19: 'pause', 413: 'stop', 412: 'rewind',
  417: 'forward', 457: 'info',
}

const LG: Readonly<Record<number, RemoteKey>> = { ...TELEVISION, 461: 'back', 33: 'channelUp', 34: 'channelDown' }

const SAMSUNG: Readonly<Record<number, RemoteKey>> = {
  ...TELEVISION, 10009: 'back', 10252: 'playPause', 10232: 'previous', 10233: 'next', 427: 'channelUp', 428: 'channelDown',
}

export function deskKey(event: KeyboardEvent): RemoteKey | null {
  // Alt and an arrow is the browser's, Ctrl and a digit is a tab, and a word being composed is nobody's yet.
  if (event.ctrlKey || event.altKey || event.metaKey || event.isComposing) return null
  if (event.key === 'Backspace' && isTyping(event)) return null
  return /^\d$/.test(event.key) ? (event.key as RemoteKey) : DESK[event.key] ?? null
}

export const lgKey = (event: KeyboardEvent): RemoteKey | null => LG[event.keyCode] ?? deskKey(event)

export const samsungKey = (event: KeyboardEvent): RemoteKey | null => SAMSUNG[event.keyCode] ?? deskKey(event)

function isTyping(event: KeyboardEvent): boolean {
  const at = event.target
  return at instanceof HTMLInputElement || at instanceof HTMLTextAreaElement || (at instanceof HTMLElement && at.isContentEditable)
}
