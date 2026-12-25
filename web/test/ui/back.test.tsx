// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, expect, it, vi } from 'vitest'
import { FilmScreen } from '../../src/ui/film'
import { Page } from '../../src/ui/pages'
import { Dialog, FocusRow, TextField } from '../../src/ui/parts'
import { PlayerScreen } from '../../src/ui/player'
import { ProfileScreen } from '../../src/ui/profiles'
import { Shell } from '../../src/ui/shell'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { channel, choose, fakeLibrary, fakePlatform, keys, layOutInOrder, profile, show, walkTo } from './fakes'

const desk = { platform: fakePlatform({ hasNoBackKey: true }) }

beforeAll(layOutInOrder)
let screen: Screen
afterEach(() => screen.close())

const button = () => screen.root.querySelector<HTMLElement>(`.back-button[aria-label="${t('player_back')}"]`)
const click = () => act(async () => { button()?.click() })

it('is there for a mouse, and not on a television', async () => {
  screen = await show(<Page onBack={() => {}} branch="">words</Page>)
  expect(button()).toBeNull()
  await screen.close()
  screen = await show(<Page onBack={() => {}} branch="">words</Page>, desk)
  expect(button()).not.toBeNull()
})

it('leaves the page, and is out of the reach of the arrows', async () => {
  const onBack = vi.fn()
  screen = await show(<Page onBack={onBack} branch=""><FocusRow onPress={() => {}}>one</FocusRow></Page>, desk)
  await keys('up', 'left', 'down', 'right')
  expect(document.activeElement?.textContent).toBe('one')
  await click()
  expect(onBack).toHaveBeenCalledOnce()
})

it('leaves the page and not only the field that is being filled in', async () => {
  const onBack = vi.fn()
  screen = await show(<Page onBack={onBack} branch=""><TextField label="Name" value="" onChange={() => {}} /></Page>, desk)
  await keys('ok')
  expect(document.activeElement).toBeInstanceOf(HTMLInputElement)
  await click()
  expect(onBack).toHaveBeenCalledOnce()
})

it('closes what is in front of the page first', async () => {
  const [onBack, onClose] = [vi.fn(), vi.fn()]
  screen = await show((
    <Page onBack={onBack} branch=""><Dialog title="Sure?" onBack={onClose}><FocusRow onPress={() => {}}>yes</FocusRow></Dialog></Page>
  ), desk)
  await click()
  expect([onClose.mock.calls.length, onBack.mock.calls.length]).toEqual([1, 0])
})

it('goes to Home from a tab, and is not on Home, where there is nothing behind', async () => {
  screen = await show(<Shell profile={profile(1, 'Somebody')} onSwitchProfile={() => {}} onExit={null} />, desk)
  expect(button()).toBeNull()
  // The first only puts the focus on the bar.
  await keys('right', 'right')
  expect(screen.root.querySelector('.selected')?.textContent).toBe(t('tv_tab_search'))
  await click()
  expect(screen.root.querySelector('.selected')?.textContent).toBe(t('tv_tab_for_you'))
  expect(button()).toBeNull()
})

it('leaves a film’s page', async () => {
  screen = await show(<FilmScreen channel={channel(1, 'A film')} origin="ROW" />, desk)
  await click()
  expect(screen.navigation.pop).toHaveBeenCalledOnce()
})

it('leaves the player with one click, which is not a pause', async () => {
  const engine = {
    state: {
      status: 'ready', wantsToPlay: true, position: 0, duration: 60_000, audioTracks: [], audioTrack: null, textTracks: [],
      textTrack: null, fault: null, attempt: 0, video: null,
    },
    cues: [], subscribe: () => () => {}, configure: vi.fn(), load: vi.fn(), play: vi.fn(), pause: vi.fn(), seek: vi.fn(),
    stop: vi.fn(), selectAudio: vi.fn(), selectText: vi.fn(), setAspect: vi.fn(), destroy: vi.fn(),
  }
  const platform = fakePlatform({ hasNoBackKey: true, createEngine: () => engine as never })
  const library = fakeLibrary({ playback: { addresses: async () => ['http://example.invalid/1'] } }, { settings: { ambientPlayer: false } })
  screen = await show(<PlayerScreen request={{ channel: channel(1, 'A film'), startAt: 0, origin: 'ROW' }} />, { library, platform })
  await keys('down')
  await click()
  expect(screen.navigation.pop).toHaveBeenCalledOnce()
  expect(engine.pause).not.toHaveBeenCalled()
})

it('is not on the question of who is watching, but on what is opened from it', async () => {
  screen = await show(<ProfileScreen />, desk)
  expect(button()).toBeNull()
  await walkTo(t('tv_profile_add'))
  await choose(t('tv_profile_add'))
  await click()
  expect(button()).toBeNull()
})
