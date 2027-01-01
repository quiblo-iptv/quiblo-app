/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import type { Library } from '../../src/core/library'
import type { Channel } from '../../src/core/model'
import { add, DAY, listed, named, namesOf, NOW, watchedEntry, watching, XTREAM } from './world'

/** What somebody has seen (FEAT-054). Ported from `WatchedRepositoryTest.kt`. */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers() })

const PANEL = {
  ...listed('LIVE', ['News']),
  ...listed('VOD', ['Ferry (1984)', 'Ferry (1984) 4K', 'Ferry (2021)', 'ليالي الصيف', 'باب البحر', 'Harbour']),
  ...listed('SERIES', ['Ferry (1984)']),
}
/** The provider has been read by then, which takes a moment. */
async function opened() {
  const made = await watching(PANEL)
  vi.setSystemTime(NOW)
  return made
}
const films = (library: Library) => library.catalogue.browse('VOD', null)
const at = (library: Library, index: number) => films(library)[index] as Channel
const onTheList = (library: Library) => library.seen.list().map((it) => [it.channel.name, it.at])

it('is seen on every listing of one title, and not on its remake or the series of its name', async () => {
  const { library } = await opened()
  const heard = vi.fn()
  library.on(['watched'], heard)
  expect(await library.seen.toggle(at(library, 1))).toMatchObject({ removed: [] })
  expect(films(library).map((it) => library.seen.at(it))).toEqual([NOW, NOW, null, null, null, null])
  expect(library.seen.at(library.catalogue.browse('SERIES', null)[0] as Channel)).toBeNull()
  expect(heard).toHaveBeenCalled()
})

it('is one Arabic film and not all of them (BUG-081)', async () => {
  const { library } = await opened()
  await library.seen.toggle(named(library, 'ليالي الصيف'))
  expect(library.seen.at(named(library, 'باب البحر'))).toBeNull()
})

it('is taken back from every listing, and put back with the day it had', async () => {
  const { library } = await opened()
  await library.seen.toggle(at(library, 1))
  vi.setSystemTime(NOW + DAY)
  await library.seen.toggle(named(library, 'Harbour'))
  const change = await library.seen.toggle(at(library, 0))
  expect(change.removed).toHaveLength(1)
  expect(onTheList(library)).toEqual([['Harbour', NOW + DAY]])
  await library.seen.undo(change)
  expect(onTheList(library)).toEqual([['Harbour', NOW + DAY], ['Ferry (1984) 4K', NOW]])
  await library.seen.undo(await library.seen.toggle(named(library, 'باب البحر')))
  expect(onTheList(library)).toHaveLength(2)
})

it('is one person\'s, and never a channel', async () => {
  const { library } = await opened()
  await library.seen.toggle(named(library, 'News'))
  await library.seen.toggle(named(library, 'Harbour'))
  expect(onTheList(library)).toEqual([['Harbour', NOW]])
  const other = await library.profiles.add('Other', null)
  await library.profiles.select(other?.id ?? 0)
  expect(onTheList(library)).toEqual([])
  await library.profiles.select(1)
  expect(onTheList(library)).toEqual([['Harbour', NOW]])
})

it('is on the next account too, when that has the same title', async () => {
  const made = await opened()
  await made.library.seen.toggle(named(made.library, 'Harbour'))
  await made.library.seen.toggle(at(made.library, 0))
  await made.library.sources.remove(1)
  Object.assign(made.panel, listed('VOD', ['Other', 'EN| Harbour HD', 'Ferry (2021)']))
  await add(made.library, { ...XTREAM, name: 'Next' })
  expect(onTheList(made.library)).toEqual([['EN| Harbour HD', NOW]])
  expect(namesOf(films(made.library).filter((it) => made.library.seen.at(it) !== null))).toEqual(['EN| Harbour HD'])
})

it('is there at the next launch', async () => {
  const made = await opened()
  await made.library.seen.toggle(named(made.library, 'Harbour'))
  await vi.advanceTimersByTimeAsync(2_000)
  const again = await made.reopened()
  await again.profiles.select(1)
  expect(onTheList(again)).toEqual([['Harbour', NOW]])
})

it('starts with the films that were finished before there was a list, and keeps them when their account goes', async () => {
  const made = await opened()
  const ferry = at(made.library, 2)
  const series = made.library.catalogue.browse('SERIES', null)[0] as Channel
  for (const entry of [
    watchedEntry(named(made.library, 'Harbour'), 50), watchedEntry(ferry, 96),
    { ...watchedEntry(series, 99), key: 'http://example.invalid/e1', seriesKey: series.key },
  ]) await made.library.history.save(entry)
  // As the version before this one left it.
  await made.storage.remove('profile/1/watched')
  const again = await made.reopened()
  await again.profiles.select(1)
  expect(onTheList(again)).toEqual([['Ferry (2021)', NOW]])
  await again.sources.remove(1)
  expect(await made.storage.get('profile/1/watched')).toMatchObject([{ title: 'Ferry (2021)' }])
  // An empty list that somebody emptied is not one from before.
  await made.storage.set('profile/1/watched', [])
  const last = await made.reopened()
  await last.profiles.select(1)
  expect(onTheList(last)).toEqual([])
})
