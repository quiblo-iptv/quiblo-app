/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { createBrowserPlatform } from './browser'
import { createDesktopPlatform } from './desktop'
import type { Platform } from './platform'
import { createTizenPlatform } from './tizen'
import { createWebosPlatform } from './webos'

/** The machine this is, told by what it leaves on the page before the app starts. */
export function createPlatform(): Promise<Platform> {
  const machine = window as unknown as Record<string, unknown>
  if (machine.__TAURI_INTERNALS__) return createDesktopPlatform()
  if (machine.PalmSystem || machine.webOS) return createWebosPlatform()
  if (machine.tizen) return createTizenPlatform()
  return createBrowserPlatform()
}
