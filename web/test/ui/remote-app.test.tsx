// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { useState } from 'preact/hooks'
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import type { RemoteMemory } from '../../src/core/library'
import { TextField } from '../../src/ui/parts'
import { createReceiver } from '../../src/ui/receiver'
import { addText, eraseText } from '../../src/ui/remote'
import { RemoteAppScreen } from '../../src/ui/remote-app'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { at, choose, fakePlatform, fakeRemote, layOutInOrder, show, walkTo } from './fakes'

beforeAll(layOutInOrder)
let screen: Screen | null = null
afterEach(async () => {
  await screen?.close()
  screen = null
})

/** As when the app is opened, with what [kept] still has from the last time. */
async function opened(radio: Parameters<typeof fakeRemote>[0] = 'on', kept: { memory: RemoteMemory | null } = { memory: null }, way?: 'home') {
  const remote = fakeRemote(radio, way)
  const receiver = createReceiver(remote.link, {
    remote: async () => kept.memory,
    setRemote: async (memory) => { kept.memory = memory },
  })
  await receiver.start()
  const page = async () => { screen = await show(<RemoteAppScreen />, { receiver }) }
  const ask = (number = '012345') =>
    act(async () => remote.handlers?.onState({ question: { phone: 'Pixel', number }, connected: [] }))
  return { remote, receiver, page, ask, kept }
}
const text = () => screen?.root.textContent ?? ''

describe('Quiblo Remote', () => {
  it('turns no radio on for somebody who has no such phone, but for as long as the page is there', async () => {
    const { remote, page } = await opened()
    expect(remote.asked).toEqual([])
    await page()
    expect(remote.asked).toEqual(['open 0', 'wait true'])
    expect(screen?.root.querySelector('.qr svg')).toBeTruthy()
    await screen?.close()
    screen = null
    expect(remote.asked).toEqual(['open 0', 'wait true', 'close'])
  })

  it('shows the number, and remembers the phone it was the same on', async () => {
    const { remote, page, ask, kept } = await opened()
    await page()
    await ask()
    expect(screen?.root.querySelector('.qr')?.textContent).toBe('012 345')
    expect(text()).toContain(t('tv_remote_question', 'Pixel'))
    expect(at()).toBe(t('tv_remote_yes'))

    await choose(t('tv_remote_yes'))
    expect(text()).toContain(t('tv_remote_is_on'))
    await screen?.close()
    expect(remote.asked.slice(-2)).toEqual(['answer true', 'wait false'])

    const id = kept.memory?.id
    const next = await opened('on', kept)
    expect(next.remote.asked).toEqual(['open 1', 'wait false'])
    expect(next.receiver.state().phones).toEqual([remote.paired])
    // The phone knows this Quiblo by it.
    expect(id).toHaveLength(8)
    expect(next.remote.id).toEqual(id)
  })

  it('remembers nobody it was told no about', async () => {
    const { remote, receiver, page, ask } = await opened()
    await page()
    await ask()
    await choose(t('tv_remote_no'))
    expect(remote.asked.slice(-1)).toEqual(['answer false'])
    expect(receiver.state()).toMatchObject({ phones: [], question: null })
    expect(at()).toBe(t('player_back'))
  })

  it('forgets a phone, and is closed when that was the last', async () => {
    const { remote, page, ask, kept } = await opened()
    await page()
    await ask()
    await choose(t('tv_remote_yes'))
    await choose(t('tv_remote_forget'))
    expect(text()).not.toContain('Pixel')
    expect(at()).toBe(t('player_back'))
    await screen?.close()
    screen = null
    expect(remote.asked.slice(-3)).toEqual(['forget Pixel', 'wait true', 'close'])
    expect((await opened('on', kept)).remote.asked).toEqual([])
  })

  it('says that Bluetooth is off, and goes on once it is not', async () => {
    const { remote, page } = await opened('off')
    await page()
    expect(text()).toContain(t('web_remote_app_off'))
    remote.radio = 'on'
    await act(async () => { window.dispatchEvent(new Event('focus')) })
    await vi.waitFor(() => expect(text()).toContain(t('tv_remote_step_install')))
  })

  it('says that there is no Bluetooth', async () => {
    const { page } = await opened('none')
    await page()
    expect(text()).toContain(t('web_remote_app_none'))
    expect(screen?.root.querySelector('.qr svg')).toBeNull()
  })

  it('speaks of the Wi-Fi, and not of Bluetooth, where that is what carries it', async () => {
    const { page } = await opened('on', { memory: null }, 'home')
    await page()
    expect(text()).toContain(t('web_remote_home_find'))
    await screen?.close()
    const without = await opened('none', { memory: null }, 'home')
    await without.page()
    expect(text()).toContain(t('web_remote_home_none'))
    expect(text()).not.toContain('Bluetooth')
  })
})

describe('a field and what Quiblo Remote types', () => {
  let value = ''
  function Field() {
    const [text, setText] = useState('أهـ')
    value = text
    return <TextField label="name" value={text} onChange={setText} />
  }
  const now = async (...steps: (() => void)[]) => {
    await act(async () => steps.forEach((it) => it()))
    return value
  }

  it('goes on after the last letter, whether or not the field was open', async () => {
    screen = await show(<Field />)
    await walkTo('أهـ')
    // Two pieces of one long text, before the page has drawn the first.
    expect(await now(() => addText('لا '), () => addText('بك'))).toBe('أهـلا بك')
    const field = screen.root.querySelector('input') as HTMLInputElement
    expect(document.activeElement).toBe(field)
    expect(await now(() => addText('!'))).toBe('أهـلا بك!')
    field.setSelectionRange(1, 3)
    expect(await now(() => addText('ه'))).toBe('أهلا بك!')
  })

  it('is not opened by the phone on a television, whose keyboard would cover the screen', async () => {
    screen = await show(<Field />, { platform: fakePlatform({ hasScreenKeyboard: true }) })
    await walkTo('أهـ')
    expect(await now(() => addText('لا '), () => addText('بك'), eraseText)).toBe('أهـلا ب')
    expect(screen.root.querySelector('input')).toBeNull()
  })

  it('loses its last letter, however many characters that is, and never more than it has', async () => {
    screen = await show(<Field />)
    await walkTo('أهـ')
    expect(await now(() => eraseText())).toBe('أه')
    expect(await now(() => addText('😀'), () => eraseText())).toBe('أه')
    expect(await now(eraseText, eraseText, eraseText)).toBe('')
  })
})
