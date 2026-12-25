// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeAll, describe, expect, it } from 'vitest'
import { ProfileScreen } from '../../src/ui/profiles'
import { LONG_PRESS_EVENT } from '../../src/ui/remote'
import { act } from 'preact/test-utils'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { at, choose, fakeLibrary, keys, layOutInOrder, profile, show, type, walkTo } from './fakes'

beforeAll(layOutInOrder)
let screen: Screen
afterEach(() => screen.close())

const hold = () => act(async () => { document.activeElement?.dispatchEvent(new CustomEvent(LONG_PRESS_EVENT)) })
const names = () => screen.library.profiles.all().map((it) => it.name)

describe('who is watching', () => {
  it('adds somebody and lets them in', async () => {
    screen = await show(<ProfileScreen />)
    expect(screen.root.textContent).toContain(t('tv_profile_welcome'))
    await choose(t('tv_profile_add'))
    expect(at()).toBe(t('tv_profile_name'))
    await choose(t('tv_profile_save'))
    expect(names()).toEqual([])
    await type(t('tv_profile_name'), 'Ada')
    await choose(t('tv_profile_save'))
    expect(names()).toEqual(['Ada'])
    expect(screen.library.profiles.active()?.name).toBe('Ada')
    expect(screen.library.profiles.active()?.avatar).toBeTruthy()
  })

  it('says so when the name is somebody else\'s', async () => {
    screen = await show(<ProfileScreen />, { library: fakeLibrary({}, { profiles: [profile(1, 'Ada')] }) })
    await choose(t('tv_profile_add'))
    await type(t('tv_profile_name'), 'Ada')
    await choose(t('tv_profile_save'))
    expect(screen.root.textContent).toContain(t('web_profile_name_taken'))
    await keys('back')
    expect(at()).toContain('Ada')
  })

  it('lets a guest in', async () => {
    screen = await show(<ProfileScreen />)
    await walkTo(t('tv_profile_guest'))
    await keys('ok')
    expect(screen.library.profiles.active()?.isGuest).toBe(true)
  })

  it('asks before it deletes, and keeps with the first answer and with Back', async () => {
    screen = await show(<ProfileScreen />, { library: fakeLibrary({}, { profiles: [profile(1, 'Ada'), profile(2, 'Ben')] }) })
    await hold()
    await choose(t('tv_profile_delete'))
    expect(screen.root.textContent).toContain(t('tv_profile_delete_title', 'Ada'))
    expect(at()).toBe(t('tv_profile_keep'))
    await keys('ok')
    await choose(t('tv_profile_delete'))
    await keys('back')
    expect(names()).toEqual(['Ada', 'Ben'])
    await choose(t('tv_profile_delete'))
    await choose(t('tv_profile_delete_confirm'))
    expect(names()).toEqual(['Ben'])
    expect(at()).toContain('Ben')
  })
})
