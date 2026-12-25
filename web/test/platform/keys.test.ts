// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, describe, expect, it, vi } from 'vitest'
import { deskKey, lgKey, samsungKey } from '../../src/platform/keys'

const press = (init: KeyboardEventInit & { keyCode?: number }, at: EventTarget = document.body): KeyboardEvent => {
  const event = new KeyboardEvent('keydown', { bubbles: true, ...init })
  at.dispatchEvent(event)
  return event
}
const key = (name: string, more: KeyboardEventInit = {}) => press({ key: name, ...more })
const code = (keyCode: number) => press({ key: 'Unidentified', keyCode })

afterEach(() => { document.body.innerHTML = '' })

describe('the keys of a desk', () => {
  it.each([
    ['ArrowUp', 'up'], ['Enter', 'ok'], ['Escape', 'back'], ['Backspace', 'back'], ['PageUp', 'channelUp'],
    ['PageDown', 'channelDown'], ['MediaPlayPause', 'playPause'], ['MediaTrackNext', 'next'], ['7', '7'], ['a', null], [' ', null],
  ])('%s is %s', (name, meaning) => expect(deskKey(key(name))).toBe(meaning))

  it('leaves the rubbing out of a letter to the field, and Escape to the app', () => {
    const field = document.body.appendChild(document.createElement('input'))
    expect(deskKey(press({ key: 'Backspace' }, field))).toBeNull()
    expect(deskKey(press({ key: 'Escape' }, field))).toBe('back')
  })

  it("takes nothing that is the browser's", () => {
    expect(deskKey(key('ArrowLeft', { altKey: true }))).toBeNull()
    expect(deskKey(key('1', { ctrlKey: true }))).toBeNull()
    expect(deskKey(key('Enter', { isComposing: true }))).toBeNull()
  })
})

describe('the keys of the remotes', () => {
  it.each([
    [461, 'back'], [33, 'channelUp'], [34, 'channelDown'], [415, 'play'], [19, 'pause'], [413, 'stop'], [412, 'rewind'],
    [417, 'forward'], [13, 'ok'], [37, 'left'], [457, 'info'], [403, null],
  ])('LG %i is %s', (number, meaning) => expect(lgKey(code(number))).toBe(meaning))

  it.each([
    [10009, 'back'], [10252, 'playPause'], [415, 'play'], [19, 'pause'], [413, 'stop'], [412, 'rewind'], [417, 'forward'],
    [10232, 'previous'], [10233, 'next'], [427, 'channelUp'], [428, 'channelDown'], [40, 'down'], [457, 'info'],
    [65376, null], [65385, null],
  ])('Samsung %i is %s', (number, meaning) => expect(samsungKey(code(number))).toBe(meaning))

  it('and those of a keyboard plugged into either', () => {
    expect([lgKey(key('Escape')), samsungKey(key('5'))]).toEqual(['back', '5'])
  })
})

describe('which machine it is', () => {
  const machine = window as unknown as Record<string, unknown>
  afterEach(() => {
    for (const name of ['PalmSystem', 'webOS', 'tizen', 'webapis']) delete machine[name]
    vi.restoreAllMocks()
  })
  const create = async () => (await import('../../src/platform/index')).createPlatform()

  it('a browser when nothing else says so', async () => {
    const platform = await create()
    expect(platform.kind).toBe('browser')
    expect(platform.version).toMatch(/^Quiblo\/[\d.]+ \(browser\)$/)
    expect(platform.exit).toBeUndefined()
  })

  it("LG, left by its library's way where that is there", async () => {
    machine.PalmSystem = {}
    const platform = await create()
    expect([platform.kind, platform.keepAwake]).toEqual(['webos', undefined])
    const close = vi.spyOn(window, 'close').mockImplementation(() => {})
    platform.exit!()
    expect(close).toHaveBeenCalledTimes(1)
    const platformBack = vi.fn()
    machine.webOS = { platformBack }
    platform.exit!()
    expect([platformBack.mock.calls.length, close.mock.calls.length]).toEqual([1, 1])
  })

  it('Samsung, whose keys are asked for and whose screen saver is held off', async () => {
    const registerKey = vi.fn((name: string) => { if (name === 'Info') throw new Error('no such key') })
    const exit = vi.fn()
    const setScreenSaver = vi.fn()
    machine.tizen = { tvinputdevice: { registerKey }, application: { getCurrentApplication: () => ({ exit }) } }
    machine.webapis = { appcommon: { AppCommonScreenSaverState: { SCREEN_SAVER_ON: 1, SCREEN_SAVER_OFF: 0 }, setScreenSaver } }
    const platform = await create()
    expect(platform.kind).toBe('tizen')
    expect(registerKey.mock.calls.map(([name]) => name)).toEqual(expect.arrayContaining(['MediaPlayPause', 'ChannelUp', 'Info', '0', '9']))
    platform.keepAwake!(true)
    platform.keepAwake!(false)
    expect(setScreenSaver.mock.calls.map(([state]) => state)).toEqual([0, 1])
    platform.exit!()
    expect(exit).toHaveBeenCalled()
  })
})
