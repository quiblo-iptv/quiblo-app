/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useCallback, useState } from 'preact/hooks'
import { useLibrary, usePlatform, useTopics } from './hooks'
import { Chip, TextField } from './parts'
import type { StringId } from './strings'
import { t } from './strings'

export const TMDB_API_KEY_URL = 'https://www.themoviedb.org/settings/api'

export interface KeyCheck {
  readonly outcome: 'idle' | 'checking' | 'accepted' | 'rejected' | 'unreachable' | 'cleared'
  readonly save: (key: string) => void
  readonly clear: () => void
}

/** What the service said about a key: `TmdbCheck` in `SettingsViewModel.kt`. */
export function useKeyCheck(): KeyCheck {
  const { titles } = useLibrary()
  const [outcome, setOutcome] = useState<KeyCheck['outcome']>('idle')
  const save = useCallback((key: string) => {
    const cleaned = key.trim()
    // The field never shows the key that is held, so saving an empty one is not a wish to be rid of it.
    if (!cleaned) return
    setOutcome('checking')
    titles.saveKey(cleaned).then(setOutcome, () => setOutcome('unreachable'))
  }, [titles])
  const clear = useCallback(() => {
    titles.clearKey().then(() => setOutcome('cleared'), () => {})
  }, [titles])
  return { outcome, save, clear }
}

const messages: Partial<Record<KeyCheck['outcome'], StringId>> = {
  checking: 'tv_settings_tmdb_checking',
  accepted: 'tv_settings_tmdb_accepted',
  rejected: 'tv_settings_tmdb_rejected',
  unreachable: 'tv_detail_refresh_unavailable',
  cleared: 'tv_settings_tmdb_cleared',
}

/** The metadata key: `TmdbKeyRow` in `TvSettingsScreen.kt`, for the settings and for the first launch alike. */
export function TmdbKeyRow({ check }: { check: KeyCheck }) {
  const { titles } = useLibrary()
  const { openOutside } = usePlatform()
  useTopics('titles', 'settings')
  const [draft, setDraft] = useState('')
  const message = messages[check.outcome] ?? (titles.hasKey ? 'web_tmdb_key_held' : null)
  const isBad = check.outcome === 'rejected' || check.outcome === 'unreachable'
  return (
    <div class="setting tmdb">
      <div class="setting-name">
        <p>{t('tv_settings_tmdb')}</p>
        <p class="detail-line">{t('tv_settings_tmdb_detail')}</p>
      </div>
      <div class="setting-value">
        <TextField value={draft} onChange={setDraft} label={t('tv_settings_tmdb_field')} />
        {/* Entered at Save, which is what comes after typing. The chip nearest to the middle of the field is another. */}
        <div class="chips" data-group>
          <Chip current label={t('tv_settings_save')} selected={false} onPress={() => check.save(draft)} />
          <Chip label={t('tv_settings_clear')} selected={false} onPress={() => { setDraft(''); check.clear() }} />
          {/* A television has nowhere to open it, and there the page this is on gives the address in words. */}
          {openOutside && <Chip label={t('tv_settings_tmdb_open')} selected={false} onPress={() => openOutside(TMDB_API_KEY_URL)} />}
          {message && <span class={`outcome ${isBad ? 'error' : ''}`} role="status">{t(message)}</span>}
        </div>
      </div>
    </div>
  )
}
