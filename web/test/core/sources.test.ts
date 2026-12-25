/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Channel } from '../../src/core/model'
import { nameFrom } from '../../src/core/sources'
import { PANEL, RequestError } from './server'
import { add, DAY, listed, named, namesOf, NOW, settled, watchedEntry, watching, world, XTREAM } from './world'

/** Ported from `CatalogueMergeTest.kt`, `SourceEditTest.kt`, `LaunchSyncTest.kt` and the tests of `SourcesViewModel`. */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers() })

const PLAYLIST = { name: '', url: 'http://list.example.invalid/tv/home.m3u?password=secret/x', username: '', password: '' }
const entry = (name: string, address: string, id = '') => `#EXTINF:-1 tvg-id="${id}",${name}\nhttp://stream.example.invalid/${address}\n`
const later = (millis: number) => vi.setSystemTime(Date.now() + millis)
const HOUR = 60 * 60_000

describe('adding a source', () => {
  it('needs an address, and both halves of an account or neither', async () => {
    const { library } = await world()
    for (const form of [{ ...XTREAM, url: ' ' }, { ...XTREAM, password: '' }, { ...XTREAM, username: ' ' }]) {
      expect(library.sources.add(form)).toBeNull()
    }
    expect(library.sources.all()).toEqual([])
  })

  it('reads a playlist and names it after its file, not after the password in its address', async () => {
    const made = await world()
    made.other = () => `#EXTM3U\n${entry('One', '1.ts')}${entry('Two', '2.ts')}`
    expect(await add(made.library, PLAYLIST)).toEqual({ ok: true, sourceId: 1, count: 2, skipped: 0 })
    expect(made.library.sources.active()).toMatchObject({ name: 'home', kind: 'M3U', lastRefreshedAt: expect.any(Number) as number })
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['One', 'Two'])
    expect(nameFrom('http://list.example.invalid/')).toBe('Playlist')
  })

  it('keeps no password with the source, and none in the catalogue (AC-XT-04)', async () => {
    const made = await watching(listed('LIVE', ['One']))
    const stored = await Promise.all((await made.storage.keys('')).map((key) => made.storage.get(key)))
    expect(JSON.stringify(stored)).toContain('xtream:live/1001')
    expect(JSON.stringify(stored)).not.toContain('pass')
    expect(await made.library.sources.username(1)).toBe('user')
  })

  it.each([
    ['refused', '{"user_info":{"auth":0}}', 'refused'], ['down', new RequestError('unreachable'), 'unreachable'],
    ['empty', undefined, 'empty'], ['a page', '<html></html>', 'not-a-playlist'],
  ])('keeps a source that is %s, for trying again', async (_, account, error) => {
    const { library } = await world(account === undefined ? {} : { account })
    expect(await add(library)).toEqual({ ok: false, error })
    expect(library.sources.all()).toHaveLength(1)
    expect(library.catalogue.isEmpty('LIVE')).toBe(true)
  })

  it('shows the first one', async () => {
    const made = await watching(listed('LIVE', ['Of the panel']))
    made.other = () => `#EXTM3U\n${entry('Of the list', '1.ts')}`
    expect(await add(made.library, PLAYLIST)).toMatchObject({ ok: true, sourceId: 2 })
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['Of the panel'])
    await settled(made.library.sources.remove(1))
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['Of the list'])
  })

  it('does not leave the screens empty behind one that was mistyped (BUG-138)', async () => {
    const made = await world()
    let first: string | RequestError = new RequestError('unreachable')
    made.other = (url) => {
      if (!url.href.includes('mistyped')) return `#EXTM3U\n${entry('Of the right one', '1.ts')}`
      if (typeof first === 'string') return first
      throw first
    }
    expect(await add(made.library, { ...PLAYLIST, url: 'http://mistyped.example.invalid/a.m3u' })).toMatchObject({ ok: false })
    expect(made.library.sources.active()?.id).toBe(1)
    expect(await add(made.library, PLAYLIST)).toMatchObject({ ok: true, sourceId: 2 })
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['Of the right one'])
    const again = await made.reopened()
    expect(namesOf(again.catalogue.browse('LIVE', null))).toEqual(['Of the right one'])
    first = `#EXTM3U\n${entry('Of the first, after all', '2.ts')}`
    await settled(made.library.sources.refresh(1))
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['Of the first, after all'])
  })
})

