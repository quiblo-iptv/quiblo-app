/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { decodeSubtitle } from '../core/subtitles'
import { HtmlEngine } from '../player/html-engine'
import { requestByFetch } from './http'
import { lgKey } from './keys'
import type { Platform } from './platform'

/**
 * LG's televisions.
 *
 * Nothing keeps the screen awake here because nothing has to: the set's screen saver does not come up over a video
 * that is playing, and LG gives an app no way of asking.
 */
export async function createWebosPlatform(): Promise<Platform> {
  return {
    kind: 'webos',
    version: `Quiblo/${__VERSION__} (webOS)`,
    request: requestByFetch,
    createEngine: (host) => new HtmlEngine(host, { playsEverything: true, decode: decodeSubtitle }),
    remoteKey: lgKey,
    exit: () => {
      // The one asks before it leaves, on sets that do that. The other is there without LG's library.
      const { webOS } = window as unknown as { webOS?: { platformBack?: () => void } }
      if (webOS?.platformBack) webOS.platformBack()
      else window.close()
    },
  }
}
