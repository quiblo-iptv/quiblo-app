// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createDesktopPlatform } from '../../src/platform/desktop'
import { PHONE_KEYS } from '../../src/platform/press'
import type { Tauri } from '../../src/platform/desktop'
import type { PhoneHandlers, RemoteKey } from '../../src/platform/platform'

type Command = (args: Record<string, unknown>) => unknown

const RELAYS = ['http://127.0.0.1:1/key/', 'http://127.0.0.1:2/key/', 'http://127.0.0.1:3/key/']

/** The program's half, with nothing behind it. */
async function desktop(commands: Record<string, Command> = {}) {
  const asked: [string, Record<string, unknown> | undefined][] = []
  const callbacks: ((event: { payload: unknown }) => void)[] = []
  const listeners = new Map<unknown, unknown>()
  const listen: Command = ({ event, handler }) => listeners.set(event, handler).size
  const all: Record<string, Command> = { relays: () => RELAYS, 'plugin:event|listen': listen, ...commands }
  const tauri: Tauri = {
    invoke: async (command, args) => {
      asked.push([command, args])
      return all[command]?.(args ?? {})
    },
    transformCallback: (callback) => callbacks.push(callback) - 1,
  }
  const platform = await createDesktopPlatform(tauri)
  const hear = (payload: unknown, event = 'phone') => callbacks[listeners.get(event) as number]?.({ payload })
  return { platform, last: () => asked[asked.length - 1], names: () => asked.map(([name]) => name), hear }
}

const answer = (head: unknown, text: string) => {
  const bytes = new TextEncoder().encode(`${JSON.stringify(head)}\n${text}`)
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength)
}

afterEach(() => {
  vi.restoreAllMocks()
  document.body.innerHTML = ''
})

describe('a request through the desktop program', () => {
  it('carries the status, the address it came from and the text', async () => {
    const { platform, last } = await desktop({
      request: () => answer({ status: 206, url: 'https://example.invalid/new' }, '#EXTM3U\nقناة\n'),
    })

    const response = await platform.request({ url: 'https://example.invalid/old', headers: { A: 'b' }, timeoutMs: 5 })

    expect([response.status, response.url]).toEqual([206, 'https://example.invalid/new'])
    expect(await response.text()).toBe('#EXTM3U\nقناة\n')
    expect(last()).toEqual(['request', {
      id: 1, request: { url: 'https://example.invalid/old', headers: { A: 'b' }, timeoutMs: 5 },
    }])
  })

  it.each([
    ['timeout', true, 'timeout'],
    ['cut-off', true, 'cut-off'],
    ['unreachable', true, 'unreachable'],
    ['unreachable', false, 'offline'],
    [new Error('something of Tauri’s own at https://example.invalid'), true, 'unreachable'],
  ])('that fails with %s, online %s, is %s and says no address', async (failure, isOnline, reason) => {
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(isOnline)
    const { platform } = await desktop({ request: () => { throw failure } })

    await expect(platform.request({ url: 'https://example.invalid/' })).rejects.toMatchObject({ reason, message: reason })
  })

  it('can be taken back, before it is sent and after', async () => {
    const { platform, last, names } = await desktop({ request: () => new Promise(() => {}) })
    const stop = new AbortController()

    const waiting = platform.request({ url: 'https://example.invalid/', signal: stop.signal })
    stop.abort()

    await expect(waiting).rejects.toMatchObject({ reason: 'cancelled' })
    expect(last()).toEqual(['cancel_request', { id: 1 }])
    await expect(platform.request({ url: 'https://example.invalid/', signal: stop.signal })).rejects
      .toMatchObject({ reason: 'cancelled' })
    expect(names().filter((name) => name === 'request')).toHaveLength(1)
  })
})

describe('the relay', () => {
  it('gives an address on this computer with the whole of the other in it', async () => {
    const { platform } = await desktop()
    const url = 'https://example.invalid/live/قناة/1.ts?a=b~>&c=ÿ'

    const relayed = platform.relay?.(url) as string

    expect(relayed).toMatch(/^http:\/\/127\.0\.0\.1:\d\/key\/[\w-]+$/)
    expect(Buffer.from(relayed.split('/').pop() as string, 'base64url').toString()).toBe(url)
    expect(platform.relay?.('blob:http://tauri.localhost/1')).toBe('blob:http://tauri.localhost/1')
  })

  it('keeps one host to one way in, and spreads the rest', async () => {
    const { platform } = await desktop()
    const way = (url: string) => platform.relay?.(url).slice(0, RELAYS[0]?.length)

    expect(way('http://a.example.invalid/1')).toBe(way('http://a.example.invalid/2?x'))
    const ways = new Set(Array.from({ length: 30 }, (_, i) => way(`http://${i}.example.invalid/`)))
    expect([...ways].sort()).toEqual(RELAYS)
  })
})