describe('editing a source', () => {
  const NEW = { name: 'New name', url: 'http://new.example.invalid', username: 'other', password: '' }

  it('loads with what was changed, and an empty password keeps the stored one', async () => {
    const made = await watching(listed('LIVE', ['One']))
    await settled(made.library.sources.edit(1, NEW, 'HLS') ?? Promise.reject(new Error()))
    expect(made.library.sources.active()).toMatchObject({ id: 1, name: 'New name', url: NEW.url, liveFormat: 'HLS' })
    expect(await made.secrets.credentials(1)).toEqual({ username: 'other', password: 'pass' })
    expect(made.server.asked[made.server.asked.length - 1]).toContain(`http://new.example.invalid/player_api.php?${'username'}=other&password=pass`)
  })

  it('leaves everything as it was when the provider refuses it (BUG-042)', async () => {
    const made = await watching(listed('LIVE', ['One']))
    made.panel.account = 401
    expect(await settled(made.library.sources.edit(1, NEW, 'HLS') ?? Promise.reject(new Error()))).toEqual({ ok: false, error: 'refused' })
    expect(made.library.sources.active()).toMatchObject({ name: 'Panel', url: PANEL, liveFormat: 'AUTO' })
    expect(await made.secrets.credentials(1)).toEqual({ username: 'user', password: 'pass' })
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['One'])
  })

  it('needs an address and a name for the account', async () => {
    const { library } = await watching(listed('LIVE', ['One']))
    expect(library.sources.edit(1, { ...NEW, url: '' }, 'AUTO')).toBeNull()
    expect(library.sources.edit(1, { ...NEW, username: ' ' }, 'AUTO')).toBeNull()
    expect(library.sources.edit(7, NEW, 'AUTO')).toBeNull()
  })
})

describe('the refresh at launch', () => {
  const idsOf = (channels: readonly Channel[]) => channels.map((it) => [it.name, it.id])

  it('keeps what is still there, drops what is gone and dates what is new', async () => {
    const made = await watching(listed('VOD', [{ name: 'Stays', added: NOW - 9 * DAY }, { name: 'Goes', added: NOW - DAY }]))
    const [stays] = made.library.catalogue.browse('VOD', null)
    made.panel.get_vod_streams = JSON.stringify([{ stream_id: 9, name: 'Arrives' }, { stream_id: 2001, name: 'Stays, renamed' }])
    later(HOUR)
    await settled(made.library.sources.refreshStale())
    const films = made.library.catalogue.browse('VOD', null)
    expect(films.map((it) => [it.name, it.id === stays?.id, it.addedAt])).toEqual([
      ['Arrives', false, expect.any(Number)], ['Stays, renamed', true, NOW - 9 * DAY],
    ])
    expect(films[0]?.addedAt).toBeGreaterThanOrEqual(NOW + HOUR)
  })

  it('does not make a playlist without dates new on its second day', async () => {
    const made = await watching({ ...listed('VOD', ['A', 'B']), ...listed('SERIES', ['X']) })
    await settled(made.library.sources.refreshStale())
    expect(made.library.catalogue.recentlyAdded(5).orderedByDate).toBe(false)
    Object.assign(made.panel, listed('VOD', ['A', 'B', 'C']))
    later(HOUR)
    await settled(made.library.sources.refreshStale())
    const recent = made.library.catalogue.recentlyAdded(5)
    expect([namesOf(recent.items), recent.orderedByDate]).toEqual([['C'], true])
  })

  it('writes nothing and says nothing when there is nothing new', async () => {
    const made = await watching(listed('VOD', ['A', 'B']))
    const set = vi.spyOn(made.storage, 'set')
    const changed = vi.fn()
    made.library.on(['catalogue'], changed)
    const before = made.library.catalogue.browse('VOD', null)
    await settled(made.library.sources.refreshStale())
    expect(set.mock.calls.map(([key]) => key)).toEqual(['sources'])
    expect(changed).not.toHaveBeenCalled()
    expect(made.library.catalogue.browse('VOD', null)).toBe(before)
  })

  it('leaves alone what the panel did not answer about, and so does one that is asked for (BUG-071)', async () => {
    const made = await watching({ ...listed('LIVE', ['Channel']), ...listed('VOD', ['A']), ...listed('SERIES', ['X']) })
    made.panel.get_vod_streams = 503
    made.panel.get_series = 404
    await settled(made.library.sources.refreshStale())
    expect(namesOf(made.library.catalogue.browse('VOD', null))).toEqual(['A'])
    expect(made.library.catalogue.isEmpty('SERIES')).toBe(true)
    expect(await settled(made.library.sources.refresh(1))).toMatchObject({ ok: true, count: 1 })
    expect(namesOf(made.library.catalogue.browse('VOD', null))).toEqual(['A'])
  })

  it('takes a key that is listed twice for two, each with its new address (BUG-075)', async () => {
    const made = await world()
    let day = 'monday'
    let list = () => `#EXTM3U\n${entry('One SD', `${day}/sd`, 'one')}${entry('One HD', `${day}/hd`, 'one')}`
    made.other = () => list()
    await add(made.library, PLAYLIST)
    const before = idsOf(made.library.catalogue.browse('LIVE', null))
    day = 'tuesday'
    await settled(made.library.sources.refreshStale())
    const after = made.library.catalogue.browse('LIVE', null)
    expect(idsOf(after)).toEqual(before)
    expect(after.map((it) => it.streamUrl)).toEqual(['http://stream.example.invalid/tuesday/sd', 'http://stream.example.invalid/tuesday/hd'])
    list = () => `#EXTM3U\n${entry('One SD', `${day}/sd`, 'one')}`
    later(HOUR)
    await settled(made.library.sources.refreshStale())
    expect(idsOf(made.library.catalogue.browse('LIVE', null))).toEqual(before.slice(0, 1))
  })

  it('asks every source, one that is down too, and once for two callers', async () => {
    const made = await watching(listed('LIVE', ['One']))
    made.other = () => `#EXTM3U\n${entry('Two', '2.ts')}`
    await add(made.library, PLAYLIST)
    made.panel.account = new RequestError('timeout')
    const before = made.server.asked.length
    await settled(Promise.all([made.library.sources.refreshStale(), made.library.sources.refreshStale()]))
    expect(made.server.asked.slice(before).map((url) => new URL(url).hostname)).toEqual(['panel.example.invalid', 'list.example.invalid'])
    expect(namesOf(made.library.catalogue.browse('LIVE', null))).toEqual(['One'])
  })

  it('happens again on coming back, a quarter of an hour later or when the clock went backwards', async () => {
    const made = await watching(listed('LIVE', ['One']))
    const asks = async () => {
      const before = made.server.asked.length
      await settled(made.library.sources.refreshStale())
      return made.server.asked.length > before
    }
    expect(await asks()).toBe(true)
    expect(await asks()).toBe(false)
    later(16 * 60_000)
    expect(await asks()).toBe(true)
    later(-DAY)
    expect(await asks()).toBe(true)
  })
})

