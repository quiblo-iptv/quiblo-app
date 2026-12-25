/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { beforeEach, describe, expect, it } from 'vitest'
import { UNGROUPED } from '../../src/core/model'
import { createPace } from '../../src/core/work'
import { type Blocks, createPanel } from '../../src/core/xtream/client'
import { decodedGuideText } from '../../src/core/xtream/guideText'
import { readAccount, readFilmDetails, readGuide, readSeriesDetails } from '../../src/core/xtream/read'
import { filmLocator, liveExtension, liveLocator, normalizePanel, resolveLocator } from '../../src/core/xtream/url'
import { ACCEPTED, ACCOUNT, PANEL, panelWith, type Reply, RequestError, type Server, server } from './server'

/** Ported from the tests of `source/xtream`. */
const NOW = 1_791_000_000_000
const EARLIER = 1_759_000_000
const LATER = 1_823_000_000

let deadlines: Map<string, number>
beforeEach(() => { deadlines = new Map() })
const blocks: Blocks = {
  isBlocked: (base) => (deadlines.get(base) ?? 0) > NOW,
  block: (base, until) => { deadlines.set(base, until) },
}
const panelOf = ({ request }: Server) => createPanel(request, blocks, () => NOW)
const load = (bodies: Readonly<Record<string, Reply>>) => panelOf(panelWith(bodies)).load(PANEL, ACCOUNT)

const CHANNELS = `[
  {"num":1,"stream_id":101,"name":"Alpha","stream_icon":"http://logos.example.invalid/a.png","epg_channel_id":"alpha.epg","category_id":"1"},
  {"num":"2","stream_id":"102","name":"Beta","category_id":2},
  {"num":3,"stream_id":null,"name":"No Id","category_id":"1"},
  {"num":4,"stream_id":104,"name":"","category_id":"1"}
]`
const CATEGORIES = '[{"category_id":"1","category_name":"News"},{"category_id":"2","category_name":"Sports"}]'
const LIVE = { get_live_streams: CHANNELS, get_live_categories: CATEGORIES }

describe('the address of a panel', () => {
  it.each([
    'panel.example.invalid:8080', PANEL, `${PANEL}/`, `  ${PANEL}///  `, `${PANEL}/player_api.php`,
    'http://PANEL.example.invalid:8080', `${PANEL}/c/`, `${PANEL}/?username=x`,
  ])('is the same one in %s (AC-XT-03)', (input) => {
    expect(normalizePanel(input)).toBe(PANEL)
  })

  it('has the scheme that was written, or http', () => {
    expect(normalizePanel('panel.example.invalid/')).toBe('http://panel.example.invalid')
    expect(normalizePanel('https://panel.example.invalid/')).toBe('https://panel.example.invalid')
  })

  it.each(['', '   ', 'ftp://panel.example.invalid', 'http://', 'http://has space/', 'panel.example.invalid:abc'])(
    'is not %j', (input) => {
      expect(normalizePanel(input)).toBeNull()
    },
  )
})

describe('the address of a stream', () => {
  const resolve = (locator: string, credentials = ACCOUNT) => resolveLocator(PANEL, credentials, locator, 'ts')

  it('has the account in it only when it is played', () => {
    expect(resolve(liveLocator('42'))).toBe(`${PANEL}/live/user/pass/42.ts`)
    expect(resolve(filmLocator('42', 'mkv'))).toBe(`${PANEL}/movie/user/pass/42.mkv`)
    expect(resolve('http://stream.example.invalid/1.ts')).toBeNull()
  })

  it('has a password with symbols in it in one piece', () => {
    expect(resolve(liveLocator('42'), { username: 'some one', password: 'a/b#c?d%e\\é' }))
      .toBe(`${PANEL}/live/some%20one/a%2Fb%23c%3Fd%25e%5C%C3%A9/42.ts`)
    expect(resolve(liveLocator('42'), { username: 'user', password: "P4ss-w.o_r~d!$&'()*+,;=:@" }))
      .toBe(`${PANEL}/live/user/P4ss-w.o_r~d!$&'()*+,;=:@/42.ts`)
  })

  it.each([
    ['AUTO', ['m3u8', 'ts'], 'm3u8'], ['AUTO', ['ts', 'rtmp'], 'ts'], ['AUTO', null, 'ts'], ['AUTO', [], 'ts'],
    ['TS', ['m3u8'], 'ts'], ['HLS', ['ts'], 'm3u8'],
  ] as const)('is asked for as the account allows: %s of %j is %s (BUG-043)', (format, allowed, extension) => {
    expect(liveExtension(format, allowed)).toBe(extension)
  })
})

