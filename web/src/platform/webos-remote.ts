/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Bytes } from '../core/remote/keys'
import { isSameKey, QuibloReceiver } from '../core/remote/receiver'
import type { KnownPhone, RemoteLink } from './platform'
import { press } from './press'

/** LG's own way from a page to a service, there on every set without LG's library. */
export interface Bridge {
  onservicecallback: (answer: string) => void
  call(address: string, parameters: string): void
  cancel(): void
}

/** What `webos/service/link.js` says. */
interface Said {
  readonly returnValue: boolean
  readonly subscribed?: boolean
  readonly link?: string
  /** In base64: the television's bus carries text. */
  readonly message?: string
  readonly isGone?: boolean
}

const SERVICE = 'luna://dev.quiblo.webos.remote'
/** The system ends a service it wants the memory of. */
const AGAIN_MILLIS = 3000

/**
 * Quiblo Remote over the network at home (`FREEZE.md` Amendment 20). LG lets an app use Bluetooth from webOS TV 24 on
 * and takes no key from a phone that says it is a keyboard, but a service of the app's own may listen.
 *
 * Nothing listens while another app is in front, or the television is asleep.
 */
export function webosRemote(createBridge: () => Bridge, name: string): RemoteLink {
  let receiver: QuibloReceiver | null = null
  let known: readonly KnownPhone[] = []
  let listening: Bridge | null = null
  /** The messages of all phones, one after the other: the next one may need what the last one changed. */
  let queue = Promise.resolve()

  const send = (link: string, message?: Bytes, isLast = false) => {
    const bridge = createBridge()
    bridge.onservicecallback = () => {}
    bridge.call(`${SERVICE}/send`, JSON.stringify({ link, message: message ? toText(message) : '', isLast }))
  }

  const hear = async ({ link, message, isGone }: Said) => {
    if (link === undefined || !receiver) return
    if (isGone) receiver.gone(link)
    if (message === undefined) return
    const { answer, isOver } = await receiver.receive(link, fromText(message))
    if (answer || isOver) send(link, answer, isOver)
  }

  const stop = () => {
    listening?.cancel()
    listening = null
    receiver?.close()
  }

  /** Gives whether something listens now. */
  const listen = () => new Promise<boolean>((resolve) => {
    stop()
    const bridge = createBridge()
    listening = bridge
    let hasBegun = false
    bridge.onservicecallback = (text) => {
      if (listening !== bridge) return
      const said = JSON.parse(text) as Said
      if (!said.returnValue) {
        stop()
        // It was there, so it can be there again.
        if (hasBegun) setTimeout(() => { if (receiver && !listening && !document.hidden) void listen() }, AGAIN_MILLIS)
        resolve(false)
      } else if (said.link === undefined) {
        hasBegun = true
        resolve(true)
      } else queue = queue.then(() => (listening === bridge ? hear(said) : undefined))
    }
    bridge.call(`${SERVICE}/listen`, JSON.stringify({ subscribe: true }))
  })

  document.addEventListener('visibilitychange', () => {
    if (!receiver) return
    if (document.hidden) stop()
    else void listen()
  })

  return {
    way: 'home',
    open: async (id, phones, handlers) => {
      known = phones
      const onPress: ConstructorParameters<typeof QuibloReceiver>[2]['onPress'] = (key, state) => {
        if (key !== 'erase') press(key, state)
        else if (state !== 'up') handlers.onErase()
      }
      receiver = new QuibloReceiver({ id, name }, () => known, { onState: handlers.onState, onText: handlers.onText, onPress })
      if (await listen()) return 'on'
      receiver = null
      return 'none'
    },
    close: async () => {
      stop()
      receiver = null
    },
    wait: async (isWaiting) => { if (receiver) receiver.isWaitingForNew = isWaiting },
    answer: async (isYes) => {
      if (!isYes) {
        const no = receiver?.refuse()
        if (no) send(no.link, no.message)
        return null
      }
      const yes = receiver?.accept()
      if (!yes) return null
      known = [...known, yes.phone]
      send(yes.link, yes.message)
      return yes.phone
    },
    forget: async (phone) => {
      known = known.filter((it) => !isSameKey(it, phone))
      receiver?.forget(phone).forEach(({ link, message }) => send(link, message, true))
    },
  }
}

const toText = (bytes: Bytes) => btoa(String.fromCharCode(...Array.from(bytes)))
const fromText = (text: string): Bytes => Uint8Array.from(atob(text), (letter) => letter.charCodeAt(0))
