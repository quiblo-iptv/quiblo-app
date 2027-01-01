/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { habitsOf, usualHour } from '../../src/core/history'
import type { Channel, Episode, HistoryEntry } from '../../src/core/model'
import type { HeldFeedEntry, WatchEvent } from '../../src/core/profileData'
import { DAY, listed, named, namesOf, NOW, settled, watchedEntry, watching, type World } from './world'

/**
 * What was watched, what is known about it and what Home makes of the two. Ported from `WatchHistoryRepositoryTest.kt`,
 * `WatchEventRepositoryTest.kt`, `TitleMetadataRepositoryTest.kt`, `PopularTitlesRepositoryTest.kt`,
 * `FeedRowCacheTest.kt` and `RecommendationRepositoryTest.kt`.
 */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers() })

const later = (millis: number) => vi.setSystemTime(Date.now() + millis)
const HOUR = 60 * 60_000
const titlesOf = (entries: readonly { readonly title: string }[]) => entries.map((it) => it.title)

describe('going on with something', () => {
  const PANEL = { ...listed('VOD', ['A', 'B', 'C']), ...listed('SERIES', ['X', 'Y']) }
  const episode = (series: Channel, number: number, rest: Partial<HistoryEntry> = {}): HistoryEntry => watchedEntry(series, 40, {
    key: `${series.key}-${number}`, seriesKey: series.key, season: 1, episode: number, ...rest,
  })

  async function save(library: World['library'], ...entries: HistoryEntry[]) {
    for (const entry of entries) {
      later(1_000)
      await library.history.save(entry)
    }
  }

  it('offers one entry of a series, the newest first, dated by the clock', async () => {
    const { library } = await watching(PANEL)
    const [a, x, y] = [named(library, 'A'), named(library, 'X'), named(library, 'Y')]
    await save(library, watchedEntry(a, 40, { watchedAt: 5 }), episode(x, 1), episode(y, 1), episode(x, 2))
    expect(library.history.continueWatching(['VOD', 'SERIES']).map((it) => it.key)).toEqual([`${x.key}-2`, `${y.key}-1`, a.key])
    expect(library.history.continueWatching(['VOD']).map((it) => it.watchedAt > NOW)).toEqual([true])
    expect(library.history.lastEpisode(1, x.key)?.episode).toBe(2)
    expect(library.history.lastEpisode(1, a.key)).toBeNull()
  })

  it('is over at the credits of a film, but not of an episode (BUG-105)', async () => {
    const { library } = await watching(PANEL)
    const [a, b, c, x] = ['A', 'B', 'C', 'X'].map((name) => named(library, name)) as [Channel, Channel, Channel, Channel]
    await save(library, episode(x, 1, { position: 100 }), watchedEntry(c, 40, { duration: 0 }), watchedEntry(b, 50), watchedEntry(a, 96))
    expect(titlesOf(library.history.continueWatching(['VOD', 'SERIES']))).toEqual(['B', 'C', 'X'])
    expect([a, b, c].map((it) => library.history.resumePosition(1, it.key))).toEqual([0, 50, 40])
    await save(library, watchedEntry(a, 10))
    expect(library.history.resumePosition(1, a.key)).toBe(10)
    expect(library.history.entry(1, 'never played')).toBeNull()
  })

  it('has room for what is not finished, whatever was finished since', async () => {
    const { library } = await watching(listed('VOD', ['Half', ...Array.from({ length: 30 }, (_, i) => `Seen ${i}`)]))
    await save(library, watchedEntry(named(library, 'Half'), 50))
    await save(library, ...library.catalogue.browse('VOD', null).slice(1).map((it) => watchedEntry(it, 100)))
    expect(titlesOf(library.history.continueWatching(['VOD']))).toEqual(['Half'])
  })

  const run = (series: Channel, ...numbers: readonly (readonly [number, number])[]): Episode[] => numbers.map(([season, number]) => ({
    id: `${season}-${number}`, title: '', season, number, streamUrl: `${series.key}-${number}`, imageUrl: null, durationSeconds: null,
  }))

  it('is over for a film somebody says they have seen, until it is played again (FEAT-054)', async () => {
    const { library } = await watching(PANEL)
    const a = named(library, 'A')
    const row = () => titlesOf(library.history.continueWatching(['VOD', 'SERIES']))
    await save(library, watchedEntry(a, 40))
    later(1_000)
    const change = await library.seen.toggle(a)
    expect([row(), library.history.resumePosition(1, a.key)]).toEqual([[], 0])
    await library.seen.undo(change)
    expect([row(), library.history.resumePosition(1, a.key)]).toEqual([['A'], 40])
    await library.seen.toggle(a)
    await save(library, watchedEntry(a, 10))
    expect([row(), library.history.resumePosition(1, a.key)]).toEqual([['A'], 10])
  })

  it('is written down as seen at the credits of a film, and of the last episode of a series', async () => {
    const { library } = await watching(PANEL)
    const [a, x] = [named(library, 'A'), named(library, 'X')]
    const seen = () => namesOf(library.seen.list().map((it) => it.channel))
    // A special comes after nothing.
    const episodes = run(x, [0, 9], [1, 1], [2, 3], [1, 8])
    await library.history.save(episode(x, 8, { position: 100 }), episodes)
    await library.history.save(episode(x, 9, { position: 100, season: 0 }), episodes)
    await library.history.save(episode(x, 3, { position: 100, season: 2 }))
    expect(seen()).toEqual([])
    later(1_000)
    await library.history.save(episode(x, 3, { position: 100, season: 2 }), episodes)
    expect([seen(), library.history.continueWatching(['SERIES'])]).toEqual([['X'], []])
    later(1_000)
    await library.history.save(watchedEntry(a, 96))
    expect(seen()).toEqual(['A', 'X'])
  })

  it('takes a finished series back when there is a new episode', async () => {
    const shelf = (added: number) => listed('SERIES', [{ name: 'X', added }])
    const made = await watching(shelf(NOW - DAY))
    const x = named(made.library, 'X')
    await made.library.history.save(episode(x, 1, { position: 100 }), run(x, [1, 1]))
    expect(made.library.history.continueWatching(['SERIES'])).toEqual([])
    later(DAY)
    Object.assign(made.panel, shelf(NOW + DAY))
    await settled(made.library.sources.refresh(1))
    expect(titlesOf(made.library.history.continueWatching(['SERIES']))).toEqual(['X'])
  })

  it('forgets a series as a whole', async () => {
    const { library } = await watching(PANEL)
    const x = named(library, 'X')
    await save(library, episode(x, 1), episode(x, 2), watchedEntry(named(library, 'A'), 40))
    await library.history.remove(episode(x, 2))
    expect(titlesOf(library.history.continueWatching(['VOD', 'SERIES']))).toEqual(['A'])
  })
})

