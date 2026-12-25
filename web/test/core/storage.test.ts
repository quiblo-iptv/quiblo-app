/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { IDBFactory, IDBKeyRange } from 'fake-indexeddb'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Storage } from '../../src/core/library'
import { createSecrets } from '../../src/core/secrets'
import { memoryStorage, openStorage } from '../../src/core/storage'

let connections: IDBDatabase[]
beforeEach(() => {
  const factory = new IDBFactory()
  connections = []
  const open = factory.open.bind(factory)
  factory.open = (name, version) => {
    const request = open(name, version)
    request.addEventListener('success', () => connections.push(request.result))
    return request
  }
  vi.stubGlobal('indexedDB', factory)
  vi.stubGlobal('IDBKeyRange', IDBKeyRange)
})
afterEach(() => { vi.unstubAllGlobals() })

describe('the storage', () => {
  it('keeps what structured clone takes, over a launch', async () => {
    const storage = await openStorage()
    const value = { ids: new Int32Array([1, 2]), names: new Map([['a', 1]]) }
    await storage.set('catalogue/1/VOD', value)
    await storage.set('catalogue/1/LIVE', 1)
    await storage.set('catalogue', 2)
    await storage.set('profiles', 3)
    const again = await openStorage()
    expect(await again.get('catalogue/1/VOD')).toEqual(value)
    expect((await again.keys('catalogue/')).slice().sort()).toEqual(['catalogue/1/LIVE', 'catalogue/1/VOD'])
    await again.remove('catalogue/1/VOD')
    expect(await again.get('catalogue/1/VOD')).toBeUndefined()
    expect(await again.get('nothing')).toBeUndefined()
  })

  it('opens another connection when a television has lost the first', async () => {
    const storage = await openStorage()
    await storage.set('a', 1)
    connections[0]?.close()
    expect(await Promise.all([storage.get('a'), storage.set('b', 2)])).toEqual([1, undefined])
    expect(connections).toHaveLength(2)
    expect(await storage.get('b')).toBe(2)
  })

  it('tries again after a connection could not be had', async () => {
    const storage = await openStorage()
    await storage.set('a', 1)
    connections[0]?.close()
    const working = indexedDB
    vi.stubGlobal('indexedDB', { open: () => { throw new Error('not now') } })
    await expect(storage.get('a')).rejects.toThrow('not now')
    vi.stubGlobal('indexedDB', working)
    expect(await storage.get('a')).toBe(1)
  })

  it('refuses what cannot be written, and goes on', async () => {
    const storage = await openStorage()
    await expect(storage.set('a', () => undefined)).rejects.toMatchObject({ name: 'DataCloneError' })
    await storage.set('a', 1)
    expect(await storage.get('a')).toBe(1)
  })

  it.each([
    ['there is none', undefined], ['it will not open', { open: () => { throw new Error('denied') } }],
  ])('is memory when %s', async (_, broken) => {
    vi.stubGlobal('indexedDB', broken)
    const storage = await openStorage()
    await storage.set('a/1', 1)
    expect([await storage.get('a/1'), await storage.keys('a/')]).toEqual([1, ['a/1']])
  })
})

describe('the secrets', () => {
  const ACCOUNT = { username: 'somebody', password: 'pässword?&' }

  async function everything(storage: Storage): Promise<string> {
    const values = await Promise.all((await storage.keys('')).map((key) => storage.get(key)))
    const text = (value: unknown): string => {
      if (value instanceof ArrayBuffer) return new TextDecoder('latin1').decode(value)
      if (ArrayBuffer.isView(value)) return new TextDecoder('latin1').decode(value)
      return value && typeof value === 'object' ? Object.values(value).map(text).join('\n') : String(value)
    }
    return values.map(text).join('\n')
  }

  it('are there at the next launch, and lie nowhere in the clear', async () => {
    const storage = await openStorage()
    const secrets = await createSecrets(storage)
    await secrets.setCredentials(1, ACCOUNT)
    await secrets.setTmdbKey('film-key')
    await secrets.setRemote({ id: [1], phones: [{ name: 'my-phone', key: [2] }] })
    const again = await createSecrets(await openStorage())
    expect(await again.credentials(1)).toEqual(ACCOUNT)
    expect(await again.tmdbKey()).toBe('film-key')
    expect(await again.remote()).toEqual({ id: [1], phones: [{ name: 'my-phone', key: [2] }] })
    expect(await again.credentials(2)).toBeNull()
    expect(await storage.keys('secrets/source/')).toEqual(['secrets/source/1'])
    const written = await everything(storage)
    for (const secret of ['somebody', 'ssword', 'film-key', 'my-phone']) expect(written).not.toContain(secret)
  })

  it('are sealed with a key that cannot be read out', async () => {
    const storage = await openStorage()
    await createSecrets(storage)
    const key = await storage.get<CryptoKey>('secrets/key')
    expect(key?.extractable).toBe(false)
    await expect(crypto.subtle.exportKey('raw', key as CryptoKey)).rejects.toThrow()
  })

  it('are never the same twice, and never another one\'s', async () => {
    const storage = await openStorage()
    const secrets = await createSecrets(storage)
    await secrets.setCredentials(1, ACCOUNT)
    const first = await storage.get<{ iv: Uint8Array }>('secrets/source/1')
    await secrets.setCredentials(1, ACCOUNT)
    expect((await storage.get<{ iv: Uint8Array }>('secrets/source/1'))?.iv).not.toEqual(first?.iv)
    await storage.set('secrets/source/2', first)
    expect(await (await createSecrets(storage)).credentials(2)).toBeNull()
  })

  it('are gone when they are taken out', async () => {
    const storage = await openStorage()
    const secrets = await createSecrets(storage)
    await secrets.setCredentials(1, ACCOUNT)
    await secrets.setCredentials(1, null)
    expect(await secrets.credentials(1)).toBeNull()
    expect(await storage.keys('secrets/source/')).toEqual([])
  })

  it('last until the app is closed, and are written nowhere, when nothing can be encrypted', async () => {
    vi.stubGlobal('crypto', { getRandomValues: crypto.getRandomValues.bind(crypto) })
    const storage = memoryStorage()
    const secrets = await createSecrets(storage)
    await secrets.setCredentials(1, ACCOUNT)
    expect(await secrets.credentials(1)).toEqual(ACCOUNT)
    expect(await storage.keys('')).toEqual([])
    expect(await (await createSecrets(storage)).credentials(1)).toBeNull()
  })

  it('are written nowhere when the key cannot be kept', async () => {
    const storage: Storage = { ...memoryStorage(), set: () => Promise.reject(new Error('full')) }
    const secrets = await createSecrets(storage)
    await secrets.setCredentials(1, ACCOUNT)
    expect(await secrets.credentials(1)).toEqual(ACCOUNT)
    expect(await storage.keys('')).toEqual([])
  })

  it('are asked for again when what sealed them is gone', async () => {
    const storage = await openStorage()
    await (await createSecrets(storage)).setCredentials(1, ACCOUNT)
    await storage.remove('secrets/key')
    expect(await (await createSecrets(storage)).credentials(1)).toBeNull()
  })
})
