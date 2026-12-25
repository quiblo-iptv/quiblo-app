/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { arrangeSeasons } from '../../src/core/arrangement'
import type { Channel, Episode, Season } from '../../src/core/model'
import type { EngineFault } from '../../src/platform/platform'
import { RequestError } from './server'
import { add, listed, named, NOW, settled, watching, XTREAM } from './world'

/**
 * What a player and the guide are given. Ported from `PlaybackDiagnoserTest.kt`, `GuideRepositoryTest.kt`,
 * `SeriesArrangementTest.kt` and the tests of `XtreamSource` and `SubtitleRepository`.
 */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals() })

const later = (millis: number) => vi.setSystemTime(Date.now() + millis)
const MINUTE = 60_000
const CATALOGUE = { ...listed('LIVE', ['One', 'Two', 'Three']), ...listed('VOD', ['Heat']), ...listed('SERIES', ['Show']) }
const LIVE = 'http://panel.example.invalid:8080/live/user/pass/1001'

describe('the address of a stream', () => {
  it('has the account put in when it is played, and the other format after the first (BUG-043)', async () => {
    const { library } = await watching(CATALOGUE)
    const one = named(library, 'One')
    expect(one.streamUrl).toBe('xtream:live/1001')
    expect(await library.playback.addresses(one)).toEqual([`${LIVE}.ts`, `${LIVE}.m3u8`])
    await settled(library.sources.edit(1, { ...XTREAM, password: 'a new one/?' }, 'HLS') ?? Promise.reject(new Error()))
    expect(await library.playback.addresses(named(library, 'One'))).toEqual([
      'http://panel.example.invalid:8080/live/user/a%20new%20one%2F%3F/1001.m3u8',
      'http://panel.example.invalid:8080/live/user/a%20new%20one%2F%3F/1001.ts',
    ])
  })

  it('is one for a film and for an episode', async () => {
    const { library, panel } = await watching(CATALOGUE)
    panel.get_series_info = '{"episodes":{"1":[{"id":"77","episode_num":1,"title":"Pilot","container_extension":"mkv"}]}}'
    expect(await library.playback.addresses(named(library, 'Heat'))).toEqual(['http://panel.example.invalid:8080/movie/user/pass/2001.mp4'])
    const show = named(library, 'Show')
    const details = await settled(library.playback.series(show))
    expect(await library.playback.addresses(show, details?.seasons[0]?.episodes[0]))
      .toEqual(['http://panel.example.invalid:8080/series/user/pass/77.mkv'])
  })

  it('is as written for a playlist, and none at all once the account is gone', async () => {
    const made = await watching(CATALOGUE)
    made.other = () => '#EXTM3U\n#EXTINF:-1,Listed\nhttp://stream.example.invalid/1.ts\n'
    await add(made.library, { name: '', url: 'http://list.example.invalid/x.m3u', username: '', password: '' })
    const one = named(made.library, 'One')
    await settled(made.library.sources.remove(1))
    expect(await made.library.playback.addresses(named(made.library, 'Listed'))).toEqual(['http://stream.example.invalid/1.ts'])
    expect((await made.library.playback.addresses(one)).join()).not.toContain('pass')
  })
})

describe('the details of a title', () => {
  it('are asked for once while somebody goes in and out, and again after a failure', async () => {
    const { library, panel, server } = await watching(CATALOGUE)
    const heat = named(library, 'Heat')
    panel.get_vod_info = 503
    expect(await settled(library.playback.film(heat))).toBeNull()
    panel.get_vod_info = '{"info":{"plot":"A detective and a thief."}}'
    expect(await settled(library.playback.film(heat))).toMatchObject({ overview: 'A detective and a thief.' })
    const asked = server.asked.length
    await settled(library.playback.film(heat))
    expect(server.asked).toHaveLength(asked)
    later(31 * MINUTE)
    await settled(library.playback.film(heat))
    expect(server.asked).toHaveLength(asked + 1)
  })

  it('have the subtitles that are really there (BUG-045)', async () => {
    const made = await watching(CATALOGUE)
    made.panel.get_vod_info = JSON.stringify({ info: { subtitles: ['good.srt', 'page.srt', 'gone.srt', 'empty.srt']
      .map((it) => ({ file: `http://subs.example.invalid/${it}`, language: 'eng' })) } })
    made.other = (url) => ({
      '/good.srt': '1\n00:00:01,000 --> 00:00:02,000\nHello\n', '/page.srt': '<html>1\n00:00:01,000 --> 00:00:02,000</html>', '/empty.srt': '',
    })[url.pathname]
    const found = await settled(made.library.playback.subtitles(named(made.library, 'Heat')))
    expect(found.map((it) => it.url)).toEqual(['http://subs.example.invalid/good.srt'])
    expect(await settled(made.library.playback.subtitles(named(made.library, 'One')))).toEqual([])
  })
})