describe('loading a panel', () => {
  it('brings its channels on their shelves, whatever type a field has (AC-XT-01, AC-XT-06)', async () => {
    const answer = await load(LIVE)
    expect(answer).toMatchObject({ ok: true, value: { skipped: 2, unread: [] } })
    if (!answer.ok) return
    expect(answer.value.listings).toMatchObject([
      { kind: 'LIVE', name: 'Alpha', group: 'News', tvgId: 'alpha.epg', streamUrl: 'xtream:live/101', categoryIndex: 0 },
      { kind: 'LIVE', name: 'Beta', group: 'Sports', tvgId: 'xtream-live-102', streamUrl: 'xtream:live/102', categoryIndex: 1 },
    ])
  })

  it('brings films and series with the day they were added', async () => {
    const answer = await load({
      ...LIVE,
      get_vod_streams: '[{"stream_id":"7","name":"A Movie","container_extension":"mkv","added":"1700000000"},{"stream_id":"8","name":"Undated"}]',
      get_series: '[{"series_id":9,"name":"A Series","last_modified":1700003600},{"id":"77","title":"Other keys","stream_icon":"http://img.example.invalid/a.png","added":"0"}]',
    })
    expect(answer.ok && answer.value.listings.slice(2)).toMatchObject([
      { kind: 'VOD', streamUrl: 'xtream:movie/7.mkv', providerStreamId: '7', addedAt: 1_700_000_000_000, group: UNGROUPED },
      { kind: 'VOD', addedAt: null },
      { kind: 'SERIES', name: 'A Series', addedAt: 1_700_003_600_000 },
      { kind: 'SERIES', name: 'Other keys', providerStreamId: '77', logoUrl: 'http://img.example.invalid/a.png', addedAt: null },
    ])
  })

  it.each<[string, Readonly<Record<string, Reply>>, unknown]>([
    ['a wrong password (AC-XT-02)', { account: '{"user_info":{"auth":0}}' }, 'unauthorised'],
    ['a 401', { account: 401 }, 'unauthorised'],
    ['an expired account (AC-XT-05)', { account: '{"user_info":{"auth":1,"status":"Expired"}}' }, 'expired'],
    ['one past its date that says it is active', { account: `{"user_info":{"auth":1,"status":"Active","exp_date":"${EARLIER}"}}` }, 'expired'],
    ['a banned account', { account: '{"user_info":{"auth":"true","status":"Banned"}}' }, 'disabled'],
    ['a page', { account: '<!DOCTYPE html><html></html>' }, 'not-a-playlist'],
    ['something that is not JSON', { account: '{ this is not json' }, 'not-a-playlist'],
    ['nothing at all', {}, 'empty'],
    ['a firewall (AC-PL-07)', { account: 462 }, 'blocked'],
    ['channels whose shelves cannot be read (BUG-033)', { ...LIVE, get_live_categories: 502 }, { status: 502 }],
    ['films whose shelves cannot be read (BUG-033)', { ...LIVE, get_vod_streams: '[{"stream_id":1,"name":"A Film"}]', get_vod_categories: 502 }, { status: 502 }],
  ])('fails for %s', async (_, bodies, failure) => {
    expect(await load(bodies)).toEqual({ ok: false, failure })
  })

  it('does not need the shelves of films there are none of (BUG-033)', async () => {
    expect(await load({ ...LIVE, get_vod_categories: 502 })).toMatchObject({ ok: true, value: { listings: { length: 2 } } })
  })

  it('says which lists did not arrive, and takes a 404 for there being none (BUG-071)', async () => {
    expect(await load({ ...LIVE, get_vod_streams: 503, get_series: 404 })).toMatchObject({ ok: true, value: { unread: ['VOD'] } })
    expect(await load({ ...LIVE, get_series: new RequestError('timeout') })).toMatchObject({ ok: true, value: { unread: ['SERIES'] } })
  })

  it('reports the formats the account may use', async () => {
    const account = (formats: string) => `{"user_info":{"auth":1,"status":"Active","allowed_output_formats":${formats}}}`
    expect(await load({ ...LIVE, account: account('["M3U8"," ts "]') })).toMatchObject({ value: { liveFormats: ['m3u8', 'ts'] } })
    expect(await load({ ...LIVE, account: account('"m3u8"') })).toMatchObject({ value: { liveFormats: null } })
  })
})

