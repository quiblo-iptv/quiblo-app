/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useContext, useRef, useState } from 'preact/hooks'
import type { Storage } from '../core/library'
import { BackButton } from './back'
import { AppContext, useLibrary, usePlatform, useRemote, useTopics } from './hooks'
import { Scroller } from './lists'
import { useFocusOn } from './pages'
import { Chip, FocusRow } from './parts'
import { PhoneSetup } from './phone'
import { AddSourceForm, sourceOf, useSourceWork } from './sources'
import { t } from './strings'
import { TMDB_API_KEY_URL, TmdbKeyRow, useKeyCheck } from './tmdb-key'

/** What was agreed to, as in `ConsentStore.kt`. Raising the version asks everybody again. */
export const TERMS_VERSION = 1
const ACCEPTED_VERSION = 'accepted_terms_version'

export async function needsConsent(storage: Storage): Promise<boolean> {
  try {
    const accepted = await storage.get<number>(ACCEPTED_VERSION)
    return typeof accepted !== 'number' || accepted < TERMS_VERSION
  } catch {
    // Asking twice is a small thing. Never asking is not.
    return true
  }
}

type ConsentPage = 'what' | 'terms' | 'playlist' | 'metadata'
type Entry = 'none' | 'phone' | 'typed'

/**
 * What this app is, what is being agreed to, the playlist it needs and the key that describes it: the first launch
 * (`TvConsentScreen.kt`). There is no button to decline, and Back goes one page back.
 */
export function Consent({ onAccepted }: { onAccepted: () => void }) {
  const library = useLibrary()
  const platform = usePlatform()
  const { storage } = useContext(AppContext)
  const [page, setPage] = useState<ConsentPage>('what')
  const [entry, setEntry] = useState<Entry>('none')
  const { work, follow, dismiss, fail } = useSourceWork()
  const check = useKeyCheck()
  const hasAccepted = useRef(false)

  const accept = () => {
    if (hasAccepted.current) return
    hasAccepted.current = true
    // Storage that fails is no reason to keep anybody out. They are asked again the next time.
    storage.set(ACCEPTED_VERSION, TERMS_VERSION).then(onAccepted, onAccepted)
  }
  // Somebody who gave the key on their phone has already answered the last page.
  const playlistDone = () => (library.titles.hasKey ? accept() : setPage('metadata'))

  const layer = useRemote<HTMLDivElement>((key) => {
    if (key !== 'back') return false
    if (page === 'what') platform.exit?.()
    else if (page === 'terms') setPage('what')
    else if (page === 'metadata') setPage('playlist')
    else if (work.kind !== 'idle') dismiss()
    else if (entry !== 'none') setEntry('none')
    else setPage('terms')
    return true
  })
  const branch = page === 'playlist' ? `${page}-${work.kind}-${entry}` : page
  useFocusOn(layer, branch)

  const playlist = () => {
    if (work.kind === 'working') {
      return <div class="loading-line"><div class="wheel" role="status" /><p>{t('tv_sources_working')}</p></div>
    }
    if (work.kind === 'added') {
      return (
        <Outcome message={t('tv_sources_added', work.count)}>
          <FocusRow first onPress={playlistDone}>{t('tv_consent_start')}</FocusRow>
        </Outcome>
      )
    }
    if (work.kind === 'failed') {
      return (
        <Outcome message={t('tv_sources_failed')}>
          {/* Back to where it was filled in: the phone for a phone, the form for the form. */}
          <FocusRow first onPress={dismiss}>{t('tv_consent_playlist_retry')}</FocusRow>
          <FocusRow onPress={playlistDone}>{t('tv_consent_playlist_skip')}</FocusRow>
        </Outcome>
      )
    }
    if (entry === 'phone') {
      return (
        <PhoneSetup
          onTypeInstead={() => setEntry('typed')}
          onForm={(form) => {
            if (form.tmdbKey.trim()) check.save(form.tmdbKey)
            if (!form.url.trim()) setPage('metadata')
            // The code is spent, so a form that is not whole has to lead somewhere too.
            else if (!follow(library.sources.add(sourceOf(form)))) fail()
          }}
        />
      )
    }
    if (entry === 'typed') {
      return (
        <div class="consent-form">
          <AddSourceForm
            onSubmit={(form) => follow(library.sources.add(form))} onCancel={() => setEntry('none')}
            cancelLabel={t('tv_consent_playlist_not_now')}
          />
        </div>
      )
    }
    return (
      <div class="chips">
        {platform.phone && <Chip first selected label={t('tv_consent_playlist_phone')} onPress={() => setEntry('phone')} />}
        <Chip
          first={!platform.phone} selected={!platform.phone} label={t('tv_consent_playlist_add')}
          onPress={() => setEntry('typed')}
        />
        <Chip selected={false} label={t('tv_consent_playlist_skip')} onPress={playlistDone} />
      </div>
    )
  }

  return (
    <div ref={layer} class="layer consent" data-layer tabIndex={-1}>
      {page !== 'what' && <BackButton />}
      <Scroller key={branch}>
        {page === 'what' && (
          <>
            <h1>{t('tv_consent_what_title')}</h1>
            <p class="body">{t('tv_consent_what_body')}</p>
            <div class="chips"><Chip first selected label={t('tv_consent_next')} onPress={() => setPage('terms')} /></div>
          </>
        )}
        {page === 'terms' && (
          <>
            <h1>{t('tv_consent_terms_title')}</h1>
            {/* Only an app that can open the releases page asks it anything (AC-UPD-07). */}
            <p class="body">{t(platform.openOutside ? 'tv_consent_terms_body' : 'web_consent_terms_body_no_updates')}</p>
            <p class="footnote">{t('tv_consent_terms_link')}</p>
            <div class="chips"><Chip first selected label={t('tv_consent_next')} onPress={() => setPage('playlist')} /></div>
          </>
        )}
        {page === 'playlist' && (
          <>
            <h1>{t('tv_consent_playlist_title')}</h1>
            {/* The code and what goes with it are as high as the screen, and this was read on the way to them. */}
            {!(entry === 'phone' && work.kind === 'idle') && <p class="body">{t('tv_consent_playlist_body')}</p>}
            {playlist()}
          </>
        )}
        {page === 'metadata' && (
          <>
            <h1>{t('tv_consent_metadata_title')}</h1>
            <p class="body">{t('tv_consent_metadata_body')}</p>
            <p class="address">{TMDB_API_KEY_URL}</p>
            <TmdbKeyRow check={check} />
            <LeaveChip onPress={accept} />
          </>
        )}
      </Scroller>
    </div>
  )
}

/** The way out of the last page, which says *skip* until there is a key. */
function LeaveChip({ onPress }: { onPress: () => void }) {
  const { titles } = useLibrary()
  useTopics('titles', 'settings')
  return (
    <div class="chips">
      <Chip first selected label={t(titles.hasKey ? 'tv_consent_start' : 'tv_consent_metadata_skip')} onPress={onPress} />
    </div>
  )
}

function Outcome({ message, children }: { message: string; children: ComponentChildren }) {
  return <><p class="body">{message}</p><div class="form-buttons wide">{children}</div></>
}
