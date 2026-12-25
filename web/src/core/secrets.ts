/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RemoteMemory, RemoteSecrets, Secrets, Storage } from './library'
import type { Credentials } from './model'
import { forgiving } from './storage'

/**
 * The accounts, the film database key and the keys of the phones that may be the remote, encrypted. Ported from `EncryptedCredentialStore.kt` and `TmdbKeyStore.kt`.
 *
 * AES-GCM, with a key made on this device that no script can read out: IndexedDB keeps the key object and not its
 * bytes. That stops a copied profile folder from being readable. It does not stop a script that runs in the app,
 * and nothing in a page could.
 *
 * Where a page may not encrypt (`crypto.subtle` is missing outside a secure context) or the key cannot be kept,
 * nothing is written at all. The passwords then last until the app is closed, and are asked for again. Writing
 * them in the clear is not a fallback.
 */
const KEY = 'secrets/key'
const TMDB = 'secrets/tmdb'
const REMOTE = 'secrets/remote'

interface Sealed {
  readonly iv: Uint8Array<ArrayBuffer>
  readonly data: ArrayBuffer
}

interface Vault {
  read(name: string): Promise<string | null>
  write(name: string, value: string | null): Promise<void>
}

export async function createSecrets(storage: Storage): Promise<Secrets & RemoteSecrets> {
  const vault = await openVault(storage).catch(() => null) ?? sessionVault()
  const account = (sourceId: number) => `secrets/source/${sourceId}`
  return {
    async credentials(sourceId) {
      const held = await vault.read(account(sourceId))
      return held === null ? null : JSON.parse(held) as Credentials
    },
    setCredentials: (sourceId, credentials) =>
      vault.write(account(sourceId), credentials && JSON.stringify(credentials)),
    tmdbKey: () => vault.read(TMDB),
    setTmdbKey: (key) => vault.write(TMDB, key),
    async remote() {
      const held = await vault.read(REMOTE)
      return held === null ? null : JSON.parse(held) as RemoteMemory
    },
    setRemote: (memory) => vault.write(REMOTE, JSON.stringify(memory)),
  }
}

function sessionVault(): Vault {
  const held = new Map<string, string>()
  return {
    async read(name) {
      return held.get(name) ?? null
    },
    async write(name, value) {
      if (value === null) held.delete(name)
      else held.set(name, value)
    },
  }
}

async function openVault(storage: Storage): Promise<Vault | null> {
  if (typeof crypto === 'undefined' || !crypto.subtle) return null
  const key = await keyFrom(storage)
  if (!key) return null
  // What could not be written is still good until the app is closed.
  const session = sessionVault()
  const records = forgiving(storage)
  // Bound to its name, so that one source's record cannot be passed off as another's.
  const algorithm = (name: string, iv: Uint8Array<ArrayBuffer>) =>
    ({ name: 'AES-GCM', iv, additionalData: new TextEncoder().encode(name) })
  return {
    async read(name) {
      const held = await session.read(name)
      if (held !== null) return held
      const sealed = await records.get<Sealed>(name)
      if (!sealed) return null
      try {
        const value = new TextDecoder().decode(await crypto.subtle.decrypt(algorithm(name, sealed.iv), key, sealed.data))
        await session.write(name, value)
        return value
      } catch {
        // Sealed with a key that is gone. It can never be read, and asking for the password again is the way out.
        return null
      }
    },
    async write(name, value) {
      await session.write(name, value)
      if (value === null) return records.remove(name)
      const iv = crypto.getRandomValues(new Uint8Array(12))
      const data = await crypto.subtle.encrypt(algorithm(name, iv), key, new TextEncoder().encode(value))
      return records.set(name, { iv, data } satisfies Sealed)
    },
  }
}

/** Null when a key can be made and not kept: what it sealed would be lost at the next launch. */
async function keyFrom(storage: Storage): Promise<CryptoKey | null> {
  const held = await storage.get<CryptoKey>(KEY)
  if (held) return held
  const made = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt'])
  await storage.set(KEY, made)
  return await storage.get<CryptoKey>(KEY) ? made : null
}
