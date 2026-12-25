// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { forgetPhone, PhoneRemoteScreen, qrPath } from '../../src/ui/phone'
import { SourcesScreen } from '../../src/ui/sources'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { at, choose, fakeLibrary, fakePhone, fakePlatform, keys, layOutInOrder, show, source, type, walkTo } from './fakes'

beforeAll(layOutInOrder)
beforeEach(forgetPhone)
let screen: Screen
afterEach(() => screen.close())

describe('the playlists', () => {
  it('edits an account and never shows its password', async () => {
    const library = fakeLibrary({ sources: { username: async () => 'someone' } }, { sources: [source(1, 'Home')] })
    const edit = vi.spyOn(library.sources, 'edit')
    screen = await show(<SourcesScreen />, { library })
    await choose(t('tv_sources_edit'))
    expect(screen.root.textContent).toContain('someone')
    expect(screen.root.textContent).toContain(t('tv_sources_password_keep'))
    await choose(t('tv_sources_live_format_ts'))
    await choose(t('tv_sources_edit_save'))
    expect(edit).toHaveBeenCalledWith(
      1, { name: 'Home', url: 'http://example.invalid:8080', username: 'someone', password: '' }, 'TS',
    )
    expect(screen.root.textContent).toContain(t('tv_sources_added', 3))
  })

  it('stays in a form that was refused', async () => {
    screen = await show(<SourcesScreen />)
    await choose(t('tv_sources_add'))
    await choose(t('tv_sources_save'))
    expect(screen.root.textContent).toContain(t('tv_sources_incomplete'))
    await type(t('tv_sources_url'), 'http://example.invalid/list.m3u')
    await choose(t('tv_sources_save'))
    expect(screen.library.sources.all()).toHaveLength(1)
  })

  it('goes back from the form to the list and from the list to the settings', async () => {
    screen = await show(<SourcesScreen />)
    await choose(t('tv_sources_add'))
    await keys('back')
    expect(at()).toBe(t('tv_sources_add'))
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })

  it('keeps the focus when what had it goes away', async () => {
    screen = await show(<SourcesScreen />, { library: fakeLibrary({}, { sources: [source(1, 'Home')] }) })
    await choose(t('tv_sources_refresh'))
    await choose(t('tv_sources_added', 3))
    expect(at()).toBe(t('tv_sources_add'))
    await choose(t('tv_sources_delete'))
    expect(screen.library.sources.all()).toHaveLength(0)
    expect(at()).toBe(t('tv_sources_add'))
  })

  it('can be left while a source is being read', async () => {
    const library = fakeLibrary({ sources: { refresh: () => new Promise(() => {}) } }, { sources: [source(1, 'Home')] })
    screen = await show(<SourcesScreen />, { library })
    await choose(t('tv_sources_refresh'))
    expect(screen.root.textContent).toContain(t('tv_sources_working'))
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })
})