describe('the seasons of a series', () => {
  const season = (number: number, ...episodes: number[]): Season => ({
    number, name: `Season ${number}`,
    episodes: episodes.map((it) => ({ id: `${number}x${it}`, season: number, number: it }) as Episode),
  })
  const shown = (seasons: readonly Season[], isMerged: boolean, isDescending: boolean) =>
    arrangeSeasons(seasons, { isMerged, isDescending }).map((it) => [it.number, ...it.episodes.map((episode) => episode.id)])
  const SHOW = [season(1, 2, 1), season(10, 1), season(2, 1)]

  it('stay apart or become one, forwards or backwards', () => {
    expect(shown(SHOW, false, false)).toEqual([[1, '1x1', '1x2'], [10, '10x1'], [2, '2x1']])
    expect(shown(SHOW, false, true)).toEqual([[1, '1x2', '1x1'], [10, '10x1'], [2, '2x1']])
    expect(shown(SHOW, true, false)).toEqual([[0, '1x1', '1x2', '2x1', '10x1']])
    expect(shown(SHOW, true, true)).toEqual([[0, '10x1', '2x1', '1x2', '1x1']])
    expect(shown([], true, true)).toEqual([])
    expect(arrangeSeasons(SHOW, { isMerged: true, isDescending: false })[0]).toMatchObject({ name: '', episodes: [{ season: 1 }, { season: 1 }, { season: 2 }, { season: 10 }] })
  })

  it('are arranged as this person wants this series', async () => {
    const { library } = await watching({ ...CATALOGUE, ...listed('SERIES', ['Show', 'Other show']) })
    const show = named(library, 'Show')
    const wanted = { isMerged: true, isDescending: true }
    await library.playback.setSeriesPreference(show, wanted)
    expect(library.playback.seriesPreference(show)).toEqual(wanted)
    expect(library.playback.seriesPreference(named(library, 'Other show'))).toEqual({ isMerged: false, isDescending: false })
  })
})

describe('a diagnosis', () => {
  const REFUSED: EngineFault = { kind: 'http', httpStatus: 403, code: 'HTTP_403' }
  const account = (about: object) => JSON.stringify({ user_info: { auth: 1, status: 'Active', active_cons: '2', max_connections: '2', ...about } })

  it('asks the panel once a minute, and not for each channel', async () => {
    const { library, panel, server } = await watching(CATALOGUE)
    panel.account = account({})
    const before = server.asked.length
    for (const name of ['One', 'Two', 'Three']) {
      const [url = ''] = await library.playback.addresses(named(library, name))
      expect(await settled(library.playback.diagnose(REFUSED, url, false))).toEqual({
        side: 'subscription', message: 'player_verdict_limit_count', values: [2, 2], advice: 'player_advice_limit',
        details: 'HTTP 403 · HTTP_403 · no data · account OK (2/2) · host panel.example.invalid',
      })
    }
    expect(server.asked).toHaveLength(before + 1)
    later(61_000)
    await settled(library.playback.diagnose(REFUSED, `${LIVE}.ts`, false))
    expect(server.asked).toHaveLength(before + 2)
  })

  it('knows when nobody answers, and when nobody can be asked', async () => {
    const { library, panel, server } = await watching(CATALOGUE)
    const before = server.asked.length
    vi.stubGlobal('navigator', { onLine: false })
    expect(await settled(library.playback.diagnose(REFUSED, LIVE, false))).toMatchObject({ side: 'connection' })
    expect(server.asked).toHaveLength(before)
    vi.stubGlobal('navigator', { onLine: true })
    panel.account = new RequestError('unreachable')
    expect(await settled(library.playback.diagnose(REFUSED, LIVE, false))).toMatchObject({ side: 'provider', message: 'player_verdict_provider_down' })
  })

  it('goes by the stream alone for a playlist, even while a panel is shown', async () => {
    const made = await watching(CATALOGUE)
    made.other = () => '#EXTM3U\n#EXTINF:-1,Listed\nhttp://stream.example.invalid/1.ts\n'
    await add(made.library, { name: '', url: 'http://list.example.invalid/x.m3u', username: '', password: '' })
    const listedChannel = { ...named(made.library, 'One'), sourceId: 2, streamUrl: 'http://stream.example.invalid/1.ts' }
    const [url = ''] = await made.library.playback.addresses(listedChannel)
    expect(await settled(made.library.playback.diagnose({ ...REFUSED, httpStatus: 401 }, url, false)))
      .toMatchObject({ message: 'player_verdict_credentials', details: 'HTTP 401 · HTTP_403 · no data · no account check (playlist) · host stream.example.invalid' })
  })
})

