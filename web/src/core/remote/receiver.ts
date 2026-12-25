/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { KeyState, KnownPhone, RemoteKey, RemoteQuestion } from '../../platform/platform'
import type { Bytes, Chance, KeyPair, Session } from './keys'
import {
  agree, HASH_BYTES, ID_BYTES, join, NONCE_BYTES, numberOf, openSession, phoneId, PUBLIC_KEY_BYTES, sha256,
  SYSTEM_CHANCE, toBytes,
} from './keys'

/**
 * Quiblo's end of what Quiblo Remote and Quiblo say to each other, for a television whose app is a web page. The rules
 * and the reasons are at `RemoteProtocol.kt` in `:core:remote`, and this is its `QuibloSide.kt` and `QuibloReceiver.kt`.
 * It knows nothing of what carries the messages.
 */
const VERSION = 1
export const MAX_MESSAGE_BYTES = 157
const MAX_NAME_BYTES = 48

/** The first byte of a message: `Message.Kind`. */
export const KIND = {
  HELLO: 1, PAIR: 2, REVEAL: 3, OPEN: 4, SEALED: 5,
  QUIBLO: 17, ANSWER: 18, YES: 19, NO: 20, OPENED: 21, UNKNOWN: 22, CLOSED: 23, BYE: 24,
} as const

/** The first byte of what is sealed: `Press`. */
const PRESS = { BUTTON: 1, TEXT: 2 } as const

export type PadKey = RemoteKey | 'erase'

/**
 * `RemoteButton`, each at its place. The three it has after these are the volume, which is not an app's to change on a
 * television like this, and the phone is told so.
 */
const BUTTONS: readonly PadKey[] = [
  'up', 'down', 'left', 'right', 'ok', 'back', 'playPause', 'rewind', 'forward', 'channelUp', 'channelDown', 'erase',
]
const STATES: readonly KeyState[] = ['down', 'repeat', 'up']

/** What Quiblo is to a phone. */
export interface QuibloCard {
  readonly id: readonly number[]
  readonly name: string
}

/** What came of one message. */
interface Heard {
  /** To be sent back. */
  readonly answer?: Bytes
  readonly event?: QuibloEvent
  /** The other side broke the rules or has nothing more to say: hang up, once [answer] is out. */
  readonly isOver?: boolean
}

type QuibloEvent =
  | { readonly type: 'asked'; readonly question: RemoteQuestion }
  | { readonly type: 'connected'; readonly phone: KnownPhone }
  | { readonly type: 'pressed'; readonly key: PadKey; readonly state: KeyState }
  | { readonly type: 'typed'; readonly text: string }

/** What came is no message, or not one for now. Whoever sent it is hung up on. */
class NoSense extends Error {}

class Message {
  readonly kind: number
  private at = 1

  constructor(private readonly bytes: Bytes) {
    if (bytes.length === 0 || bytes.length > MAX_MESSAGE_BYTES) throw new NoSense()
    this.kind = bytes[0] as number
  }

  take(count: number): Bytes {
    if (this.bytes.length - this.at < count) throw new NoSense()
    this.at += count
    return this.bytes.slice(this.at - count, this.at)
  }

  rest(): Bytes {
    return this.take(this.bytes.length - this.at)
  }
}

const say = (kind: number, ...parts: readonly Uint8Array[]): Bytes => join(new Uint8Array([kind]), ...parts)
const written = (bytes: Uint8Array): string => new TextDecoder().decode(bytes)
const isSame = (one: Uint8Array, other: Uint8Array) => one.length === other.length && one.every((it, at) => it === other[at])

/** [text] in as many bytes as fit, without half a letter at the end. */
export function fitting(text: string, bytes: number): Bytes {
  let whole: Bytes = new Uint8Array()
  for (const letter of text) {
    const next = join(whole, toBytes(letter))
    if (next.length > bytes) break
    whole = next
  }
  return whole
}

/** Quiblo's end of one connection: bytes in, bytes out. */
class QuibloSide {
  private pairing: { promise: Bytes; phone: string; keys: KeyPair; nonce: Bytes } | null = null
  private asked: KnownPhone | null = null
  private opened: { phone: KnownPhone; session: Session } | null = null
  private isConnected = false