describe('the phone', () => {
  it('is listened to for as long as its code is on the screen', async () => {
    const phone = fakePhone()
    screen = await show(<SourcesScreen />, { platform: fakePlatform({ phone: phone.link }) })
    expect(phone.purposes).toEqual([])
    await choose(t('tv_sources_add_phone'))
    expect(phone.purposes).toEqual(['setup'])
    expect(phone.stops).toBe(0)
    await keys('back')
    expect(phone.stops).toBe(1)
    expect(at()).toBe(t('tv_sources_add_phone'))
  })

  it('goes on being the remote only when it is kept', async () => {
    const phone = fakePhone()
    const platform = fakePlatform({ phone: phone.link })
    screen = await show(<PhoneRemoteScreen />, { platform })
    expect(screen.root.textContent).toContain(t('tv_setup_page_blocked'))
    await act(async () => phone.handlers?.onConnected?.())
    expect(screen.root.textContent).not.toContain(t('tv_setup_page_blocked'))
    await choose(t('web_phone_remote_keep'))
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
    await screen.close()
    expect(phone.stops).toBe(0)

    screen = await show(<PhoneRemoteScreen />, { platform })
    expect(phone.purposes).toEqual(['remote'])
    await choose(t('web_phone_remote_stop'))
    expect(phone.stops).toBe(1)
    await screen.close()

    screen = await show(<PhoneRemoteScreen />, { platform })
    await keys('back')
    await screen.close()
    expect(phone.stops).toBe(2)
  })

  it('moves the focus and fills in the field that has it', async () => {
    const phone = fakePhone()
    const platform = fakePlatform({ phone: phone.link })
    screen = await show(<PhoneRemoteScreen />, { platform })
    const { handlers } = phone
    await act(async () => handlers?.onConnected?.())
    await choose(t('web_phone_remote_keep'))
    await screen.close()
    screen = await show(<SourcesScreen />, { platform })
    await choose(t('tv_sources_add'))
    // The platform presses the keys itself, with a down and an up, so that holding OK on the phone is a long press.
    expect(handlers?.onKey).toBeUndefined()
    await keys('down')
    expect(at()).toBe(t('tv_sources_url'))
    await act(async () => handlers?.onText?.('http://example.invalid'))
    expect(at()).toBe('http://example.invalid')

    // Opened with OK first, which is what somebody with a phone in their hand does.
    await keys('ok')
    await act(async () => handlers?.onText?.(':8080'))
    expect((document.activeElement as HTMLInputElement).value).toBe('http://example.invalid:8080')
    await keys('ok', 'up')
    expect(at()).toBe('http://example.invalid:8080')
  })

  it('is let in by the system first, and nothing listens until then', async () => {
    const phone = fakePhone()
    const answers = [false, true]
    const door = { isOpen: vi.fn(async () => false), open: vi.fn(async () => answers.shift() === true) }
    const platform = fakePlatform({ phone: { ...phone.link, door } })
    screen = await show(<SourcesScreen />, { platform })
    await choose(t('tv_sources_add_phone'))
    expect(screen.root.textContent).toContain(t('web_phone_door'))
    expect(phone.purposes).toEqual([])

    await choose(t('web_phone_door_allow'))
    expect(screen.root.textContent).toContain(t('web_phone_door_refused'))
    expect(phone.purposes).toEqual([])

    await choose(t('web_phone_door_allow'))
    expect(phone.purposes).toEqual(['setup'])
    expect(screen.root.textContent).not.toContain(t('web_phone_door_allow'))
    expect(at()).toBe(t('tv_setup_type_instead'))
  })

  it('asks for nothing where it is let in already', async () => {
    const phone = fakePhone()
    const door = { isOpen: async () => true, open: vi.fn() }
    screen = await show(<PhoneRemoteScreen />, { platform: fakePlatform({ phone: { ...phone.link, door } }) })
    expect(phone.purposes).toEqual(['remote'])
    expect(door.open).not.toHaveBeenCalled()
  })

  it('has the focus on Allow when the remote is not let in, and Back leaves', async () => {
    const phone = fakePhone()
    const door = { isOpen: async () => false, open: () => new Promise<boolean>(() => {}) }
    screen = await show(<PhoneRemoteScreen />, { platform: fakePlatform({ phone: { ...phone.link, door } }) })
    expect(at()).toBe(t('web_phone_door_allow'))
    await keys('ok')
    expect(screen.root.textContent).toContain(t('web_phone_door_asking'))
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
    expect(phone.purposes).toEqual([])
  })

  it('says how a phone can be the remote where nothing can listen for one', async () => {
    screen = await show(<PhoneRemoteScreen />)
    expect(screen.root.textContent).toContain(t('web_phone_remote_bluetooth'))
    await keys('ok')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })

  it('says so when it cannot listen, and tries again', async () => {
    const link = { start: vi.fn(() => Promise.reject(new Error('no network'))), stop: vi.fn() }
    screen = await show(<PhoneRemoteScreen />, { platform: fakePlatform({ phone: link }) })
    expect(screen.root.textContent).toContain(t('web_phone_no_network'))
    await walkTo(t('tv_consent_playlist_retry'))
    await keys('ok')
    expect(link.start).toHaveBeenCalledTimes(2)
  })
})

it('draws the corners of a code inside its white border', () => {
  const { path, size } = qrPath('http://example.invalid:49152/#0123')
  expect((size - 8 - 17) % 4).toBe(0)
  // A finder pattern's upper edge is seven dark modules, and nothing is dark before it.
  expect(path.startsWith('M4 4h7v1h-7z')).toBe(true)
})
