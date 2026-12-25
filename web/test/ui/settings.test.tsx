// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import type { Settings } from '../../src/core/model'
import { SettingsScreen } from '../../src/ui/settings'
import { t } from '../../src/ui/strings'
import type { Held, Screen } from './fakes'
import { at, category, choose, fakeLibrary, fakePhone, fakePlatform, fakeRemote, keys, layOutInOrder, profile, show, type, walkTo } from './fakes'

beforeAll(layOutInOrder)
let screen: Screen
afterEach(() => screen.close())

const open = async (held: Held = {}, platform = fakePlatform()) => {
  screen = await show(<SettingsScreen />, { library: fakeLibrary({}, { profiles: [profile(1, 'Ada')], active: profile(1, 'Ada'), ...held }), platform })
}
const now = (): Settings => screen.library.settings.current()
const text = () => screen.root.textContent ?? ''

describe('what a person chooses', () => {
  it('reaches the store', async () => {
    await open()
    await choose(t('tv_settings_seconds', 30))
    await choose(t('tv_settings_buffer_high'))
    await choose(t('tv_settings_mbps', 4))
    await choose(t('tv_settings_script_greek'))
    expect(now()).toMatchObject({ seekSeconds: 30, bufferMode: 'HIGH', maxBitrate: 4_000_000, hiddenScripts: ['Greek'] })
    await choose(t('tv_settings_scripts_show_all_action'))
    expect(now().hiddenScripts).toEqual([])
  })

  it('offers merged categories only once titles are merged', async () => {
    await open()
    expect(text()).not.toContain(t('tv_settings_merge_categories'))
    await screen.library.settings.set('mergeDuplicateTitles', true)
    await act(async () => {})
    expect(text()).toContain(t('tv_settings_merge_categories'))
  })

  it('signs out', async () => {
    await open()
    await choose(t('tv_settings_profile_switch'))
    expect(screen.library.profiles.active()).toBeNull()
  })
})

describe('managing profiles', () => {
  const names = () => screen.library.profiles.all().map((it) => it.name)
  const whose = () => document.activeElement?.closest('[data-profile]')?.textContent

  it('comes back to the one that was edited', async () => {
    await open({ profiles: [profile(1, 'Ada'), profile(2, 'Ben')] })
    await choose(t('tv_settings_profiles_show'))
    await keys('down', 'down', 'ok', 'back')
    expect(whose()).toContain('Ben')
    expect(screen.navigation.pop).not.toHaveBeenCalled()
  })

  it('renames somebody, keeps their face, and goes back a step at a time', async () => {
    await open({ profiles: [{ ...profile(1, 'Ada'), avatar: 'beam:Ada' }] })
    const setAvatar = vi.spyOn(screen.library.profiles, 'setAvatar')
    await choose(t('tv_settings_profiles_show'))
    await choose(t('tv_settings_profiles_edit'))
    await type('Ada', 'Grace')
    await choose(t('tv_profile_save'))
    expect(names()).toEqual(['Grace'])
    expect(setAvatar).not.toHaveBeenCalled()
    expect(at()).toBe(t('tv_settings_profiles_edit'))
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })

  it('has somewhere to be when the one that was edited is gone', async () => {
    await open({ profiles: [profile(1, 'Ada'), profile(2, 'Ben')] })
    await choose(t('tv_settings_profiles_show'))
    await keys('down', 'down', 'ok')
    await choose(t('tv_profile_delete'))
    await choose(t('tv_profile_delete_confirm'))
    expect(names()).toEqual(['Ada'])
    expect(at()).toBe(t('tv_settings_profiles_hide'))
  })
})

