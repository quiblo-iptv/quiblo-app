/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { DEFAULTS } from '../../src/core/settings'
import { listed, named, namesOf, NOW, settled, watchedEntry, watching, world } from './world'

/** Ported from `ProfileRepositoryTest.kt`, `TitleOpinionRepositoryTest.kt` and the tests of the settings. */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers() })

const names = (library: { profiles: { all(): readonly { name: string }[] } }) => library.profiles.all().map((it) => it.name)

describe('who is watching', () => {
  it('is nobody until somebody is chosen, at each launch', async () => {
    const made = await world()
    expect(made.library.profiles.active()).toBeNull()
    const someone = await made.library.profiles.add('  Someone ', 'fox')
    expect(someone).toMatchObject({ name: 'Someone', avatar: 'fox', isGuest: false })
    await made.library.profiles.select(someone?.id ?? 0)
    expect(made.library.profiles.active()).toEqual(someone)
    const again = await made.reopened()
    expect([again.profiles.active(), names(again)]).toEqual([null, ['Someone']])
  })

  it('has a name of their own', async () => {
    const { profiles } = (await world()).library
    const one = await profiles.add('One', null)
    expect(await profiles.add(' ', null)).toBeNull()
    expect(await profiles.add('ONE', null)).toBeNull()
    await profiles.select(one?.id ?? 0)
    expect(await profiles.rename(one?.id ?? 0, ' Uno ')).toBe(true)
    expect(profiles.active()?.name).toBe('Uno')
    expect(await profiles.rename(one?.id ?? 0, '  ')).toBe(false)
    expect(await profiles.rename(99, 'Nobody')).toBe(false)
    await profiles.setAvatar(one?.id ?? 0, 'owl')
    expect(profiles.active()).toMatchObject({ name: 'Uno', avatar: 'owl' })
  })

  it('can be a guest, of whom there is one and nothing stays (AC-PROF-02)', async () => {
    const made = await watching(listed('VOD', ['A']))
    const { library } = made
    const guest = await library.profiles.startGuest('Guest')
    expect(library.profiles.active()).toEqual(guest)
    expect(await library.profiles.rename(guest.id, 'Me')).toBe(false)
    await library.settings.set('seekSeconds', 30)
    await library.history.save(watchedEntry(named(library, 'A'), 40))
    expect(await made.storage.keys(`profile/${guest.id}/`)).not.toEqual([])
    const second = await library.profiles.startGuest('Guest')
    expect(library.profiles.all().filter((it) => it.isGuest)).toEqual([second])
    expect(library.history.continueWatching(['VOD'])).toEqual([])
    await library.profiles.signOut()
    expect([names(library), library.profiles.active()]).toEqual([['Someone'], null])
    expect(await made.storage.keys(`profile/${guest.id}/`)).toEqual([])
  })

  it('leaves nothing of a guest who never signed out, nor of anybody who is gone', async () => {
    const made = await world()
    const guest = await made.library.profiles.startGuest('Guest')
    await made.library.settings.set('seekSeconds', 30)
    await made.storage.set('profile/77/settings', { seekSeconds: 5 })
    const again = await made.reopened()
    expect(names(again)).toEqual([])
    expect(await made.storage.keys(`profile/${guest.id}/`)).toEqual([])
    expect(await made.storage.keys('profile/')).toEqual([])
  })

  it('takes everything along when removed', async () => {
    const made = await watching(listed('VOD', ['A']))
    const { library } = made
    await library.titles.setOpinion('A', 'VOD', 'UP')
    await library.profiles.remove(1)
    expect([names(library), library.profiles.active()]).toEqual([[], null])
    expect(await made.storage.keys('profile/')).toEqual([])
    expect(library.titles.opinion('A')).toBe('NONE')
  })
})