describe('the account', () => {
  const user = (fields: string) => ({ account: `{"user_info":{${fields}}}` })
  const health = (bodies: Readonly<Record<string, Reply>>) => panelOf(panelWith(bodies)).health(PANEL, ACCOUNT)

  it.each<[string, Readonly<Record<string, Reply>>, unknown]>([
    ['is well', user(`"auth":1,"status":"Active","exp_date":"${LATER}","active_cons":"1","max_connections":"2"`),
      { state: 'ok', expiresAt: LATER * 1000, active: 1, max: 2 }],
    ['does not say how many screens', user('"auth":1,"status":"Active","active_cons":""'), { state: 'ok', expiresAt: null, active: null, max: null }],
    ['is past its date', user(`"auth":1,"status":"Active","exp_date":"${EARLIER}"`), { state: 'expired', at: EARLIER * 1000 }],
    ['is refused', user('"auth":0'), { state: 'rejected' }],
    ['is refused with a 401', { account: 401 }, { state: 'rejected' }],
    ['is banned', user('"auth":1,"status":"Banned"'), { state: 'disabled' }],
    ['cannot be asked about', { account: 503 }, { state: 'error', status: 503 }],
    ['is on a panel that is not there', { account: new RequestError('unreachable') }, { state: 'unreachable' }],
    ['is on a panel that blocks us', { account: 462 }, { state: 'blocked' }],
  ])('%s', async (_, bodies, expected) => {
    expect(await health(bodies)).toEqual(expected)
  })

  it('is not asked about while the panel blocks this device, and only that panel (BUG-078)', async () => {
    const both = server(({ hostname }) => (hostname === 'refusing.example.invalid' ? 462 : ACCEPTED))
    const panel = panelOf(both)
    expect(await panel.health('http://refusing.example.invalid', ACCOUNT)).toEqual({ state: 'blocked' })
    expect(await panel.health('http://other.example.invalid', ACCOUNT)).toMatchObject({ state: 'ok' })
    expect(await panel.health('http://refusing.example.invalid', ACCOUNT)).toEqual({ state: 'blocked' })
    expect(both.asked).toHaveLength(2)
  })

  it.each(['"0"', '0', '""', 'null'])('never expires with a date of %s', (date) => {
    expect(readAccount(JSON.parse(`{"user_info":{"auth":1,"status":"Active","exp_date":${date}}}`), NOW))
      .toMatchObject({ isExpired: false, expiresAt: null })
  })

  it.each([['1', true], ['"true"', true], ['"yes"', true], ['"Active"', true], ['true', true], ['0', false], ['"no"', false], ['false', false]])(
    'says auth %s for %s', (auth, isAccepted) => {
      expect(readAccount(JSON.parse(`{"user_info":{"auth":${auth}}}`), NOW)?.isAccepted).toBe(isAccepted)
    },
  )
})

describe('the seasons of a series', () => {
  const titles = (answer: string) =>
    Object.fromEntries(readSeriesDetails(JSON.parse(answer)).seasons.map((it) => [it.number, it.episodes.map((episode) => episode.title)]))

  it('come with their episodes', () => {
    const details = readSeriesDetails(JSON.parse(`{
      "seasons":[{"season_number":1,"name":"Season 1"}],
      "info":{"name":"Breaking Bad","plot":"A teacher.","releaseDate":"2008-01-20"},
      "episodes":{"1":[
        {"id":"501","episode_num":1,"title":"Pilot","container_extension":"mp4","info":{"duration_secs":2820}},
        {"id":"2","episode_num":2,"title":"On a clock","info":{"duration":"00:47:15"}},
        {"id":"3","episode_num":3,"title":"Zeroed","info":{"duration":"00:00:00","duration_secs":0}}]}}`))
    expect(details).toMatchObject({
      title: 'Breaking Bad', overview: 'A teacher.', releaseYear: 2008,
      seasons: [{ number: 1, name: 'Season 1', episodes: [
        { id: '501', title: 'Pilot', season: 1, number: 1, streamUrl: 'xtream:series/501.mp4', durationSeconds: 2820 },
        { durationSeconds: 2835 }, { durationSeconds: null }] }],
    })
  })

  it('are all there, whatever the panel lists (BUG-077)', () => {
    expect(titles(`{"seasons":[{"season_number":1}],"episodes":{"1":[{"id":"1","episode_num":1,"title":"a"}],"2":[{"id":"2","episode_num":1,"title":"b"}]}}`))
      .toEqual({ 1: ['a'], 2: ['b'] })
    expect(titles(`{"seasons":[{"season_number":1},{"name":"Extras"}],"episodes":{"1":[{"id":"1","episode_num":1,"title":"a"}]}}`))
      .toEqual({ 1: ['a'] })
    expect(titles(`{"episodes":[[{"id":"1","episode_num":1,"title":"a","season":1}],[{"id":"2","episode_num":1,"title":"b"},{"id":"3","episode_num":2,"title":"c"}]]}`))
      .toEqual({ 1: ['a'], 2: ['b', 'c'] })
    expect(titles('{"episodes":{"1":[{"id":"1","episode_num":1,"title":"a","info":[]}]}}')).toEqual({ 1: ['a'] })
    expect(titles('{"seasons":[],"info":{"name":"Empty"},"episodes":[]}')).toEqual({})
  })
})