  constructor(
    private readonly card: QuibloCard,
    private readonly phones: () => readonly KnownPhone[],
    private readonly isWaitingForNew: () => boolean,
    private readonly chance: Chance,
  ) {}

  async receive(bytes: Bytes): Promise<Heard> {
    try {
      const message = new Message(bytes)
      switch (message.kind) {
        case KIND.HELLO: return { answer: this.introduce() }
        case KIND.PAIR: return await this.pair(message)
        case KIND.REVEAL: return await this.reveal(message)
        case KIND.OPEN: return await this.open(message)
        case KIND.SEALED: return this.press(message)
        default: throw new NoSense()
      }
    } catch {
      return { answer: say(KIND.BYE), isOver: true }
    }
  }

  /** Somebody said yes at the television. Gives what to send, and the phone to remember. */
  accept(): { message: Bytes; phone: KnownPhone } | null {
    const phone = this.asked
    this.asked = null
    return phone && { message: say(KIND.YES), phone }
  }

  refuse(): Bytes {
    this.asked = null
    return say(KIND.NO)
  }

  private introduce(): Bytes {
    const buttons = 2 ** BUTTONS.length - 1
    return say(
      KIND.QUIBLO, new Uint8Array([VERSION]), new Uint8Array(this.card.id), new Uint8Array([buttons >> 8, buttons]),
      fitting(this.card.name, MAX_NAME_BYTES),
    )
  }

  private async pair(message: Message): Promise<Heard> {
    const promise = message.take(HASH_BYTES)
    if (!this.isWaitingForNew()) return { answer: say(KIND.CLOSED), isOver: true }
    const mine = {
      promise, phone: written(message.rest()).trim(), keys: await this.chance.keyPair(), nonce: this.chance.nonce(),
    }
    this.pairing = mine
    this.asked = null
    return { answer: say(KIND.ANSWER, mine.keys.shown, mine.nonce) }
  }

  private async reveal(message: Message): Promise<Heard> {
    const mine = this.pairing
    this.pairing = null
    if (!mine) throw new NoSense()
    const phoneKey = message.take(PUBLIC_KEY_BYTES)
    const phoneNonce = message.take(NONCE_BYTES)
    if (!isSame(await sha256(phoneKey, phoneNonce), mine.promise)) throw new NoSense()
    const key = await agree(mine.keys.own, phoneKey, phoneNonce, mine.nonce)
    this.asked = { name: mine.phone, key: Array.from(key) }
    const number = await numberOf(phoneKey, mine.keys.shown, phoneNonce, mine.nonce)
    return { event: { type: 'asked', question: { phone: mine.phone, number } } }
  }

  private async open(message: Message): Promise<Heard> {
    const id = message.take(ID_BYTES)
    const phoneNonce = message.take(NONCE_BYTES)
    this.isConnected = false
    this.opened = null
    for (const phone of this.phones()) {
      const key = new Uint8Array(phone.key)
      if (!isSame(await phoneId(key), id)) continue
      const nonce = this.chance.nonce()
      const session = await openSession(key, phoneNonce, nonce)
      this.opened = { phone, session }
      return { answer: say(KIND.OPENED, nonce, session.toPhone.close(fitting(this.card.name, MAX_NAME_BYTES))) }
    }
    return { answer: say(KIND.UNKNOWN) }
  }

  private press(message: Message): Heard {
    if (!this.opened) throw new NoSense()
    const press = this.opened.session.toQuiblo.open(message.rest())
    // The first thing that opens is what shows that the phone has the key.
    if (!this.isConnected) {
      this.isConnected = true
      return { event: { type: 'connected', phone: this.opened.phone } }
    }
    if (press[0] === PRESS.TEXT) return { event: { type: 'typed', text: written(press.subarray(1)) } }
    const key = BUTTONS[press[1] ?? -1]
    const state = STATES[press[2] ?? -1]
    // What a newer phone may say and this does not know is left out, and is no reason to hang up.
    return press[0] === PRESS.BUTTON && key && state ? { event: { type: 'pressed', key, state } } : {}
  }
}

export interface ReceiverHandlers {
  onState(state: { readonly question: RemoteQuestion | null; readonly connected: readonly string[] }): void
  onPress(key: PadKey, state: KeyState): void
  onText(text: string): void
}

