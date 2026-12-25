/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { decodeSubtitle } from '../core/subtitles'
import { HtmlEngine } from '../player/html-engine'
import { screenLock } from './browser'
import { deskKey } from './keys'
import {
  type KnownPhone,
  type PhoneHandlers,
  type PhoneLink,
  type PhoneSetup,
  type Platform,
  type RemoteHandlers,
  type RemoteKey,
  type RemoteLink,
  type RemoteQuestion,
  type Request,
  RequestError,
  type Response,
  type WindowFrame,
  type WindowSize,
} from './platform'

/** What Tauri puts in the page. Its own package is a wrapper round these two, so it is not taken. */
export interface Tauri {
  invoke(command: string, args?: Record<string, unknown>): Promise<unknown>
  transformCallback(callback: (event: { payload: unknown }) => void): number
}

declare global {
  interface Window {
    readonly __TAURI_INTERNALS__?: Tauri
  }
}

/** `PhoneEvent` in `web/desktop/src-tauri/bridge/src/phone.rs`. */
type PhoneEvent =
  | { readonly type: 'connected' }
  | { readonly type: 'setup'; readonly form: PhoneSetup }
  | { readonly type: 'key'; readonly key: RemoteKey; readonly state: KeyState }
  | { readonly type: 'text'; readonly text: string }

type KeyState = 'down' | 'repeat' | 'up'

/** `RemoteEvent` in `web/desktop/src-tauri/bridge/src/remote.rs`. */
type RemoteEvent =
  | { readonly type: 'state'; readonly question: RemoteQuestion | null; readonly connected: readonly string[] }
  | { readonly type: 'key'; readonly key: RemoteKey | 'erase'; readonly state: KeyState }
  | { readonly type: 'text'; readonly text: string }

/** The program round the web app: `web/desktop`. */
export async function createDesktopPlatform(tauri: Tauri = window.__TAURI_INTERNALS__ as Tauri): Promise<Platform> {
  const relays = (await tauri.invoke('relays')) as readonly string[]
  const relay = (url: string) => relayed(relays, url)
  const size = (await tauri.invoke('window_size')) as WindowSize | null
  const hasRemote = (await tauri.invoke('has_remote')) === true
  window.addEventListener('keydown', (event) => {
    if (event.key !== 'F11') return
    event.preventDefault()
    if (!event.repeat) void tauri.invoke('toggle_full_screen')
  })
  return {
    kind: 'desktop',
    version: `Quiblo/${__VERSION__} (Desktop)`,
    playsHidden: true,
    request: requester(tauri),
    createEngine: (host) => new HtmlEngine(host, { relay, decode: decodeSubtitle }),
    relay,
    remoteKey: deskKey,
    exit: () => void tauri.invoke('exit'),
    keepAwake: screenLock(),
    openOutside: (url) => {
      if (isWeb(url)) void tauri.invoke('open_outside', { url })
    },
    ...(size && { frame: windowFrame(tauri) }),
    phone: await phoneLink(tauri),
    ...(hasRemote && { remote: await remoteLink(tauri) }),
  }
}

const isWeb = (url: string) => /^https?:\/\//i.test(url)

function windowFrame(tauri: Tauri): WindowFrame {
  const does = (action: string) => () => void tauri.invoke('frame', { action })
  return {
    watch: (onSize) => {
      let isWatching = true
      // Each of the three has another size, so none is reached without this.
      const look = async () => {
        const size = (await tauri.invoke('window_size')) as WindowSize
        if (isWatching) onSize(size)
      }
      void look()
      window.addEventListener('resize', look)
      return () => {
        isWatching = false
        window.removeEventListener('resize', look)
      }
    },
    minimize: does('minimize'),
    toggleMaximized: does('maximize'),
    close: does('close'),
    drag: does('drag'),
  }
}

// --- Requests --------------------------------------------------------------------------------------------------

const REASONS: readonly unknown[] = ['timeout', 'unreachable', 'cancelled', 'cut-off']
const NEW_LINE = 10

function requester(tauri: Tauri): Platform['request'] {
  let last = 0
  return async ({ url, headers, timeoutMs, signal }: Request): Promise<Response> => {
    if (signal?.aborted) throw new RequestError('cancelled')
    const id = ++last
    let cancel = () => {}
    const cancelled = new Promise<never>((_, reject) => {
      cancel = () => {
        void tauri.invoke('cancel_request', { id })
        reject(new RequestError('cancelled'))
      }
    })
    signal?.addEventListener('abort', cancel)
    try {
      const answer = tauri.invoke('request', { id, request: { url, headers, timeoutMs } })
      return read((await Promise.race([answer, cancelled])) as ArrayBuffer)
    } catch (error) {
      throw error instanceof RequestError ? error : new RequestError(reasonOf(error))
    } finally {
      signal?.removeEventListener('abort', cancel)
    }
  }
}

/** The program cannot tell a provider that is gone from a cable that is out, and the page can. */
function reasonOf(error: unknown): RequestError['reason'] {
  const reason = REASONS.includes(error) ? (error as RequestError['reason']) : 'unreachable'
  return reason === 'unreachable' && !navigator.onLine ? 'offline' : reason
}

