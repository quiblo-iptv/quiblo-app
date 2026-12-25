/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { buildLogoIndex, createChannelLogos, logoKey } from '../../src/core/logos'
import type { Channel } from '../../src/core/model'
import { memoryStorage } from '../../src/core/storage'
import { cleanedForSearch } from '../../src/core/titles/identity'
import { releaseYear } from '../../src/core/titles/year'
import { createTmdb } from '../../src/core/tmdb'
import { type Reply, server } from './server'

/** Ported from `TmdbTest.kt` and `IptvOrgTest.kt`. */
describe('what The Movie Database is asked for', () => {
  it.each([
    ['|AR| The Matrix (1999) HD', 'The Matrix'], ['Dune: Part Two - 4K', 'Dune Part Two'], ['EN | Inception [1080p]', 'Inception'],
    ['Arrival', 'Arrival'], ['The Matrix 4K PURE REMUX', 'The Matrix'], ['Arrival WEB-DL x265 DTS', 'Arrival'],
    ['Sicario BluRay 10bit MULTI', 'Sicario'], ['Гарри Поттер', ''], ['أوبنهايمر Oppenheimer 4K', 'Oppenheimer'],
    ['Cast Away', 'Cast Away'], ['Amélie (2001)', 'Amelie'], ['FR| Léon: The Professional', 'Leon The Professional'],
    ['Søren', 'Søren'], ['Al Jazeera ᴴᴰ', 'Al Jazeera'],
  ])('for %s is %j', (name, query) => {
    expect(cleanedForSearch(name)).toBe(query)
  })

  it.each([
    ['The Matrix (1999)', 1999], ['Dune Part Two 2024 4K', 2024], ['The Matrix', null], ['Blade Runner 2049 (2017)', 2017],
    ['Blade Runner 2049 2017 1080p', 2017], ['1917 (2019)', 2019], ['Wonder Woman 1984 [2020 4K]', 2020],
    ['2001: A Space Odyssey 1968', 1968], ['Breaking Bad (2008-2013)', 2008], ['IT 2017', 2017], ['Blade Runner 2049', null],
    ['|AR| 1917 HD', null], ['AR 2012', null], ['2001 A Space Odyssey', null], ['Movie 1080p', null],
  ])('of %s is from %s', (name, year) => {
    expect(releaseYear(name)).toBe(year)
  })
})

describe('The Movie Database', () => {
  const service = (reply: (path: string, url: URL) => Reply | undefined) => {
    const asked = server((url) => reply(url.pathname.replace('/3', ''), url))
    return { tmdb: createTmdb(asked.request), paths: () => asked.asked.map((it) => new URL(it).pathname.replace('/3', '')), asked: asked.asked }
  }
  const film = `{"overview":"A hacker learns the truth.","genres":[{"name":"Action"},{"name":"Science Fiction"}],"vote_average":8.2,
    "poster_path":"/poster.jpg","release_date":"1999-03-31","runtime":136,"original_language":"en",
    "credits":{"cast":[{"name":"Second Billed","order":1},{"name":"Top Billed","order":0}],"crew":[{"name":"Some Editor","job":"Editor"},{"name":"The Director","job":"Director"}]},
    "release_dates":{"results":[{"iso_3166_1":"GB","release_dates":[{"certification":"15"}]},{"iso_3166_1":"US","release_dates":[{"certification":""},{"certification":"R"}]}]}}`

  it('describes a film', async () => {
    const { tmdb } = service((path) => (path === '/search/movie' ? '{"results":[{"id":603}]}' : film))
    expect(await tmdb.lookup('key', 'The Matrix', 'VOD', 1999)).toMatchObject({
      state: 'found', isPartial: false, metadata: {
        overview: 'A hacker learns the truth.', genres: ['Action', 'Science Fiction'], rating: 8.2, author: 'The Director',
        authorLabel: 'DIRECTOR', topCast: ['Top Billed', 'Second Billed'], ageRating: 'R', releaseYear: 1999, runtimeMinutes: 136,
        posterUrl: expect.stringMatching(/\/poster\.jpg$/) as string,
      },
    })
  })

  it('describes a series', async () => {
    const { tmdb } = service((path) => (path === '/search/tv' ? '{"results":[{"id":1396}]}' :
      '{"created_by":[{"name":"The Creator"}],"vote_average":0,"content_ratings":{"results":[{"iso_3166_1":"DE","rating":"16"}]}}'))
    expect(await tmdb.lookup('key', 'Breaking Bad', 'SERIES', null)).toMatchObject({
      state: 'found', metadata: { author: 'The Creator', authorLabel: 'CREATOR', ageRating: '16', rating: null, overview: null, genres: [] },
    })
  })

  it('is asked once for a tile, and once for the names of its genres', async () => {
    const { tmdb, paths } = service((path) => (path.startsWith('/genre')
      ? '{"genres":[{"id":28,"name":"Action"}]}' : '{"results":[{"id":603,"genre_ids":[28,9999],"vote_average":8.2}]}'))
    expect(await tmdb.summary('key', 'The Matrix', 'VOD', null))
      .toMatchObject({ state: 'found', isPartial: true, metadata: { rating: 8.2, genres: ['Action'] } })
    await tmdb.summary('key', 'Inception', 'VOD', null)
    expect(paths()).toEqual(['/search/movie', '/genre/movie/list', '/search/movie'])
  })

  it('is asked for the year in the words of the kind', async () => {
    const { tmdb, asked } = service(() => '{"results":[]}')
    expect(await tmdb.summary('key', 'Fargo (2014)', 'SERIES', 2014)).toEqual({ state: 'no-match' })
    expect(asked[0]).toContain('/search/tv')
    expect(asked[0]).toContain('first_air_date_year=2014')
  })

  it.each<[Reply, string]>([[401, 'key-rejected'], [429, 'rate-limited'], [500, 'unavailable'], ['<html>who knows</html>', 'unavailable']])(
    'answers %s, which is a refusal and not "no such film"', async (reply, reason) => {
      const { tmdb } = service(() => reply)
      expect(await tmdb.lookup('key', 'The Matrix', 'VOD', null)).toEqual({ state: 'refused', reason })
    },
  )

  it('is not asked about a title that names nothing', async () => {
    const { tmdb, asked } = service(() => '{}')
    expect(await tmdb.lookup('key', '|AR| [1080p] HD', 'VOD', null)).toEqual({ state: 'no-match' })
    expect(asked).toHaveLength(0)
  })

  it('is given a long key in a header, where no log of addresses has it', async () => {
    let headers: Readonly<Record<string, string>> | undefined
    const tmdb = createTmdb(async (request) => {
      headers = request.headers
      expect(request.url).not.toContain('api_key')
      return { status: 200, url: request.url, text: async () => '{}' }
    })
    expect(await tmdb.validate('aaa.bbb.ccc')).toBe('accepted')
    expect(headers).toEqual({ Authorization: 'Bearer aaa.bbb.ccc' })
  })
})