describe('removing a source', () => {
  it('forgets all there was of it, for everybody', async () => {
    const made = await watching(listed('VOD', ['A']))
    const { library } = made
    await library.catalogue.toggleFavourite(named(library, 'A'))
    await library.history.save(watchedEntry(named(library, 'A'), 40))
    const other = await library.profiles.add('Other', null)
    await library.profiles.select(other?.id ?? 0)
    await settled(library.sources.remove(1))
    expect(await made.secrets.credentials(1)).toBeNull()
    expect(library.catalogue.isEmpty('VOD')).toBe(true)
    expect(await made.storage.keys('catalogue/')).toEqual([])
    await library.profiles.select(1)
    expect(library.history.resumePosition(1, 'xtream-vod-2001')).toBe(0)
    expect(library.catalogue.favourites()).toEqual([])
  })
})

describe('opening the app again', () => {
  it('has everything there, without asking anybody', async () => {
    const made = await watching({ ...listed('LIVE', ['One']), ...listed('VOD', [{ name: 'Heat (1995)', added: NOW }]) })
    const before = made.library.catalogue.browse('VOD', null)
    const asked = made.server.asked.length
    const again = await made.reopened()
    expect(again.sources.all()).toEqual(made.library.sources.all())
    expect(again.catalogue.browse('VOD', null)).toEqual(before)
    expect(before[0]).toMatchObject({ searchTitle: 'heat', identityYear: 1995, addedAt: NOW, providerStreamId: '2001', logoUrl: null })
    expect(made.server.asked).toHaveLength(asked)
  })

  it('works out the titles again when the rules for them are new ones', async () => {
    const made = await watching(listed('VOD', ['Heat (1995)', 'Heat 1995 HD']))
    const packed = await made.storage.get<object>('catalogue/1/VOD')
    await made.storage.set('catalogue/1/VOD', { ...packed, rules: 0, searchTitles: 'old\0rules', firstCopy: new Int32Array([0, 1]) })
    const again = await made.reopened()
    await vi.advanceTimersByTimeAsync(1_000)
    expect(await made.storage.get('catalogue/1/VOD')).toMatchObject({ rules: 1, searchTitles: 'heat\0heat' })
    const films = again.catalogue.browse('VOD', null)
    expect(films.map((it) => it.searchTitle)).toEqual(['heat', 'heat'])
    expect(films.map((it) => it.id)).toEqual(made.library.catalogue.browse('VOD', null).map((it) => it.id))
  })
})