describe('the guide', () => {
  const text = (value: string) => btoa(value)
  const broadcast = (title: string, start: number, end: number) =>
    ({ title: text(title), description: text('About it.'), start_timestamp: String(start / 1000), stop_timestamp: String(end / 1000) })
  const HOUR = 60 * MINUTE
  const plan = (...items: object[]) => JSON.stringify({ epg_listings: items })
  const EVENING = plan(broadcast('Next', NOW + HOUR, NOW + 2 * HOUR), broadcast('Now', NOW - HOUR, NOW + HOUR), broadcast('Before', NOW - 2 * HOUR, NOW - HOUR))
  const guideAsks = (asked: readonly string[]) => asked.filter((it) => it.includes('epg') || it.includes('simple_data')).length

  it('says what is on, and is asked for once', async () => {
    const { library, panel, server, reopened } = await watching(CATALOGUE)
    panel.get_short_epg = EVENING
    const one = named(library, 'One')
    expect(library.guide.nowNext(one)).toEqual([])
    const heard = vi.fn()
    library.on(['guide'], heard)
    expect(await settled(Promise.all([library.guide.refresh(one), library.guide.refresh(one)]))).toEqual([true, true])
    expect(heard).toHaveBeenCalledTimes(1)
    expect(library.guide.nowNext(one).map((it) => it.title)).toEqual(['Now', 'Next'])
    expect(library.guide.schedule(one, NOW - 2 * HOUR, NOW).map((it) => it.title)).toEqual(['Before', 'Now'])
    await settled(library.guide.refresh(one))
    expect(guideAsks(server.asked)).toBe(1)
    await vi.advanceTimersByTimeAsync(3_000)
    const again = await reopened()
    expect(again.guide.nowNext(named(again, 'One')).map((it) => it.title)).toEqual(['Now', 'Next'])
  })

  it('is not asked for again soon where there is none, and a failure leaves what is held', async () => {
    const { library, panel, server } = await watching(CATALOGUE)
    panel.get_short_epg = plan()
    const one = named(library, 'One')
    expect(await settled(library.guide.refresh(one))).toBe(false)
    expect(await settled(library.guide.refresh(one))).toBe(false)
    expect(guideAsks(server.asked)).toBe(1)
    panel.get_short_epg = EVENING
    later(31 * MINUTE)
    expect(await settled(library.guide.refresh(one))).toBe(true)
    panel.get_simple_data_table = 500
    expect(await settled(library.guide.refresh(one, true))).toBe(true)
    expect(library.guide.nowNext(one)).toHaveLength(2)
  })

  it('is left alone while the panel refuses, and asked for when that is over (BUG-078)', async () => {
    const { library, panel, server } = await watching(CATALOGUE)
    panel.get_short_epg = 429
    expect(await settled(library.guide.refresh(named(library, 'One')))).toBe(false)
    const asked = guideAsks(server.asked)
    expect(await settled(library.guide.refresh(named(library, 'Two')))).toBe(false)
    expect(guideAsks(server.asked)).toBe(asked)
    later(61 * MINUTE)
    panel.get_short_epg = EVENING
    expect(await settled(library.guide.refresh(named(library, 'Two')))).toBe(true)
  })

  it('is only for a channel of a panel', async () => {
    const { library, server } = await watching(CATALOGUE)
    const nothing: Channel = { ...named(library, 'One'), providerStreamId: null }
    expect(await settled(library.guide.refresh(nothing))).toBe(false)
    expect(await settled(library.guide.refresh(named(library, 'Heat')))).toBe(false)
    expect(guideAsks(server.asked)).toBe(0)
  })
})
