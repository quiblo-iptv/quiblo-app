/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { SettingsStore } from './library'
import type { Settings } from './model'
import type { Context, ProfileStore } from './profileData'

/** Ported from `PlayerSettingsRepository.kt` and `PlayerSettingsStore.kt`. Each person has their own (Amendment 12). */
export const DEFAULTS: Settings = {
  seekSeconds: 10,
  bufferMode: 'BALANCED',
  maxBitrate: null,
  autoNextSeconds: 5,
  subtitleStyle: { textSize: 'MEDIUM', textColor: 'WHITE', background: 'BLACK', backgroundOpacity: 'SOLID' },
  hiddenTabs: [],
  hiddenScripts: [],
  showLiveInSearch: false,
  mergeDuplicateTitles: false,
  mergeCategories: false,
  ambientPlayer: true,
  checkUpdates: true,
}

const TABS = 4
const RECORD = 'app'

/** These change what the catalogue holds for this person, and not only how it is drawn. */
const CATALOGUE_KEYS: ReadonlySet<keyof Settings> =
  new Set(['hiddenScripts', 'mergeDuplicateTitles', 'mergeCategories'])

export function createSettings({ storage, events }: Context, store: ProfileStore) {
  let checkUpdates = DEFAULTS.checkUpdates
  let source: Partial<Settings> | null = null
  let current = DEFAULTS

  const settings: SettingsStore = {
    current() {
      const stored = store.get('settings')
      if (stored !== source || current.checkUpdates !== checkUpdates) {
        source = stored
        current = {
          ...DEFAULTS,
          ...stored,
          // One shelf with every copy of everything on it is nobody's wish, so the one needs the other.
          mergeCategories: Boolean(stored.mergeCategories && stored.mergeDuplicateTitles),
          checkUpdates,
        }
      }
      return current
    },
    async set(key, value) {
      events.emit('settings')
      if (key === 'checkUpdates') {
        checkUpdates = value as boolean
        return storage.set(RECORD, { checkUpdates })
      }
      if (CATALOGUE_KEYS.has(key)) events.emit('catalogue', 'categories')
      return store.put('settings', { ...store.get('settings'), [key]: value })
    },
    async setTabHidden(tab, hidden) {
      const before = settings.current().hiddenTabs
      const after = before.filter((it) => it !== tab).concat(hidden ? tab : [])
      // One of them stays, or there would be nowhere to go from Home.
      if (after.length >= TABS || after.length === before.length) return
      await settings.set('hiddenTabs', after)
    },
  }

  return {
    settings,
    async open() {
      checkUpdates = (await storage.get<{ checkUpdates: boolean }>(RECORD))?.checkUpdates ?? checkUpdates
    },
  }
}
