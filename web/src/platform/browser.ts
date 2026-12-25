/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { decodeSubtitle } from '../core/subtitles'
import { HtmlEngine } from '../player/html-engine'
import { requestByFetch } from './http'
import { deskKey } from './keys'
import type { Platform } from './platform'

/** A page in a browser, for developing: a provider that allows no other site's pages cannot be used from it. */
export async function createBrowserPlatform(): Promise<Platform> {
  return {
    kind: 'browser',
    version: `Quiblo/${__VERSION__} (browser)`,
    hasNoBackKey: true,
    request: requestByFetch,
    createEngine: (host) => new HtmlEngine(host, { decode: decodeSubtitle }),
    remoteKey: deskKey,
    keepAwake: screenLock(),
    openOutside: (url) => { window.open(url, '_blank', 'noopener') },
  }
}

interface Sentinel {
  release(): Promise<void>
}

/** The browser takes its lock back whenever the page is covered, so it is asked for again when it is not. */
export function screenLock(): (on: boolean) => void {
  const { wakeLock } = navigator as unknown as { wakeLock?: { request(type: 'screen'): Promise<Sentinel> } }
  let isWanted = false
  let held: Sentinel | null = null
  const update = async () => {
    if (!isWanted) {
      const last = held
      held = null
      return void last?.release().catch(() => undefined)
    }
    if (document.hidden || !wakeLock) return
    const lock = await wakeLock.request('screen').catch(() => null)
    if (!isWanted) return void lock?.release().catch(() => undefined)
    const last = held
    held = lock
    void last?.release().catch(() => undefined)
  }
  document.addEventListener('visibilitychange', () => { if (isWanted) void update() })
  return (on) => {
    if (on === isWanted) return
    isWanted = on
    void update()
  }
}