describe('the details of a film', () => {
  const read = (answer: string) => readFilmDetails(JSON.parse(answer), PANEL)

  it('are taken from whichever field has them', () => {
    expect(read(`{"info":{"plot":"   ","description":"The real one.","movie_image":"http://art.example.invalid/s.jpg",
      "release_date":"1999-03-31","rating":"8.5","genre":"Drama","duration_secs":"3600"},"movie_data":{"name":"A Film"}}`))
      .toMatchObject({
        title: 'A Film', overview: 'The real one.', coverUrl: 'http://art.example.invalid/s.jpg', releaseDate: '1999-03-31',
        rating: '8.5', genre: 'Drama', durationSeconds: 3600,
      })
    expect(read('{"info":[],"movie_data":{"stream_id":7,"name":"A Film"}}').title).toBe('A Film')
    expect(read('{}')).toMatchObject({ overview: null, coverUrl: null, subtitles: [] })
  })

  it('name its subtitles in any of the ways panels do', () => {
    const urls = (field: string) => read(`{"info":{"subtitles":${field}}}`).subtitles.map((it) => it.url)
    expect(urls('["http://panel.example.invalid/sub/1.srt","  ",""]')).toEqual(['http://panel.example.invalid/sub/1.srt'])
    expect(urls('[{"lang":"Arabic"},{"url":"http://panel.example.invalid/b.srt"},42]')).toEqual(['http://panel.example.invalid/b.srt'])
    for (const none of ['null', '[]', '{"0":{"url":"a.srt"}}']) expect(urls(none), none).toEqual([])
  })
})

describe('the guide of a panel', () => {
  const encoded = (text: string) => btoa(String.fromCharCode(...new TextEncoder().encode(text)))

  it('is decoded', () => {
    expect(readGuide(JSON.parse(`{"epg_listings":[
      {"title":"TW9ybmluZyBOZXdz","description":"SGVhZGxpbmVz","start_timestamp":"1700000000","stop_timestamp":"1700003600"},
      {"title":"V2VhdGhlcg==","start_timestamp":1700003600,"stop_timestamp":1700005400},
      {"title":"V2VhdGhlcg==","start_timestamp":"not a time"}]}`)))
      .toEqual([
        { title: 'Morning News', description: 'Headlines', start: 1_700_000_000_000, end: 1_700_003_600_000 },
        { title: 'Weather', description: null, start: 1_700_003_600_000, end: 1_700_005_400_000 },
      ])
    expect(readGuide({})).toEqual([])
  })

  it.each(['News', 'Kids', 'Football', 'Up', 'Today', 'Telefoot', '1917', '24', 'Live Football', '9-1-1', 'الأخبار', ''])(
    'leaves %j alone, though it could be decoded', (title) => {
      expect(decodedGuideText(title)).toBe(title)
    },
  )

  it.each(['Morning News', 'Up', '24', 'U.S.', '9-1-1', 'M*A*S*H', 'ESPN+', 'Q&A', '7/7', 'CSI: NY', 'Météo', 'أخبار الجزيرة', 'Матч', 'First line\nsecond line'])(
    'decodes %j', (title) => {
      expect(decodedGuideText(encoded(title))).toBe(title)
    },
  )

  it('misses no padding that a panel left off', () => {
    expect(decodedGuideText(encoded('The Weather').replace(/=+$/, ''))).toBe('The Weather')
  })
})

describe('the pace a panel is asked at', () => {
  it('lets a refresh through at once and spaces out what comes after it', async () => {
    let clock = 0
    let slept = 0
    const pace = createPace(400, 8, () => clock, async (millis) => {
      slept += millis
      clock += millis
    })
    const take = async (count: number) => { for (let i = 0; i < count; i++) await pace.take() }
    await take(8)
    expect(slept).toBe(0)
    await take(1)
    expect(slept).toBeGreaterThanOrEqual(400)
    slept = 0
    await take(19)
    expect(slept).toBeGreaterThanOrEqual(7_200)
    clock += 4_000
    slept = 0
    await take(8)
    expect(slept).toBe(0)
  })
})
