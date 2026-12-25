/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * What Chromium 68 does not have and this app uses. Each does what the standard says for the arguments used here.
 *
 * Imported first by `main.tsx`. The build rewrites newer syntax by itself, and knows nothing about these.
 */
function define(target: object, name: string, value: unknown) {
  if (!(name in target)) Object.defineProperty(target, name, { value, configurable: true, writable: true })
}

define(window, 'globalThis', window)
define(window, 'queueMicrotask', (task: () => void) => {
  Promise.resolve().then(task).catch((error) => setTimeout(() => { throw error }))
})
define(Array.prototype, 'flat', function flat(this: unknown[]) {
  return ([] as unknown[]).concat(...this)
})
define(Array.prototype, 'flatMap', function flatMap(this: unknown[], map: (item: unknown, index: number) => unknown) {
  return ([] as unknown[]).concat(...this.map(map))
})
define(Array.prototype, 'at', function at(this: unknown[], index: number) {
  return this[index < 0 ? this.length + index : index]
})
define(Object, 'fromEntries', (entries: Iterable<[string, unknown]>) => {
  const result: Record<string, unknown> = {}
  for (const [key, value] of entries) result[key] = value
  return result
})
define(Promise, 'allSettled', (promises: Iterable<Promise<unknown>>) =>
  Promise.all(Array.from(promises, (promise) => Promise.resolve(promise).then(
    (value) => ({ status: 'fulfilled', value }),
    (reason) => ({ status: 'rejected', reason }),
  ))))

export {}
