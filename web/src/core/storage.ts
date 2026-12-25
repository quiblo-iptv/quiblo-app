/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Storage } from './library'

/**
 * What is kept between launches, in IndexedDB: the only store a page has that takes a catalogue.
 *
 * One table of records by name. What is in a record is its owner's business.
 */
const DATABASE = 'quiblo'
const RECORDS = 'records'

/** Memory instead, when the machine will not open a database: a private window, a full disk. The app then works until it is closed. */
export async function openStorage(): Promise<Storage> {
  try {
    return databaseStorage(await openDatabase())
  } catch {
    return memoryStorage()
  }
}

export function memoryStorage(): Storage {
  const records = new Map<string, unknown>()
  return {
    async get<T>(key: string) {
      return records.get(key) as T | undefined
    },
    async set(key, value) {
      records.set(key, value)
    },
    async remove(key) {
      records.delete(key)
    },
    async keys(prefix) {
      return [...records.keys()].filter((key) => key.startsWith(prefix))
    },
  }
}

function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DATABASE, 1)
    request.onupgradeneeded = () => request.result.createObjectStore(RECORDS)
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
    request.onblocked = () => reject(new Error('blocked'))
  })
}

function databaseStorage(opened: IDBDatabase): Storage {
  // A television that slept can wake up with the connection gone, and not every engine says so before it is used.
  let database = opened
  let opening: Promise<IDBDatabase> | null = null

  function reopened(): Promise<IDBDatabase> {
    opening ??= openDatabase().then(
      (again) => { opening = null; return database = again },
      (error: unknown) => { opening = null; throw error },
    )
    return opening
  }

  const perform = <T>(connection: IDBDatabase, mode: IDBTransactionMode, ask: (records: IDBObjectStore) => IDBRequest<T>) =>
    new Promise<T>((resolve, reject) => {
      const transaction = connection.transaction(RECORDS, mode)
      const request = ask(transaction.objectStore(RECORDS))
      // Written means that the transaction is through and not that the request was accepted.
      transaction.oncomplete = () => resolve(request.result)
      transaction.onabort = () => reject(transaction.error)
      transaction.onerror = () => reject(transaction.error)
    })

  async function run<T>(mode: IDBTransactionMode, ask: (records: IDBObjectStore) => IDBRequest<T>): Promise<T> {
    try {
      return await perform(database, mode, ask)
    } catch (error) {
      if ((error as { readonly name?: string } | null)?.name !== 'InvalidStateError') throw error
      return perform(await reopened(), mode, ask)
    }
  }

  return {
    get: <T>(key: string) => run('readonly', (records) => records.get(key) as IDBRequest<T | undefined>),
    set: async (key, value) => {
      await run('readwrite', (records) => records.put(value, key))
    },
    remove: async (key) => {
      await run('readwrite', (records) => records.delete(key))
    },
    keys: async (prefix) =>
      (await run('readonly', (records) => records.getAllKeys(IDBKeyRange.bound(prefix, `${prefix}\uffff`)))).map(String),
  }
}

/**
 * The same storage, for callers that have an answer without it.
 *
 * A write that fails, on a disk that is full, costs what was not written and nothing else: the app goes on with
 * what it has in memory, and no screen hears of it.
 */
export function forgiving(storage: Storage): Storage {
  return {
    get: <T>(key: string) => storage.get<T>(key).catch(() => undefined),
    set: (key, value) => storage.set(key, value).catch(() => undefined),
    remove: (key) => storage.remove(key).catch(() => undefined),
    keys: (prefix) => storage.keys(prefix).catch(() => []),
  }
}