describe('the settings', () => {
  it('are each person\'s own, except whether to look for updates (Amendment 12)', async () => {
    const made = await world()
    const { library } = made
    const [one, two] = [await library.profiles.add('One', null), await library.profiles.add('Two', null)]
    await library.profiles.select(one?.id ?? 0)
    expect(library.settings.current()).toEqual(DEFAULTS)
    await library.settings.set('seekSeconds', 30)
    await library.settings.set('checkUpdates', false)
    await library.profiles.select(two?.id ?? 0)
    expect(library.settings.current()).toMatchObject({ seekSeconds: 10, checkUpdates: false })
    const again = await made.reopened()
    await again.profiles.select(one?.id ?? 0)
    expect(again.settings.current()).toMatchObject({ seekSeconds: 30, checkUpdates: false })
  })

  it('never hide the last tab', async () => {
    const { settings } = (await world()).library
    for (const tab of ['LIVE', 'MOVIES', 'SERIES', 'FAVOURITES'] as const) await settings.setTabHidden(tab, true)
    expect(settings.current().hiddenTabs).toEqual(['LIVE', 'MOVIES', 'SERIES'])
    await settings.setTabHidden('MOVIES', false)
    expect(settings.current().hiddenTabs).toEqual(['LIVE', 'SERIES'])
  })

  it('tell the screens once what changed, and not after they stopped listening', async () => {
    const { library } = await world()
    const heard = vi.fn()
    const stop = library.on(['settings', 'catalogue'], heard)
    await library.settings.set('mergeDuplicateTitles', true)
    expect(heard).toHaveBeenCalledTimes(1)
    stop()
    await library.settings.set('mergeDuplicateTitles', false)
    expect(heard).toHaveBeenCalledTimes(1)
  })
})

describe('a change', () => {
  it('is there to be seen by whoever is told of it', async () => {
    const { library } = await watching(listed('VOD', ['A']))
    const a = named(library, 'A')
    const seen: unknown[] = []
    library.on(['settings'], () => seen.push(library.settings.current().seekSeconds))
    library.on(['favourites'], () => seen.push(library.catalogue.isFavourite(a)))
    library.on(['history'], () => seen.push(library.history.resumePosition(1, a.key)))
    library.on(['categories'], () => seen.push(library.catalogue.categories('VOD').length))
    library.on(['titles'], () => seen.push(library.titles.opinion('A')))
    library.on(['profiles'], () => seen.push(library.profiles.active()?.name ?? null))
    await library.settings.set('seekSeconds', 30)
    await library.catalogue.toggleFavourite(a)
    await library.history.save(watchedEntry(a, 40))
    await library.catalogue.hideCategory('VOD', 'All', true)
    await library.titles.setOpinion('A', 'VOD', 'UP')
    await library.profiles.rename(1, 'Renamed')
    expect(seen).toEqual([30, true, 40, 0, 'UP', 'Renamed'])
  })
})

describe('an opinion', () => {
  it('is about a title, however it is spelled, and one person\'s', async () => {
    const { library } = await watching(listed('VOD', ['A']))
    const { titles } = library
    await titles.setOpinion('Heat (1995) 4K', 'VOD', 'UP')
    expect(titles.opinion('HEAT 1995')).toBe('UP')
    await titles.setOpinion('مسلسل الاختيار', 'SERIES', 'UP')
    expect(titles.opinion('مسلسل آخر')).toBe('NONE')
    const other = await library.profiles.add('Other', null)
    await library.profiles.select(other?.id ?? 0)
    expect(titles.opinion('Heat (1995)')).toBe('NONE')
    await library.profiles.select(1)
    await titles.setOpinion('Heat', 'VOD', 'NONE')
    expect(titles.opinion('Heat (1995)')).toBe('NONE')
  })
})

describe('what one person sees', () => {
  it('changes hands all at once', async () => {
    const { library } = await watching(listed('VOD', ['A', 'B']))
    await library.catalogue.toggleFavourite(named(library, 'A'))
    await library.history.save(watchedEntry(named(library, 'B'), 40))
    const other = await library.profiles.add('Other', null)
    await library.profiles.select(other?.id ?? 0)
    expect([library.catalogue.favourites(), library.history.continueWatching(['VOD'])]).toEqual([[], []])
    await settled(library.profiles.select(1))
    expect(namesOf(library.catalogue.favourites())).toEqual(['A'])
    expect(library.history.continueWatching(['VOD'])).toHaveLength(1)
  })
})