describe('the frame of the window', () => {
  it('is drawn by the app only where the system does not', async () => {
    expect((await desktop({ window_size: () => null })).platform.frame).toBeUndefined()
    expect((await desktop({ window_size: () => 'normal' })).platform.frame).toBeDefined()
  })

  it('tells how the window is each time it has another size, until nobody wants to know', async () => {
    let size = 'normal'
    const { platform } = await desktop({ window_size: () => size })
    const heard: string[] = []
    const stop = platform.frame?.watch((it) => heard.push(it))
    await vi.waitFor(() => expect(heard).toEqual(['normal']))
    size = 'full'
    window.dispatchEvent(new Event('resize'))
    await vi.waitFor(() => expect(heard).toEqual(['normal', 'full']))
    window.dispatchEvent(new Event('resize'))
    stop?.()
    window.dispatchEvent(new Event('resize'))
    await new Promise((done) => setTimeout(done))
    expect(heard).toHaveLength(2)
  })

  it('has the program do what was pressed', async () => {
    const { platform, last } = await desktop({ window_size: () => 'normal' })
    platform.frame?.minimize()
    expect(last()).toEqual(['frame', { action: 'minimize' }])
    platform.frame?.toggleMaximized()
    expect(last()).toEqual(['frame', { action: 'maximize' }])
    platform.frame?.drag()
    expect(last()).toEqual(['frame', { action: 'drag' }])
    platform.frame?.close()
    expect(last()).toEqual(['frame', { action: 'close' }])
  })
})

describe('the phone', () => {
  async function linked(handlers: PhoneHandlers, link: string | null = 'http://192.168.1.2:3/#key') {
    const program = await desktop({ start_phone: () => link })
    const phone = program.platform.phone
    if (!phone) throw new Error('no phone')
    return { ...program, phone, started: phone.start('remote', handlers) }
  }

  it('is let in by the program, and an answer that is none is no', async () => {
    const { platform, last } = await desktop({ phone_can_come: () => false, let_phone_come: () => undefined })
    expect(await platform.phone?.door?.isOpen()).toBe(false)
    expect(await platform.phone?.door?.open()).toBe(false)
    expect(last()?.[0]).toBe('let_phone_come')
  })

  it('gets a link, and what it sends is told', async () => {
    const heard: unknown[] = []
    const form = { name: '', url: 'https://example.invalid', username: '', password: '', tmdbKey: '' }
    const { started, last, hear } = await linked({
      onConnected: () => heard.push('connected'),
      onSetup: (it) => heard.push(it),
      onKey: (key) => heard.push(key),
      onText: (text) => heard.push(`text ${text}`),
    })

    expect(await started).toBe('http://192.168.1.2:3/#key')
    expect(last()).toEqual(['start_phone', { purpose: 'remote' }])
    hear({ type: 'connected' })
    hear({ type: 'key', key: 'up', state: 'down' })
    hear({ type: 'key', key: 'up', state: 'repeat' })
    hear({ type: 'key', key: 'up', state: 'up' })
    hear({ type: 'text', text: 'news' })
    hear({ type: 'setup', form })
    expect(heard).toEqual(['connected', 'up', 'up', 'text news', form])
  })

  it('presses the keyboard’s own keys when nobody asked to be told of them', async () => {
    const { platform, started, hear } = await linked({})
    await started
    document.body.innerHTML = '<button>one</button>'
    const button = document.querySelector('button') as HTMLButtonElement
    button.focus()
    const pressed: unknown[] = []
    const note = (event: KeyboardEvent) => {
      pressed.push([event.type, platform.remoteKey(event), event.repeat, event.target === button])
    }
    document.addEventListener('keydown', note)
    document.addEventListener('keyup', note)

    for (const key of Object.keys(PHONE_KEYS) as RemoteKey[]) {
      pressed.length = 0
      hear({ type: 'key', key, state: 'down' })
      hear({ type: 'key', key, state: 'repeat' })
      hear({ type: 'key', key, state: 'up' })
      expect(pressed).toEqual([['keydown', key, false, true], ['keydown', key, true, true], ['keyup', key, false, true]])
    }
  })

  it('is told to nobody once it is stopped, and is stopped after it has started', async () => {
    const onKey = vi.fn()
    const { phone, started, names, hear } = await linked({ onKey })
    phone.stop()
    await started
    await Promise.resolve()

    hear({ type: 'key', key: 'up', state: 'down' })
    expect(onKey).not.toHaveBeenCalled()
    await vi.waitFor(() => expect(names().slice(-2)).toEqual(['start_phone', 'stop_phone']))
  })

  it('cannot reach a computer that is on no network', async () => {
    await expect((await linked({}, null)).started).rejects.toMatchObject({ reason: 'offline' })
  })
})