/** A line of JSON, and the text after it. */
function read(answer: ArrayBuffer): Response {
  const bytes = new Uint8Array(answer)
  const end = bytes.indexOf(NEW_LINE)
  const { status, url } = JSON.parse(decode(bytes.subarray(0, end))) as { status: number; url: string }
  return { status, url, text: async () => decode(bytes.subarray(end + 1)) }
}

const decode = (bytes: Uint8Array) => new TextDecoder().decode(bytes)

// --- Streams and pictures --------------------------------------------------------------------------------------

/**
 * The relay's address for [url]: `web/desktop/src-tauri/bridge/src/relay.rs`, which has several and says why.
 *
 * Everything from one host goes through the same one, so that a host that has gone away holds up its own.
 */
function relayed(relays: readonly string[], url: string): string {
  if (!isWeb(url)) return url
  const host = url.split('/')[2] as string
  let sum = 0
  for (let i = 0; i < host.length; i++) sum = (sum * 31 + host.charCodeAt(i)) % 65_521
  return relays[sum % relays.length] + toBase64Url(url)
}

function toBase64Url(text: string): string {
  let bytes = ''
  new TextEncoder().encode(text).forEach((byte) => { bytes += String.fromCharCode(byte) })
  return btoa(bytes).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

// --- The phone -------------------------------------------------------------------------------------------------

/** What each button of the phone's page is on a keyboard, as `keys.ts` reads it. */
export const PHONE_KEYS: Partial<Record<RemoteKey, string>> = {
  up: 'ArrowUp',
  down: 'ArrowDown',
  left: 'ArrowLeft',
  right: 'ArrowRight',
  ok: 'Enter',
  back: 'Escape',
  playPause: 'MediaPlayPause',
  rewind: 'MediaRewind',
  forward: 'MediaFastForward',
  channelUp: 'ChannelUp',
  channelDown: 'ChannelDown',
}

/** What the program tells of its own accord. */
const hear = (tauri: Tauri, event: string, onEvent: (payload: unknown) => void) => tauri.invoke('plugin:event|listen', {
  event, target: { kind: 'Any' }, handler: tauri.transformCallback(({ payload }) => onEvent(payload)),
})

async function phoneLink(tauri: Tauri): Promise<PhoneLink> {
  let handlers: PhoneHandlers | null = null
  await hear(tauri, 'phone', (event) => handlers && tell(handlers, event as PhoneEvent))
  // A stop that overtook the start before it would leave a port open that nobody knows of.
  let queue: Promise<unknown> = Promise.resolve()
  const inTurn = (command: string, args?: Record<string, unknown>) => {
    const answer = queue.then(() => tauri.invoke(command, args))
    queue = answer.catch(() => {})
    return answer
  }
  return {
    door: {
      isOpen: async () => (await tauri.invoke('phone_can_come')) !== false,
      open: async () => (await tauri.invoke('let_phone_come')) === true,
    },
    start: async (purpose, wanted) => {
      handlers = wanted
      const link = await inTurn('start_phone', { purpose }).catch(() => {
        throw new RequestError('unreachable')
      })
      if (!link) throw new RequestError('offline')
      return link as string
    },
    stop: () => {
      handlers = null
      void inTurn('stop_phone')
    },
  }
}

function tell(handlers: PhoneHandlers, event: PhoneEvent): void {
  if (event.type === 'connected') handlers.onConnected?.()
  else if (event.type === 'setup') handlers.onSetup?.(event.form)
  else if (event.type === 'text') handlers.onText?.(event.text)
  else if (!handlers.onKey) press(event.key, event.state)
  else if (event.state !== 'up') handlers.onKey(event.key)
}

async function remoteLink(tauri: Tauri): Promise<RemoteLink> {
  let handlers: RemoteHandlers | null = null
  await hear(tauri, 'remote', (payload) => {
    const event = payload as RemoteEvent
    if (!handlers) return
    if (event.type === 'state') handlers.onState(event)
    else if (event.type === 'text') handlers.onText(event.text)
    else if (event.key !== 'erase') press(event.key, event.state)
    else if (event.state !== 'up') handlers.onErase()
  })
  return {
    open: async (id, phones, wanted) => {
      handlers = wanted
      return (await tauri.invoke('open_remote', { id, phones })) as 'on' | 'off' | 'none'
    },
    close: async () => {
      handlers = null
      await tauri.invoke('close_remote')
    },
    wait: async (isWaiting) => void await tauri.invoke('wait_for_phone', { isWaiting }),
    answer: async (isYes) => ((await tauri.invoke('answer_phone', { isYes })) ?? null) as KnownPhone | null,
    forget: async ({ key }) => void await tauri.invoke('forget_phone', { key }),
  }
}

/** A press as a keyboard's own, with its beginning and its end, so that one held on the phone is held here. */
function press(key: RemoteKey, state: KeyState): void {
  const name = PHONE_KEYS[key]
  const target = document.activeElement ?? document.body
  target.dispatchEvent(new KeyboardEvent(state === 'up' ? 'keyup' : 'keydown', {
    key: name, code: name, repeat: state === 'repeat', bubbles: true, cancelable: true,
  }))
}