describe('a habit', () => {
  const at = (hour: number) => new Date(2026, 5, 1, hour).getTime()
  const event = (key: string, rest: Partial<WatchEvent> = {}): WatchEvent =>
    ({ sourceId: 1, key, kind: 'VOD', startedAt: at(20), origin: 'ROW', fraction: 0.9, ...rest })

  it('has its hour, and late at night is not midday', () => {
    expect([23, 0]).toContain(usualHour([23, 1]))
    expect([20, 21]).toContain(usualHour([20, 22]))
    expect(usualHour([8])).toBe(8)
  })

  it('counts what was watched and not what was tried, by the way it was found that says most', () => {
    const habits = habitsOf([
      event('a', { origin: 'CONTINUE' }), event('a', { origin: 'SEARCH' }), event('a', { fraction: 0.1 }),
      event('b', { origin: 'CONTINUE' }), event('b'), event('c', { origin: 'ROW' }), event('c', { origin: 'FAVOURITE' }),
      event('elsewhere', { sourceId: 2 }),
    ], 1)
    expect([...habits].map(([key, it]) => [key, it.plays, it.origin])).toEqual([['a', 2, 'SEARCH'], ['b', 2, 'ROW'], ['c', 2, 'FAVOURITE']])
  })

  it('is remembered for a year', async () => {
    const { library, storage } = await watching(listed('VOD', ['A']))
    const events = () => storage.get<WatchEvent[]>('profile/1/events')
    await library.history.watched(named(library, 'A'), 7, NOW - 400 * DAY, 'ROW')
    await library.history.watched(named(library, 'A'), 7, NOW - 300 * DAY, 'ROW')
    expect(await events()).toMatchObject([{ fraction: 1, startedAt: NOW - 300 * DAY, key: 'xtream-vod-2001' }])
  })
})