describe('the categories', () => {
  const live = [category('News'), category('Sport'), category('Film')]
  const titles = () => screen.library.catalogue.categories('LIVE', true).map((it) => it.title)
  const enter = async () => {
    await open({ categories: { LIVE: live } })
    await walkTo(`${t('tv_settings_category_summary', 3, 0)}${t('tv_settings_category_enter')}`)
    await keys('ok')
  }

  it('are a room to enter, and Back leaves it and nothing else', async () => {
    await enter()
    expect(at()).toBe(t('tv_settings_rename_field'))
    await keys('back')
    expect(at()).toContain(t('tv_settings_category_enter'))
    expect(screen.navigation.pop).not.toHaveBeenCalled()
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })

  it('are hidden, renamed and given their name back', async () => {
    await enter()
    await choose(t('tv_settings_hide'))
    expect(screen.library.catalogue.categories('LIVE', true)[0]?.isHidden).toBe(true)
    // From *Show* back to the pencil, and past the row's buttons to the field that is under them now.
    await keys('up', 'ok', 'down', 'down', 'down')
    expect(document.activeElement?.getAttribute('role')).toBe('textbox')
    await act(async () => {
      document.activeElement?.dispatchEvent(new CustomEvent('remotetext', { bubbles: true, cancelable: true, detail: 'Headlines' }))
    })
    await choose(t('tv_settings_apply'))
    expect(screen.library.catalogue.categories('LIVE', true)[0]).toMatchObject({ title: 'News', displayTitle: 'Headlines' })
    expect(at()).toBe(t('tv_settings_rename_field'))
  })

  it('keep the focus on the one that is moved, as far as the end', async () => {
    await enter()
    await walkTo(t('tv_settings_move_down'))
    const row = () => document.activeElement?.closest<HTMLElement>('.category')?.dataset['title']
    expect(row()).toBe('News')
    await keys('ok')
    expect(titles()).toEqual(['Sport', 'News', 'Film'])
    expect(row()).toBe('News')
    await keys('ok')
    expect(titles()).toEqual(['Sport', 'Film', 'News'])
    expect(row()).toBe('News')
    expect(at()).toBe(t('tv_settings_move_up'))
  })
})

describe('what belongs to the app', () => {
  const openApp = async (held: Held = {}, platform = fakePlatform()) => {
    await open(held, platform)
    await choose(t('tv_settings_section_app'))
  }

  it('leads to the playlists and to the phone', async () => {
    await openApp({}, fakePlatform({ phone: fakePhone().link }))
    await choose(t('tv_settings_sources_manage'))
    await choose(t('tv_remote_open'))
    expect(vi.mocked(screen.navigation.push).mock.calls).toEqual([[{ kind: 'sources' }], [{ kind: 'phone' }]])
  })

  it('offers what this set can take: the app over Wi-Fi on an LG, and the keyboard where there is nothing else', async () => {
    await openApp({}, fakePlatform({ remote: fakeRemote('on', 'home').link }))
    expect(text()).toContain(t('web_remote_home_detail'))
    expect(text()).not.toContain(t('web_phone_remote'))
    await choose(t('tv_remote_open'))
    expect(screen.navigation.push).toHaveBeenCalledWith({ kind: 'remote-app' })
    await screen.close()

    await openApp()
    expect(text()).toContain(t('web_phone_remote_bluetooth'))
    expect(text()).not.toContain(t('tv_remote_app'))
  })

  it('has nothing about updates where nothing can be opened', async () => {
    await openApp()
    expect(text()).not.toContain(t('tv_settings_updates'))
    // Where to get a key is something to read there, and not to press.
    const pressable = Array.from(screen.root.querySelectorAll('[data-f]')).map((it) => it.textContent)
    expect(pressable).not.toContain(t('tv_settings_tmdb_open'))
    expect(text()).toContain('themoviedb.org/settings/api')
  })

  it('switches the check on launch off, and checks when asked', async () => {
    const request = vi.fn(async () => ({ status: 200, url: '', text: async () => '{"tag_name":"v0.39.0","assets":[{"name":"quiblo-desktop-v0.39.0-linux.deb"}]}' }))
    const openOutside = vi.fn()
    await openApp({}, fakePlatform({ request, openOutside }))
    await walkTo(t('tv_settings_on'))
    await walkTo(t('tv_settings_off'))
    await keys('ok')
    expect(now().checkUpdates).toBe(false)
    expect(request).not.toHaveBeenCalled()
    await choose(t('tv_settings_update_check'))
    expect(text()).toContain(t('tv_settings_update_available', '0.39.0'))
    await choose(t('tv_update_now'))
    expect(openOutside).toHaveBeenCalledOnce()
  })

  it('takes a key, never shows it, and forgets it', async () => {
    await openApp()
    await choose(t('tv_settings_save'))
    expect(screen.library.titles.hasKey).toBe(false)
    await type(t('tv_settings_tmdb_field'), 'a-key')
    await choose(t('tv_settings_save'))
    expect(text()).toContain(t('tv_settings_tmdb_accepted'))
    await choose(t('tv_settings_clear'))
    expect(screen.library.titles.hasKey).toBe(false)
    expect(text()).not.toContain('a-key')
  })

  it('shows the licences when asked', async () => {
    await openApp()
    expect(text()).not.toContain('mpegts.js')
    await choose(t('tv_settings_licenses_show'))
    expect(text()).toContain('mpegts.js')
    await keys('down')
    expect(at()).toContain('Preact')
  })
})
