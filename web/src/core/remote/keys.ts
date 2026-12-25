/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { chacha20poly1305 } from '@noble/ciphers/chacha.js'

/**
 * The keys of Quiblo Remote: `RemoteKeys.kt`, whose recorded numbers `remote.test.ts` has too. When one of them has to
 * change, phones that are out there stop being the remote.
 *
 * The engine's own cryptography does what it can. ChaCha20-Poly1305 is not among that, in any engine there is.
 */
export type Bytes = Uint8Array<ArrayBuffer>

export const NONCE_BYTES = 16
export const HASH_BYTES = 32
/** An uncompressed point of P-256. */
export const PUBLIC_KEY_BYTES = 65
export const ID_BYTES = 8

const CURVE = { name: 'ECDH', namedCurve: 'P-256' }
const SECRET_BITS = 256
const CIPHER_NONCE_BYTES = 12
const NUMBERS = 1_000_000
const DIGITS = 6

const letters = new TextEncoder()
export const toBytes = (text: string): Bytes => letters.encode(text)

export function join(...parts: readonly Uint8Array[]): Bytes {
  const whole = new Uint8Array(parts.reduce((size, part) => size + part.length, 0))
  let at = 0
  for (const part of parts) {
    whole.set(part, at)
    at += part.length
  }
  return whole
}

/** Where a conversation gets what must not be guessed. A test has its own, so that one can be recorded. */
export interface Chance {
  nonce(): Bytes
  keyPair(): Promise<KeyPair>
}

export interface KeyPair {
  readonly own: CryptoKey
  /** The bare point, for the other side. */
  readonly shown: Bytes
}

export const SYSTEM_CHANCE: Chance = {
  nonce: () => crypto.getRandomValues(new Uint8Array(NONCE_BYTES)),
  keyPair: async () => {
    const { privateKey, publicKey } = await crypto.subtle.generateKey(CURVE, false, ['deriveBits'])
    return { own: privateKey, shown: new Uint8Array(await crypto.subtle.exportKey('raw', publicKey)) }
  },
}

export async function sha256(...parts: readonly Uint8Array[]): Promise<Bytes> {
  return new Uint8Array(await crypto.subtle.digest('SHA-256', join(...parts)))
}

async function hmac(key: Bytes, message: Bytes): Promise<Bytes> {
  const held = await crypto.subtle.importKey('raw', key, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return new Uint8Array(await crypto.subtle.sign('HMAC', held, message))
}

/** HKDF with SHA-256, of which one block is all that is ever needed. */
async function derive(secret: Bytes, salt: Bytes, purpose: string): Promise<Bytes> {
  return hmac(await hmac(salt, secret), join(toBytes(`Quiblo Remote 1 ${purpose}`), new Uint8Array([1])))
}

/** The one secret a phone and a Quiblo have together. Fails when [theirs] is no point of the curve. */
export async function agree(own: CryptoKey, theirs: Bytes, phoneNonce: Bytes, quibloNonce: Bytes): Promise<Bytes> {
  const point = await crypto.subtle.importKey('raw', theirs, CURVE, false, [])
  const secret = await crypto.subtle.deriveBits({ name: 'ECDH', public: point }, own, SECRET_BITS)
  return fromSecret(new Uint8Array(secret), phoneNonce, quibloNonce)
}

export const fromSecret = (secret: Bytes, phoneNonce: Bytes, quibloNonce: Bytes): Promise<Bytes> =>
  derive(secret, join(phoneNonce, quibloNonce), 'pair')

/** How the phone calls itself. It says nothing about the key to somebody who hears it. */
export const phoneId = async (key: Bytes): Promise<Bytes> =>
  (await derive(key, new Uint8Array(HASH_BYTES), 'id')).slice(0, ID_BYTES)

export interface Session {
  readonly toQuiblo: Seal
  readonly toPhone: Seal
}

/** The two seals of one connection. Both nonces are in them, so what was sealed for another opens nothing here. */
export async function openSession(key: Bytes, phoneNonce: Bytes, quibloNonce: Bytes): Promise<Session> {
  const salt = join(phoneNonce, quibloNonce)
  return {
    toQuiblo: new Seal(await derive(key, salt, 'to Quiblo')),
    toPhone: new Seal(await derive(key, salt, 'to phone')),
  }
}

/**
 * Seals one direction of one connection, or opens it.
 *
 * Each message has the number of its place, and the number is not sent. So one that is lost, said twice, changed, or
 * out of its place does not open, and neither does anything after it.
 */
export class Seal {
  private count = 0

  constructor(private readonly key: Bytes) {}

  close(message: Uint8Array): Bytes {
    return this.cipher().encrypt(message) as Bytes
  }

  open(sealed: Uint8Array): Bytes {
    return this.cipher().decrypt(sealed) as Bytes
  }

  private cipher() {
    const nonce = new Uint8Array(CIPHER_NONCE_BYTES)
    // The place is a number of eight bytes. Four are more presses than anybody has in a thumb.
    new DataView(nonce.buffer).setUint32(CIPHER_NONCE_BYTES - 4, this.count++)
    return chacha20poly1305(this.key, nonce)
  }
}

/** The six digits on both screens. They differ when somebody in the middle has given each side a key of their own. */
export async function numberOf(
  phoneKey: Bytes, quibloKey: Bytes, phoneNonce: Bytes, quibloNonce: Bytes,
): Promise<string> {
  const hash = await sha256(toBytes('Quiblo Remote 1 number'), phoneKey, quibloKey, phoneNonce, quibloNonce)
  return String(new DataView(hash.buffer).getUint32(0) % NUMBERS).padStart(DIGITS, '0')
}