/** The Movie Database, knowing [titles]. */
function knowing(made: World, titles: Readonly<Record<string, object>>) {
  const names = Object.keys(titles)
  made.tmdb = (path, url) => {
    if (path === '/configuration') return '{}'
    if (path.startsWith('/genre')) return '{"genres":[{"id":1,"name":"Drama"},{"id":2,"name":"Comedy"}]}'
    if (path.startsWith('/search')) {
      const index = names.indexOf(url.searchParams.get('query') ?? '')
      return JSON.stringify({ results: index < 0 ? [] : [{ id: index + 1, ...titles[names[index] ?? ''] }] })
    }
    return JSON.stringify(titles[names[Number(path.split('/')[2]) - 1] ?? ''] ?? {})
  }
}
const asksOf = ({ server }: World) => server.asked.filter((it) => it.includes('themoviedb')).map((it) => new URL(it).pathname.slice(2))

describe('what is known about a title', () => {
  async function described() {
    const made = await watching(listed('VOD', ['Heat (1995)']))
    knowing(made, { Heat: { overview: 'A detective and a thief.', poster_path: '/heat.jpg', vote_average: 8.3 } })
    expect(await settled(made.library.titles.saveKey(' key '))).toBe('accepted')
    return made
  }

  it('is asked for once, kept, and there again at the next launch', async () => {
    const made = await described()
    const { titles } = made.library
    expect(titles.cached('Heat (1995)', 'VOD')).toBeNull()
    const [one, two] = await settled(Promise.all([titles.metadata('Heat (1995)', 'VOD'), titles.metadata('HEAT 1995 4K', 'VOD')]))
    expect(one).toMatchObject({ overview: 'A detective and a thief.', rating: 8.3 })
    expect(two).toEqual(one)
    expect(titles.cached('Heat 1995', 'VOD')).toEqual(one)
    const asked = asksOf(made).length
    await vi.advanceTimersByTimeAsync(2_000)
    const again = await made.reopened()
    expect(await settled(again.titles.metadata('Heat (1995)', 'VOD'))).toEqual(one)
    expect(asksOf(made)).toHaveLength(asked)
  })

  it('is asked for again after a fortnight', async () => {
    const made = await described()
    await settled(made.library.titles.metadata('Heat (1995)', 'VOD'))
    later(15 * DAY)
    expect(made.library.titles.cached('Heat (1995)', 'VOD')).toBeNull()
    const asked = asksOf(made).length
    await settled(made.library.titles.metadata('Heat (1995)', 'VOD'))
    expect(asksOf(made).length).toBeGreaterThan(asked)
  })

  it('can be that there is no such film, but not that nobody answered', async () => {
    const made = await described()
    const { titles } = made.library
    expect(await settled(titles.metadata('Nonexistent', 'VOD'))).toBeNull()
    const asked = asksOf(made).length
    await settled(titles.metadata('Nonexistent', 'VOD'))
    expect(asksOf(made)).toHaveLength(asked)
    const answers = made.tmdb
    made.tmdb = () => 429
    expect(await settled(titles.metadata('Heat', 'SERIES'))).toBeNull()
    made.tmdb = answers
    expect(await settled(titles.metadata('Heat', 'SERIES'))).not.toBeNull()
  })

  it('is never asked for a channel, or without a key', async () => {
    const made = await described()
    const asked = asksOf(made).length
    expect(await settled(made.library.titles.metadata('Heat', 'LIVE'))).toBeNull()
    await settled(made.library.titles.clearKey())
    expect(made.library.titles.hasKey).toBe(false)
    expect(await settled(made.library.titles.metadata('Heat', 'VOD'))).toBeNull()
    expect(asksOf(made)).toHaveLength(asked)
  })

  it('is kept with the key it was asked with', async () => {
    const made = await described()
    const { titles } = made.library
    await settled(titles.metadata('Heat', 'VOD'))
    expect(await settled(titles.saveKey('  key  '))).toBe('accepted')
    expect(titles.cached('Heat', 'VOD')).not.toBeNull()
    expect(await settled(titles.saveKey('another'))).toBe('accepted')
    expect(titles.cached('Heat', 'VOD')).toBeNull()
    made.tmdb = () => 401
    expect(await settled(titles.saveKey('wrong'))).toBe('rejected')
    expect(await made.secrets.tmdbKey()).toBe('another')
  })

  it('can be asked for again, and stays when that is refused', async () => {
    const made = await described()
    const { titles } = made.library
    await settled(titles.metadata('Heat (1995)', 'VOD'))
    for (const [reply, outcome] of [[401, 'key-rejected'], [429, 'rate-limited'], [500, 'unavailable']] as const) {
      made.tmdb = () => reply
      expect(await settled(titles.refreshMetadata('Heat (1995)', 'VOD'))).toBe(outcome)
      expect(titles.cached('Heat (1995)', 'VOD')?.overview).toBe('A detective and a thief.')
    }
    knowing(made, { Heat: { overview: 'Another story.' } })
    const heard = vi.fn()
    made.library.on(['titles'], heard)
    expect(await settled(titles.refreshMetadata('Heat (1995)', 'VOD'))).toBe('updated')
    expect(heard).toHaveBeenCalled()
    expect(titles.cached('Heat (1995)', 'VOD')?.overview).toBe('Another story.')
    expect(await settled(titles.refreshMetadata('Nonexistent', 'VOD'))).toBe('no-match')
  })
})