/** What to send, and to whom. */
export interface Outgoing {
  readonly link: string
  readonly message: Bytes
}

interface Link {
  readonly side: QuibloSide
  phone: KnownPhone | null
  readonly held: Set<PadKey>
}

/**
 * Every phone that is near this Quiblo, each a [QuibloSide] of its own under the name its link has.
 *
 * One thing at a time: whoever calls [receive] waits for it before calling anything here again.
 */
export class QuibloReceiver {
  /** While somebody looks at the screen that asks for a new phone. */
  isWaitingForNew = false

  private readonly links = new Map<string, Link>()
  /** The link the question is about. There is one at a time: a second phone would change the number under a thumb. */
  private asking: string | null = null
  private question: RemoteQuestion | null = null

  constructor(
    private readonly card: QuibloCard,
    private readonly phones: () => readonly KnownPhone[],
    private readonly handlers: ReceiverHandlers,
    private readonly chance: Chance = SYSTEM_CHANCE,
  ) {}

  /** One message from [link]. The answer goes back, and then it is hung up on if it `isOver`. */
  async receive(link: string, message: Bytes): Promise<{ readonly answer?: Bytes; readonly isOver: boolean }> {
    const from = this.linkOf(link)
    const { answer, event, isOver = false } = await from.side.receive(message)
    if (event?.type === 'asked') {
      this.asking = link
      this.question = event.question
      this.show()
    } else if (event?.type === 'connected') {
      from.phone = event.phone
      this.show()
    } else if (event?.type === 'pressed') this.press(from, event.key, event.state)
    else if (event?.type === 'typed') this.handlers.onText(event.text)
    if (isOver) this.gone(link)
    return { ...(answer && { answer }), isOver }
  }

  /** Yes: the phone is to be known before what goes out is sent. */
  accept(): (Outgoing & { readonly phone: KnownPhone }) | null {
    const link = this.asking
    const yes = link === null ? null : this.links.get(link)?.side.accept()
    if (link === null || !yes) return null
    this.answered()
    return { link, ...yes }
  }

  refuse(): Outgoing | null {
    const link = this.asking
    const side = link === null ? null : this.links.get(link)?.side
    if (link === null || !side) return null
    this.answered()
    return { link, message: side.refuse() }
  }

  /** The phone went away, and lets go of whatever it was holding down. */
  gone(link: string): void {
    const former = this.links.get(link)
    if (!former) return
    this.links.delete(link)
    former.held.forEach((key) => this.handlers.onPress(key, 'up'))
    if (this.asking === link) this.answered()
    else if (former.phone) this.show()
  }

  /** The phone may no longer be the remote, and whatever link it has is told so. */
  forget(phone: KnownPhone): Outgoing[] {
    const its = Array.from(this.links).filter(([, link]) => link.phone && isSameKey(link.phone, phone))
    return its.map(([link]) => {
      this.gone(link)
      return { link, message: say(KIND.BYE) }
    })
  }

  /** Nobody is to press anything any more, and whatever is held down is let go of. */
  close(): void {
    Array.from(this.links.keys()).forEach((link) => this.gone(link))
  }

  private linkOf(name: string): Link {
    const held = this.links.get(name)
    if (held) return held
    const isWaiting = () => this.isWaitingForNew && (this.asking === null || this.asking === name)
    const link: Link = {
      side: new QuibloSide(this.card, this.phones, isWaiting, this.chance), phone: null, held: new Set(),
    }
    this.links.set(name, link)
    return link
  }

  private press({ held }: Link, key: PadKey, state: KeyState): void {
    const wasHeld = held.has(key)
    if (state === 'down') held.add(key)
    if (state === 'up') held.delete(key)
    if (wasHeld !== (state === 'down')) this.handlers.onPress(key, state)
  }

  private answered(): void {
    this.asking = null
    this.question = null
    this.show()
  }

  private show(): void {
    const names = Array.from(this.links.values()).flatMap(({ phone }) => (phone ? [phone.name] : []))
    this.handlers.onState({ question: this.question, connected: Array.from(new Set(names)) })
  }
}

export const isSameKey = (one: KnownPhone, other: KnownPhone): boolean => one.key.join() === other.key.join()
