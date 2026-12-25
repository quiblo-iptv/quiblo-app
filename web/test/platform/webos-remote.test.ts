// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Bytes } from '../../src/core/remote/keys'
import type { KnownPhone, RemoteHandlers } from '../../src/platform/platform'
import { webosRemote, type Bridge } from '../../src/platform/webos-remote'
import { Phone } from '../phone'

const ID = [1, 2, 3, 4, 5, 6, 7, 8]
const text = (bytes: Uint8Array) => btoa(String.fromCharCode(...bytes))
const bytes = (it: string): Bytes => Uint8Array.from(atob(it), (letter) => letter.charCodeAt(0))

/** The television's bus with the service at the other end of it, and [isThere] is whether that can be reached. */
function television() {
  const set = {
    isThere: true,
    asked: [] as string[],
    listener: null as Bridge | null,
    /** What each phone has been sent. */
    sent: [] as { link: string; message: string; isLast: boolean }[],
  }
  const createBridge = (): Bridge => {
    const bridge: Bridge = {
      onservicecallback: () => {},
      call(address, parameters) {
        const said = JSON.parse(parameters)
        if (address.endsWith('/send')) return void set.sent.push(said)
        set.asked.push('listen')
        set.listener = bridge
        queueMicrotask(() => bridge.onservicecallback(JSON.stringify(
          set.isThere ? { returnValue: true, subscribed: true } : { returnValue: false, errorCode: -1 },
        )))
      },
      cancel() {
        set.asked.push('cancel')
        if (set.listener === bridge) set.listener = null
      },
    }
    return bridge
  }
  const tell = (said: object) => set.listener?.onservicecallback(JSON.stringify({ returnValue: true, ...said }))
  const phone = (link: string) => new Phone('Pixel', async (message) => {
    const before = set.sent.length
    tell({ link, message: text(message) })
    // There is an answer to some, and what has none has been heard as soon as everything else has.
    await vi.waitFor(() => { if (set.sent.length === before) throw new Error('nothing yet') }, { timeout: 60 }).catch(() => {})
    const answer = set.sent[before]
    return answer ? bytes(answer.message) : null
  })
  return Object.assign(set, { createBridge, tell, phone })
}

let isHidden = false
const hide = (hidden: boolean) => {
  isHidden = hidden
  document.dispatchEvent(new Event('visibilitychange'))
}
const keys: string[] = []
const onKey = ({ type, key, repeat }: KeyboardEvent) => { keys.push(`${type} ${key}${repeat ? ' again' : ''}`) }
beforeEach(() => {
  Object.defineProperty(document, 'hidden', { configurable: true, get: () => isHidden })
  document.addEventListener('keydown', onKey)
  document.addEventListener('keyup', onKey)
})
afterEach(() => {
  isHidden = false
  keys.length = 0
  document.removeEventListener('keydown', onKey)
  document.removeEventListener('keyup', onKey)
})

async function opened(phones: readonly KnownPhone[] = []) {
  const set = television()
  const states: Parameters<RemoteHandlers['onState']>[0][] = []
  const typed: string[] = []
  const link = webosRemote(set.createBridge, 'LG 55UP7550PVG')
  const how = await link.open(ID, phones, {
    onState: (state) => states.push(state), onText: (it) => typed.push(it), onErase: () => typed.push('<'),
  })
  await link.wait(true)
  return { set, link, how, states, typed }
}

describe('Quiblo Remote on an LG', () => {
  it('lets a phone in, and is driven by it', async () => {
    const { set, link, how, states, typed } = await opened()
    expect(how).toBe('on')
    const phone = set.phone('1')
    const number = await phone.pair()
    expect(states).toEqual([{ question: { phone: 'Pixel', number }, connected: [] }])

    const known = await link.answer(true)
    expect(known).toEqual({ name: 'Pixel', key: Array.from(phone.key as Bytes) })
    expect(await phone.open()).toBe('LG 55UP7550PVG')
    expect(states.slice(-1)).toEqual([{ question: null, connected: ['Pixel'] }])

    await phone.press(1, 3, 0)
    await phone.press(1, 3, 1)
    await phone.press(1, 3, 2)
    await phone.press(1, 5, 0)
    expect(keys).toEqual(['keydown ArrowRight', 'keydown ArrowRight again', 'keyup ArrowRight', 'keydown Escape'])
    await phone.type('قناة')
    await phone.press(1, 11, 0)
    await phone.press(1, 11, 2)
    expect(typed).toEqual(['قناة', '<'])

    await link.forget(known as KnownPhone)
    expect(set.sent.slice(-1)).toEqual([{ link: '1', message: text(new Uint8Array([24])), isLast: true }])
    expect(await phone.open()).toBeNull()
  })

  it('listens only while Quiblo is in front', async () => {
    const { set, link, states } = await opened()
    const phone = set.phone('1')
    await phone.pair()
    await link.answer(true)
    await phone.open()
    await phone.press(1, 0, 0)
    hide(true)
    expect(set.listener).toBeNull()
    expect(keys).toEqual(['keydown ArrowUp', 'keyup ArrowUp'])
    expect(states.slice(-1)).toEqual([{ question: null, connected: [] }])
    hide(false)
    expect(set.listener).not.toBeNull()
    // It is known without anybody being asked again.
    expect(await set.phone('2').pair()).toMatch(/^\d{6}$/)

    await link.close()
    expect(set.listener).toBeNull()
    hide(true)
    hide(false)
    expect(set.listener).toBeNull()
  })

  it('starts the service again when the system has ended it', async () => {
    const { set } = await opened()
    vi.useFakeTimers()
    try {
      set.tell({ returnValue: false, errorCode: -1 })
      expect(set.listener).toBeNull()
      vi.advanceTimersByTime(3000)
      expect(set.listener).not.toBeNull()
    } finally {
      vi.useRealTimers()
    }
  })

  it('says that nothing can listen, where there is no such service', async () => {
    const set = television()
    set.isThere = false
    const link = webosRemote(set.createBridge, 'LG')
    expect(await link.open(ID, [], { onState: () => {}, onText: () => {}, onErase: () => {} })).toBe('none')
    expect(await link.answer(true)).toBeNull()
    hide(true)
    hide(false)
    expect(set.asked).toEqual(['listen', 'cancel'])
  })

  it('hangs up on what makes no sense', async () => {
    const { set } = await opened()
    set.tell({ link: '4', message: text(new Uint8Array([77])) })
    await vi.waitFor(() => expect(set.sent).toEqual([{ link: '4', message: text(new Uint8Array([24])), isLast: true }]))
  })
})
