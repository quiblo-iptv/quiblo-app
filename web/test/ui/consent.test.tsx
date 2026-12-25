// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { Consent, needsConsent } from '../../src/ui/consent'
import { forgetPhone } from '../../src/ui/phone'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { at, choose, fakeLibrary, fakePhone, fakePlatform, keys, layOutInOrder, memoryStorage, show, type } from './fakes'

beforeAll(layOutInOrder)
beforeEach(forgetPhone)
let screen: Screen
afterEach(() => screen.close())

const heading = () => screen.root.querySelector('h1')?.textContent

describe('the first launch', () => {
  it('is passed with OK alone, without a playlist and without a key', async () => {
    const accepted = vi.fn()
    screen = await show(<Consent onAccepted={accepted} />)
    expect(await needsConsent(screen.storage)).toBe(true)
    await keys('ok', 'ok')
    expect(heading()).toBe(t('tv_consent_playlist_title'))
    await choose(t('tv_consent_playlist_skip'))
    expect(at()).toBe(t('tv_consent_metadata_skip'))
    await keys('ok')
    expect(accepted).toHaveBeenCalledOnce()
    expect(await needsConsent(screen.storage)).toBe(false)
  })

  it('goes one page back with Back, and leaves the app from the first', async () => {
    const exit = vi.fn()
    screen = await show(<Consent onAccepted={vi.fn()} />, { platform: fakePlatform({ exit }) })
    await keys('ok', 'ok')
    await choose(t('tv_consent_playlist_skip'))
    for (const title of ['tv_consent_playlist_title', 'tv_consent_terms_title', 'tv_consent_what_title'] as const) {
      await keys('back')
      expect(heading()).toBe(t(title))
    }
    expect(exit).not.toHaveBeenCalled()
    await keys('back')
    expect(exit).toHaveBeenCalledOnce()
  })

  it('lets somebody in whose storage does not work', async () => {
    const storage = { ...memoryStorage(), get: () => Promise.reject(new Error('no')), set: () => Promise.reject(new Error('no')) }
    expect(await needsConsent(storage)).toBe(true)
    const accepted = vi.fn()
    screen = await show(<Consent onAccepted={accepted} />, { storage })
    await keys('ok', 'ok')
    await choose(t('tv_consent_playlist_skip'))
    await keys('ok')
    expect(accepted).toHaveBeenCalledOnce()
  })

  it('refuses half an account and takes a whole one', async () => {
    const library = fakeLibrary()
    const add = vi.spyOn(library.sources, 'add')
    screen = await show(<Consent onAccepted={vi.fn()} />, { library })
    await keys('ok', 'ok')
    await choose(t('tv_consent_playlist_add'))
    await type(t('tv_sources_url'), 'http://example.invalid')
    await type(t('tv_sources_username'), 'someone')
    await choose(t('tv_sources_save'))
    expect(screen.root.textContent).toContain(t('tv_sources_incomplete'))
    expect(add).not.toHaveBeenCalled()
    await type(t('tv_sources_password'), 'secret')
    expect(screen.root.innerHTML).not.toContain('secret')
    await choose(t('tv_sources_save'))
    expect(add).toHaveBeenCalledOnce()
    expect(at()).toBe(t('tv_consent_start'))
  })

  it('goes back to the form when the provider did not answer', async () => {
    const library = fakeLibrary({ sources: { add: () => Promise.resolve({ ok: false, error: 'unreachable' }) } })
    screen = await show(<Consent onAccepted={vi.fn()} />, { library })
    await keys('ok', 'ok')
    await choose(t('tv_consent_playlist_add'))
    await type(t('tv_sources_url'), 'http://example.invalid/list.m3u')
    await choose(t('tv_sources_save'))
    expect(screen.root.textContent).toContain(t('tv_sources_failed'))
    await keys('ok')
    expect(at()).toBe(t('tv_sources_name'))
  })

  it('offers the phone only where one can be listened to', async () => {
    screen = await show(<Consent onAccepted={vi.fn()} />)
    await keys('ok', 'ok')
    expect(screen.root.textContent).not.toContain(t('tv_consent_playlist_phone'))
    expect(at()).toBe(t('tv_consent_playlist_add'))
  })

  it('takes the playlist and the key from the phone, and asks for neither again', async () => {
    const phone = fakePhone()
    const accepted = vi.fn()
    screen = await show(<Consent onAccepted={accepted} />, { platform: fakePlatform({ phone: phone.link }) })
    await keys('ok', 'ok', 'ok')
    expect(phone.purposes).toEqual(['setup'])
    expect(screen.root.querySelector('.qr path')).not.toBeNull()
    // There is no room for both, and it was read a moment ago.
    expect(screen.root.textContent).not.toContain(t('tv_consent_playlist_body').slice(0, 20))
    const form = { name: 'Home', url: 'http://example.invalid', username: '', password: '', tmdbKey: 'a-key' }
    const { handlers } = phone
    // Sent twice by an impatient thumb.
    await act(async () => { handlers?.onSetup?.(form); handlers?.onSetup?.(form) })
    expect(screen.library.sources.all().map((it) => it.name)).toEqual(['Home'])
    expect(screen.library.titles.hasKey).toBe(true)
    await keys('ok')
    expect(accepted).toHaveBeenCalledOnce()
  })
})