describe('what is popular', () => {
  const ranking = (...names: string[]) => JSON.stringify({ results: names.map((title, index) => ({ id: index + 1, title, name: title, release_date: '2021-01-01' })) })
  const popular = (made: World, films: () => string | number, series: () => string | number) => {
    made.tmdb = (path) => (path === '/configuration' ? '{}' : path.includes('/movie') ? films() : path.includes('/tv') ? series() : '{}')
  }
  const row = ({ library }: World, id: 'POPULAR_MOVIES' | 'POPULAR_SERIES' = 'POPULAR_MOVIES') =>
    library.titles.feed(id).map((it) => [it.position, it.rank, it.title, it.channel?.name ?? null])

  async function ranked(films: () => string | number, series: () => string | number = () => ranking()) {
    const made = await watching({ ...listed('VOD', ['Dune (1984)', 'Dune (2021) [4K]', 'Heat', 'Wonder Woman', 'Wonder Woman 1984 4K', 'Death Race']), ...listed('SERIES', ['Severance']) })
    popular(made, films, series)
    await settled(made.library.titles.saveKey('key'))
    await settled(made.library.titles.refreshFeeds())
    return made
  }

  it('is nothing without a key, and nobody is asked', async () => {
    const made = await watching(listed('VOD', ['Dune']))
    await settled(made.library.titles.refreshFeeds())
    expect([asksOf(made), row(made)]).toEqual([[], []])
  })

  it('has the copy of the right year, and says what the provider does not have', async () => {
    const made = await ranked(() => ranking('Nothing Here', 'Dune'))
    expect(row(made)).toEqual([[0, 1, 'Nothing Here', null], [1, 2, 'Dune', 'Dune (2021) [4K]']])
    const again = await made.reopened()
    await again.profiles.select(1)
    expect(again.titles.feed('POPULAR_MOVIES')).toHaveLength(2)
  })

  it('finds a film that is named after a year, and not the one without it (BUG-135)', async () => {
    const made = await ranked(() => ranking('Wonder Woman 1984', 'Death Race 2000'))
    expect(row(made)).toEqual([[0, 1, 'Wonder Woman 1984', 'Wonder Woman 1984 4K'], [1, 2, 'Death Race 2000', null]])
  })

  it('is ten of each kind', async () => {
    const made = await ranked(() => ranking(...Array.from({ length: 20 }, (_, i) => `Film ${i}`)), () => ranking('Severance'))
    expect(row(made)).toHaveLength(10)
    expect(row(made, 'POPULAR_SERIES')).toEqual([[0, 1, 'Severance', 'Severance']])
  })

  it('is asked for each kind by its own age, and a refusal is no answer (BUG-114)', async () => {
    let answers: string | number = 429
    const made = await ranked(() => ranking('Dune'), () => answers)
    const asks = () => asksOf(made).filter((it) => it.includes('popular') || it.includes('trending')).map((it) => (it.includes('/movie') ? 'film' : 'series'))
    expect(asks()).toEqual(['film', 'series'])
    answers = ranking('Severance')
    await settled(made.library.titles.refreshFeeds(true))
    expect(asks()).toEqual(['film', 'series', 'series'])
    expect(row(made, 'POPULAR_SERIES')).toHaveLength(1)
    later(50 * HOUR)
    answers = 500
    await settled(made.library.titles.refreshFeeds())
    expect(asks()).toEqual(['film', 'series', 'series', 'film', 'series'])
    expect(row(made, 'POPULAR_SERIES')).toHaveLength(1)
  })
})