describe('Quiblo Remote', () => {
  const PHONE = { name: 'Pixel', key: [1, 2, 3] }

  it('has no place where the program has no radio for it', async () => {
    expect((await desktop()).platform.remote).toBeUndefined()
  })

  it('is opened, asked, answered and closed through the program', async () => {
    const { platform, last } = await desktop({
      has_remote: () => true, open_remote: () => 'off', answer_phone: ({ isYes }) => (isYes ? PHONE : null),
    })
    const remote = platform.remote
    expect(await remote?.open([7], [PHONE], { onState: vi.fn(), onText: vi.fn(), onErase: vi.fn() })).toBe('off')
    expect(last()).toEqual(['open_remote', { id: [7], phones: [PHONE] }])
    await remote?.wait(true)
    expect(last()).toEqual(['wait_for_phone', { isWaiting: true }])
    expect([await remote?.answer(true), await remote?.answer(false)]).toEqual([PHONE, null])
    await remote?.forget(PHONE)
    expect(last()).toEqual(['forget_phone', { key: PHONE.key }])
    await remote?.close()
    expect(last()?.[0]).toBe('close_remote')
  })

  it('types, erases while it is held, and presses the keyboard’s own keys, until it is closed', async () => {
    const { platform, hear } = await desktop({ has_remote: () => true })
    const heard: unknown[] = []
    const say = (event: unknown) => hear(event, 'remote')
    await platform.remote?.open([], [], {
      onState: ({ question, connected }) => heard.push([question?.number, ...connected]),
      onText: (text) => heard.push(text),
      onErase: () => heard.push('erase'),
    })
    document.addEventListener('keydown', (event) => heard.push(platform.remoteKey(event)), { once: true })

    say({ type: 'state', question: { phone: 'Pixel', number: '012345' }, connected: ['Nexus'] })
    say({ type: 'text', text: 'أهلا' })
    say({ type: 'key', key: 'erase', state: 'down' })
    say({ type: 'key', key: 'erase', state: 'repeat' })
    say({ type: 'key', key: 'erase', state: 'up' })
    say({ type: 'key', key: 'ok', state: 'down' })
    expect(heard).toEqual([['012345', 'Nexus'], 'أهلا', 'erase', 'erase', 'ok'])

    await platform.remote?.close()
    say({ type: 'text', text: 'late' })
    expect(heard).not.toContain('late')
  })
})

describe('the window', () => {
  it('opens pages outside and nothing else', async () => {
    const { platform, last, names } = await desktop()

    platform.openOutside?.('file:///C:/Windows/System32/calc.exe')
    platform.openOutside?.('javascript:alert(1)')
    expect(names()).not.toContain('open_outside')
    platform.openOutside?.('https://example.invalid/')
    expect(last()).toEqual(['open_outside', { url: 'https://example.invalid/' }])
  })

  it('fills the screen with F11, once for each press', async () => {
    const { names } = await desktop()

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'F11' }))
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'F11', repeat: true }))

    expect(names().filter((name) => name === 'toggle_full_screen')).toHaveLength(1)
  })

  it('says what it is, and goes on playing behind another', async () => {
    const { platform } = await desktop()

    expect(platform.kind).toBe('desktop')
    expect(platform.version).toMatch(/^Quiblo\/\d+\.\d+\.\d+ \(Desktop\)$/)
    expect(platform.playsHidden).toBe(true)
  })
})
