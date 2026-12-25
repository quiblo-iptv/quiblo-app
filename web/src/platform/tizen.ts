/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { decodeSubtitle } from '../core/subtitles'
import { AvplayEngine } from '../player/avplay-engine'
import { HtmlEngine } from '../player/html-engine'
import { requestByFetch } from './http'
import { samsungKey } from './keys'
import type { Platform } from './platform'

interface Samsung {
  readonly tizen?: {
    readonly tvinputdevice?: { registerKey(name: string): void }
    readonly application?: { getCurrentApplication(): { exit(): void } }
  }
  readonly webapis?: {
    readonly avplay?: unknown
    readonly appcommon?: {
      readonly AppCommonScreenSaverState: { readonly SCREEN_SAVER_ON: number; readonly SCREEN_SAVER_OFF: number }
      setScreenSaver(state: number, onDone?: () => void, onError?: () => void): void
    }
  }
}

/** The set keeps these for itself until an app asks for them. The arrows, OK and Back are never kept. */
const KEYS = [
  'MediaPlayPause', 'MediaPlay', 'MediaPause', 'MediaStop', 'MediaRewind', 'MediaFastForward', 'MediaTrackPrevious',
  'MediaTrackNext', 'ChannelUp', 'ChannelDown', 'Info', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
]

/** Samsung's televisions. The keys need `http://tizen.org/privilege/tv.inputdevice` in the app's manifest. */
export async function createTizenPlatform(): Promise<Platform> {
  const { tizen, webapis } = window as unknown as Samsung
  KEYS.forEach((name) => {
    // One at a time: a remote without a key refuses it, and would refuse the whole list with it.
    try {
      tizen?.tvinputdevice?.registerKey(name)
    } catch {
      // A remote without it.
    }
  })

  return {
    kind: 'tizen',
    version: `Quiblo/${__VERSION__} (Tizen)`,
    request: requestByFetch,
    // Samsung's emulator and its oldest sets have the page's player and not the set's.
    createEngine: (host) =>
      webapis?.avplay ? new AvplayEngine(host, { decode: decodeSubtitle }) : new HtmlEngine(host, { decode: decodeSubtitle }),
    remoteKey: samsungKey,
    exit: () => { tizen?.application?.getCurrentApplication().exit() },
    keepAwake: (on) => {
      const common = webapis?.appcommon
      if (!common) return
      const { SCREEN_SAVER_OFF, SCREEN_SAVER_ON } = common.AppCommonScreenSaverState
      try {
        common.setScreenSaver(on ? SCREEN_SAVER_OFF : SCREEN_SAVER_ON, () => undefined, () => undefined)
      } catch {
        // The film matters more than the screen saver over it.
      }
    },
  }
}