describe('what somebody may like', () => {
  const FILMS = ['Seen 1', 'Seen 2', 'Seen 3', 'Seen 4', 'Seen 5', 'New 1', 'New 1 4K', 'New 2', 'Unknown', 'Funny']
  const suggested = ({ library }: World) => library.titles.feed('YOU_MAY_LIKE')

  async function known() {
    const made = await watching(listed('VOD', FILMS.map((name) => ({ name, shelf: name === 'New 2' ? 'B' : 'A' }))))
    const drama = { genre_ids: [1], genres: [{ name: 'Drama' }], poster_path: '/a.jpg' }
    knowing(made, Object.fromEntries([...FILMS.slice(0, 8).map((name) => [name.replace(' 4K', ''), drama]), ['Funny', { genres: [{ name: 'Comedy' }] }]]) as Record<string, object>)
    await settled(made.library.titles.saveKey('key'))
    for (const name of FILMS) await settled(made.library.titles.metadata(name, 'VOD'))
    return made
  }

  async function watch({ library }: World, ...names: string[]) {
    for (const name of names) await library.history.save(watchedEntry(named(library, name), 100))
  }

  it('is nothing until enough was watched, and starring counts', async () => {
    const made = await known()
    await settled(made.library.titles.refreshFeeds(true))
    expect(suggested(made)).toEqual([])
    await watch(made, 'Seen 1', 'Seen 2', 'Seen 3')
    for (const name of ['Seen 3', 'Seen 4', 'Seen 5']) await made.library.catalogue.toggleFavourite(named(made.library, name))
    await settled(made.library.titles.refreshFeeds(true))
    // And not the comedy, which nobody here has shown an interest in (BUG-145).
    expect(titlesOf(suggested(made)).slice().sort()).toEqual(['New 1', 'New 2'])
    expect(suggested(made)[0]?.becauseOf).toMatch(/^seen/)
  })

  it('has nothing from a hidden category', async () => {
    const made = await known()
    await watch(made, ...FILMS.slice(0, 5))
    await made.library.catalogue.hideCategory('VOD', 'B', true)
    await settled(made.library.titles.refreshFeeds(true))
    expect(titlesOf(suggested(made))).not.toContain('New 2')
    expect(suggested(made)).not.toEqual([])
  })

  const films = (made: World, names: readonly string[], about: Readonly<Record<string, object>>) =>
    (async () => {
      knowing(made, about)
      await settled(made.library.titles.saveKey('key'))
      for (const name of names) await settled(made.library.titles.metadata(name, 'VOD'))
    })()

  it('learns from what was only marked or liked, and offers none of that (BUG-145)', async () => {
    const made = await known()
    for (const name of ['Seen 1', 'Seen 2', 'Seen 3']) await made.library.seen.toggle(named(made.library, name))
    for (const name of ['Seen 4', 'Seen 5']) await made.library.titles.setOpinion(name, 'VOD', 'UP')
    await made.library.titles.setOpinion('New 1', 'VOD', 'DOWN')
    await settled(made.library.titles.refreshFeeds(true))
    const names = titlesOf(suggested(made))
    expect(names).toContain('New 2')
    for (const name of ['Seen 1', 'Seen 2', 'Seen 3', 'New 1', 'New 1 4K']) expect(names).not.toContain(name)
  })

  it('leaves the row as it is marked as seen or turned down', async () => {
    const made = await known()
    await watch(made, ...FILMS.slice(0, 5))
    await settled(made.library.titles.refreshFeeds(true))
    expect(titlesOf(suggested(made)).slice().sort()).toEqual(['New 1', 'New 2'])
    const change = await made.library.seen.toggle(named(made.library, 'New 2'))
    expect(titlesOf(suggested(made))).toEqual(['New 1'])
    await made.library.seen.undo(change)
    await made.library.titles.setOpinion('New 1', 'VOD', 'DOWN')
    expect(titlesOf(suggested(made))).toEqual(['New 2'])
  })

  it('reads an opinion from before its kind was kept', async () => {
    const made = await known()
    await watch(made, ...FILMS.slice(0, 5))
    await made.storage.set('profile/1/opinions', new Map([['new 1', 'DOWN']]))
    await vi.advanceTimersByTimeAsync(2_000)
    const library = await made.reopened()
    await library.profiles.select(1)
    await settled(library.titles.refreshFeeds(true))
    expect(library.titles.opinion('New 1')).toBe('DOWN')
    expect(titlesOf(library.titles.feed('YOU_MAY_LIKE'))).toEqual(['New 2'])
  })

  it('tells two films of one name by their year (BUG-145)', async () => {
    const seen = Array.from({ length: 5 }, (_, i) => `Seen ${i}`)
    const names = [...seen, 'Ferry (1984)', 'Ferry (2021)']
    const made = await watching(listed('VOD', names))
    const about = (id: number, name: string) => ({ genre_ids: [id], genres: [{ name }] })
    await films(made, seen, Object.fromEntries(seen.map((name) => [name, about(1, 'Drama')])))
    for (const [name, genre] of [['Ferry (1984)', about(1, 'Drama')], ['Ferry (2021)', about(2, 'Comedy')]] as const) {
      knowing(made, { Ferry: genre })
      await settled(made.library.titles.metadata(name, 'VOD'))
    }
    await watch(made, ...seen)
    await settled(made.library.titles.refreshFeeds(true))
    expect(titlesOf(suggested(made))).toEqual(['Ferry (1984)'])
  })

  it('makes room in a full row for something new once it has stood for a fortnight', async () => {
    const some = (what: string, count: number) => Array.from({ length: count }, (_, i) => `${what} ${i}`)
    const [seen, laughed] = [some('Seen', 5), some('Laughed', 5)]
    const [sad, funny] = [[...seen, ...some('Sad', 30)], [...laughed, ...some('Funny', 10)]]
    const made = await watching(listed('VOD', [...sad, ...funny]))
    const all = (names: readonly string[], name: string) => names.map((it) => [it, { genres: [{ name }] }] as const)
    await films(made, [...sad, ...funny], Object.fromEntries([...all(sad, 'Drama'), ...all(funny, 'Comedy')]))
    await watch(made, ...seen)
    await settled(made.library.titles.refreshFeeds(true))
    const first = titlesOf(suggested(made))
    expect([first.length, first.filter((name) => name.startsWith('Funny'))]).toEqual([20, []])

    // Another taste. It finds a full row that is from this week, and has to wait.
    for (const name of laughed) await made.library.seen.toggle(named(made.library, name))
    later(DAY)
    await settled(made.library.titles.refreshFeeds(true))
    expect(titlesOf(suggested(made))).toEqual(first)

    later(14 * DAY)
    await settled(made.library.titles.refreshFeeds(true))
    const second = titlesOf(suggested(made))
    expect(second).toHaveLength(20)
    expect(second.some((name) => name.startsWith('Funny'))).toBe(true)
    // What was there and may stay is where it was, and what is new is after it.
    const kept = second.filter((name) => first.includes(name))
    expect(second.slice(0, kept.length)).toEqual(first.filter((name) => kept.includes(name)))
  })

  it('keeps its places, and loses what the provider drops', async () => {
    const made = await known()
    await watch(made, ...FILMS.slice(0, 5))
    await settled(made.library.titles.refreshFeeds(true))
    const before = suggested(made)
    later(HOUR)
    await settled(made.library.titles.refreshFeeds(true))
    expect(titlesOf(suggested(made)).slice(0, before.length)).toEqual(titlesOf(before))
    expect(suggested(made).map((it) => it.position)).toEqual(suggested(made).map((_, index) => index))
    // Taken off the shelf by the provider: gone at once, without the row being worked out again.
    const streams = JSON.parse(String(made.panel.get_vod_streams)) as { name: string }[]
    made.panel.get_vod_streams = JSON.stringify(streams.filter((it) => it.name !== 'New 2'))
    later(HOUR)
    await settled(made.library.sources.refresh(1))
    expect(titlesOf(suggested(made))).not.toContain('New 2')
  })

  it('is made anew when what it was suggested for was watched again', async () => {
    const made = await known()
    await watch(made, ...FILMS.slice(0, 5))
    await settled(made.library.titles.refreshFeeds(true))
    const madeAt = async () => [...await made.storage.get<Map<string, HeldFeedEntry[]>>('profile/1/feeds') ?? []]
      .flatMap(([, row]) => row).filter((it) => it.becauseOf).map((it) => it.builtAt)
    const [first = 0] = await madeAt()
    later(HOUR)
    await settled(made.library.titles.refreshFeeds(true))
    expect((await madeAt())[0]).toBe(first)
    await watch(made, ...FILMS.slice(0, 5))
    later(HOUR)
    await settled(made.library.titles.refreshFeeds(true))
    expect(Math.min(...await madeAt())).toBeGreaterThan(first + HOUR)
  })

  it('is the row of whoever is watching', async () => {
    const made = await known()
    await watch(made, ...FILMS.slice(0, 5))
    await settled(made.library.titles.refreshFeeds())
    expect(suggested(made)).not.toEqual([])
    const other = await made.library.profiles.add('Other', null)
    await made.library.profiles.select(other?.id ?? 0)
    await settled(made.library.titles.refreshFeeds())
    expect(suggested(made)).toEqual([])
  })
})

describe('the slider', () => {
  it('shows five that have a picture, and five others when asked', async () => {
    const names = Array.from({ length: 14 }, (_, i) => `Film ${String.fromCharCode(65 + i)}`)
    const made = await watching(listed('VOD', names.map((name, index) => ({ name, added: NOW - index * DAY }))))
    knowing(made, Object.fromEntries(names.slice(0, 12).map((name) => [name, { backdrop_path: '/wide.jpg' }])) as Record<string, object>)
    expect(await settled(made.library.titles.featured(0))).toEqual([])
    await settled(made.library.titles.saveKey('key'))
    const first = await settled(made.library.titles.featured(0))
    const second = await settled(made.library.titles.featured(1))
    expect([first.length, second.length]).toEqual([5, 5])
    expect(first.every((it) => it.metadata.backdropUrl)).toBe(true)
    expect(namesOf((await settled(made.library.titles.featured(0))).map((it) => it.channel))).toEqual(namesOf(first.map((it) => it.channel)))
    expect(new Set([...first, ...second].map((it) => it.channel.id)).size).toBeGreaterThan(5)
  })
})