describe('the logo of a channel', () => {
  it.each([
    ['UK| BBC One HD', 'BBC One'], ['bbc-one', 'BBC One'], ['UK: Sky Sports F1 FHD', 'Sky Sports F1'],
    ['Al Jazeera (Backup)', 'Al Jazeera'], ['Al Jazeera ᴴᴰ', 'Al Jazeera'], ['AR| الجزيرة HD', 'الجزيرة'],
  ])('for %s is the one of %s', (one, other) => {
    expect(logoKey(one)).toBe(logoKey(other))
  })

  it('is not that of another channel', () => {
    expect(logoKey('BBC One')).not.toBe(logoKey('BBC Two'))
    expect(logoKey('قناة 2')).not.toBe(logoKey('Первый 2'))
    expect(logoKey('HD')).toBe('')
  })

  const channels = [
    { id: 'Old.uk', name: 'Example TV', closed: '2019-01-01', logo: 'https://logo.example.invalid/old.png' },
    { id: 'New.uk', name: 'Example TV', alt_names: ['Example 1'], logo: 'https://logo.example.invalid/new.png' },
    { id: 'Bare.uk', name: 'Bare' },
  ]
  const logos = [
    { channel: 'Bare.uk', url: 'https://logo.example.invalid/mono.png', tags: ['monochrome'] },
    { channel: 'Bare.uk', url: 'https://logo.example.invalid/plain.png', tags: [] },
  ]

  it('is found by id, by name and by other names, and a closed channel gives way', () => {
    const index = buildLogoIndex(channels, logos)
    for (const key of ['new.uk', logoKey('Example TV'), logoKey('Example 1')]) {
      expect(index.get(key), key).toBe('https://logo.example.invalid/new.png')
    }
    expect(index.get('bare.uk')).toBe('https://logo.example.invalid/plain.png')
  })

  it('is looked up here, in a list that is fetched once, and a failure is not tried again for each channel (BUG-088)', async () => {
    let clock = 0
    let isDown = true
    const { request, asked } = server((url) => (isDown ? 503 : JSON.stringify(url.pathname.endsWith('logos.json') ? logos : channels)))
    const store = createChannelLogos(request, memoryStorage(), () => clock)
    const channel = (name: string) => ({ name, tvgId: null }) as Channel
    expect(await store.logoFor(channel('Example TV'))).toBeNull()
    expect(await store.logoFor(channel('Bare'))).toBeNull()
    expect(asked).toHaveLength(1)
    isDown = false
    clock = 16 * 60_000
    expect(await store.logoFor(channel('UK| Example TV HD'))).toBe('https://logo.example.invalid/new.png')
    expect(await store.logoFor(channel('Nobody'))).toBeNull()
    expect(asked).toHaveLength(3)
  })
})
