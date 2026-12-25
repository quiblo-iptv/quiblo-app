/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Bytes } from '../src/core/remote/keys'
import { agree, join, numberOf, openSession, phoneId, sha256, SYSTEM_CHANCE, toBytes, type Session } from '../src/core/remote/keys'
import { KIND } from '../src/core/remote/receiver'

/** The phone's end, as short as it can be: `PhoneSide.kt` is the real one. */
export class Phone {
  key: Bytes | null = null
  private session: Session | null = null

  /** [say] sends a message, and gives what is answered, or null where nothing is. */
  constructor(readonly name: string, private readonly say: (message: Bytes) => Promise<Bytes | null>) {}

  /** Asks to be let in, and gives the number on its screen, or null where nobody is waiting for it. */
  async pair(tamper: (key: Bytes) => Bytes = (it) => it): Promise<string | null> {
    const { own, shown } = await SYSTEM_CHANCE.keyPair()
    const nonce = SYSTEM_CHANCE.nonce()
    const answer = await this.say(message(KIND.PAIR, await sha256(shown, nonce), toBytes(this.name)))
    if (answer?.[0] !== KIND.ANSWER) return null
    const theirs = answer.slice(1, 66)
    const theirNonce = answer.slice(66)
    await this.say(message(KIND.REVEAL, tamper(shown), nonce))
    this.key = await agree(own, theirs, nonce, theirNonce)
    return numberOf(shown, theirs, nonce, theirNonce)
  }

  /** Gives the name that only a Quiblo with the key can have sealed, or null where it does not know this phone. */
  async open(): Promise<string | null> {
    const key = this.key as Bytes
    const nonce = SYSTEM_CHANCE.nonce()
    const answer = await this.say(message(KIND.OPEN, await phoneId(key), nonce))
    if (answer?.[0] !== KIND.OPENED) return null
    this.session = await openSession(key, nonce, answer.slice(1, 17))
    const name = new TextDecoder().decode(this.session.toPhone.open(answer.slice(17)))
    await this.press(0)
    return name
  }

  press = (...bytes: number[]) => this.say(this.sealed(new Uint8Array(bytes)))
  type = (text: string) => this.say(this.sealed(join(new Uint8Array([2]), toBytes(text))))
  sealed = (press: Bytes): Bytes => message(KIND.SEALED, (this.session as Session).toQuiblo.close(press))
}

export const message = (kind: number, ...parts: Bytes[]): Bytes => join(new Uint8Array([kind]), ...parts)
