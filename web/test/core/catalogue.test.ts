/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { SearchOptions } from '../../src/core/library'
import { DAY, listed, named, namesOf, NOW, settled, watchedEntry, watching } from './world'

/**
 * What the screens are shown, over a whole library. Ported from `MergedTitlesQueryTest.kt`,
 * `RecentlyAddedQueryTest.kt`, `HiddenCategorySearchTest.kt`, `GenreAndScriptQueryTest.kt`, `CategoryOrderTest.kt`
 * and `SearchRepositoryTest.kt`.
 */
beforeEach(() => { vi.useFakeTimers({ now: NOW }) })
afterEach(() => { vi.useRealTimers() })

const PLAIN: SearchOptions = { genre: null, year: null, includeHidden: false }

const FILMS = listed('VOD', [
  { name: 'Dune (2021) SD', shelf: 'Old' },
  { name: 'Dune (2021) 4K', shelf: 'New' },
  { name: 'Dune (1984)', shelf: 'Old' },
  { name: 'Heat (1995)', shelf: 'New' },
  { name: 'مسلسل الاختيار', shelf: 'New' },
  { name: 'فيلم آخر', shelf: 'New' },
])

describe('duplicates', () => {
  it('are all shown until somebody asks for one of each', async () => {
    const { library } = await watching(FILMS)
    expect(library.catalogue.browse('VOD', null)).toHaveLength(6)
    expect(library.catalogue.versions(named(library, 'Dune (2021) SD'))).toEqual([])
  })

  it('merge into the first listing, by title and year, and never without a title (BUG-081)', async () => {
    const { library } = await watching(FILMS)
    await library.settings.set('mergeDuplicateTitles', true)
    expect(namesOf(library.catalogue.browse('VOD', null)))
      .toEqual(['Dune (2021) SD', 'Dune (1984)', 'Heat (1995)', 'مسلسل الاختيار', 'فيلم آخر'])
    expect(library.catalogue.versions(named(library, 'Dune (2021) SD')).map((it) => it.label)).toEqual(['SD', '4K'])
    expect(library.catalogue.versions(named(library, 'Heat (1995)'))).toEqual([])
  })

  it('merge into the first listing that is shown (BUG-080)', async () => {
    const { library } = await watching(FILMS)
    await library.settings.set('mergeDuplicateTitles', true)
    await library.catalogue.hideCategory('VOD', 'Old', true)
    expect(namesOf(library.catalogue.browse('VOD', null)).slice(0, 2)).toEqual(['Dune (2021) 4K', 'Heat (1995)'])
  })

  it('are counted where they are shown, and a hidden category keeps its own (BUG-080)', async () => {
    const { library } = await watching(FILMS)
    await library.settings.set('mergeDuplicateTitles', true)
    const counts = () => library.catalogue.categories('VOD', true).map((it) => [it.title, it.itemCount, it.isHidden])
    expect(counts()).toEqual([['Old', 2, false], ['New', 3, false]])
    for (const { title, itemCount } of library.catalogue.categories('VOD')) {
      expect(library.catalogue.browse('VOD', title), title).toHaveLength(itemCount)
    }
    await library.catalogue.hideCategory('VOD', 'Old', true)
    expect(counts()).toEqual([['Old', 2, true], ['New', 4, false]])
  })

  it('are found by the name of any of them, and starred ones stay (BUG-080)', async () => {
    const { library } = await watching(FILMS)
    const second = named(library, 'Dune (2021) 4K')
    await library.catalogue.toggleFavourite(second)
    await library.settings.set('mergeDuplicateTitles', true)
    expect(namesOf(library.catalogue.search('4k', PLAIN).films)).toEqual(['Dune (2021) 4K'])
    expect(namesOf(library.catalogue.search('dune', PLAIN).films)).toEqual(['Dune (2021) SD', 'Dune (1984)'])
    expect(namesOf(library.catalogue.favourites())).toEqual(['Dune (2021) 4K'])
  })

  it('merge into one shelf only when they merge at all', async () => {
    const { library } = await watching(FILMS)
    await library.settings.set('mergeCategories', true)
    expect(library.settings.current().mergeCategories).toBe(false)
    await library.settings.set('mergeDuplicateTitles', true)
    expect(library.settings.current().mergeCategories).toBe(true)
  })
})

describe('hidden scripts', () => {
  it('are out of every list, and a search can be told to look anyway', async () => {
    const { library } = await watching(FILMS)
    await library.settings.set('hiddenScripts', ['Arabic'])
    expect(library.catalogue.browse('VOD', null)).toHaveLength(4)
    expect(library.catalogue.browse('VOD', 'New')).toHaveLength(2)
    expect(library.catalogue.rows('VOD', 40).map((row) => row.items.length)).toEqual([2, 2])
    expect(library.catalogue.search('الاختيار', PLAIN).films).toEqual([])
    expect(library.catalogue.search('الاختيار', { ...PLAIN, includeHidden: true }).films).toHaveLength(1)
  })
})

describe('the categories', () => {
  const CHANNELS = listed('LIVE', [
    { name: 'One', shelf: 'News' }, { name: 'Two', shelf: 'Sport' }, { name: 'Three', shelf: 'Kids' }, { name: 'Four', shelf: 'News' },
  ], ['Sport', 'News', 'Kids'])
  const titles = (all: readonly { readonly title: string }[]) => all.map((it) => it.title)

  it('are in the order of the provider\'s own list of them', async () => {
    const { library } = await watching(CHANNELS)
    expect(titles(library.catalogue.categories('LIVE'))).toEqual(['Sport', 'News', 'Kids'])
    expect(library.catalogue.rows('LIVE', 1).map((row) => namesOf(row.items))).toEqual([['Two'], ['One'], ['Three']])
  })

  it('move one place, and not off either end', async () => {
    const { library } = await watching(CHANNELS)
    const { catalogue } = library
    await catalogue.renameCategory('LIVE', 'Kids', ' For the children ')
    await catalogue.hideCategory('LIVE', 'News', true)
    await catalogue.moveCategory('LIVE', 'Kids', -1)
    expect(catalogue.categories('LIVE', true).map((it) => [it.title, it.displayTitle, it.isHidden]))
      .toEqual([['Sport', 'Sport', false], ['Kids', 'For the children', false], ['News', 'News', true]])
    await catalogue.moveCategory('LIVE', 'Sport', -1)
    await catalogue.moveCategory('LIVE', 'News', 1)
    expect(titles(catalogue.categories('LIVE', true))).toEqual(['Sport', 'Kids', 'News'])
  })

  it('have their own name back when a new one is blank', async () => {
    const { library } = await watching(CHANNELS)
    await library.catalogue.renameCategory('LIVE', 'Kids', 'Children')
    await library.catalogue.renameCategory('LIVE', 'Kids', '  ')
    expect(library.catalogue.categories('LIVE')[2]?.displayTitle).toBe('Kids')
  })

  it('are one person\'s, and kept', async () => {
    const made = await watching(CHANNELS)
    await made.library.catalogue.hideCategory('LIVE', 'News', true)
    const other = await made.library.profiles.add('Other', null)
    await made.library.profiles.select(other?.id ?? 0)
    expect(titles(made.library.catalogue.categories('LIVE'))).toEqual(['Sport', 'News', 'Kids'])
    const again = await made.reopened()
    await again.profiles.select(again.profiles.all()[0]?.id ?? 0)
    expect(titles(again.catalogue.categories('LIVE'))).toEqual(['Sport', 'Kids'])
    expect(namesOf(again.catalogue.browse('LIVE', null))).toEqual(['Two', 'Three'])
  })
})

describe('the search', () => {
  const EVERYTHING = {
    ...listed('LIVE', [{ name: 'Drama One', shelf: 'A' }, { name: 'Film Drama', shelf: 'A' }, { name: 'Film News', shelf: 'A' }]),
    ...listed('VOD', [{ name: 'Film Heat (1995)', shelf: 'A' }, { name: 'Film Dune (2021)', shelf: 'B' }, { name: 'Dune (1984)', shelf: 'B' }]),
    ...listed('SERIES', [{ name: 'Film School', shelf: 'A' }, { name: 'Hidden Film', shelf: 'B' }]),
  }

  it('looks in every kind, in any case, and for nothing when nothing is asked', async () => {
    const { library } = await watching(EVERYTHING)
    const found = library.catalogue.search(' FILM ', PLAIN)
    expect([namesOf(found.live), namesOf(found.films), namesOf(found.series)])
      .toEqual([['Film Drama', 'Film News'], ['Film Heat (1995)', 'Film Dune (2021)'], ['Film School', 'Hidden Film']])
    expect(library.catalogue.search('  ', PLAIN)).toEqual({ live: [], films: [], series: [] })
  })

  it('leaves a hidden category out, of its own kind and only for its viewer', async () => {
    const { library } = await watching(EVERYTHING)
    await library.catalogue.hideCategory('VOD', 'B', true)
    expect(namesOf(library.catalogue.search('film', PLAIN).films)).toEqual(['Film Heat (1995)'])
    expect(namesOf(library.catalogue.search('film', PLAIN).series)).toEqual(['Film School', 'Hidden Film'])
    expect(library.catalogue.search('film', { ...PLAIN, includeHidden: true }).films).toHaveLength(2)
  })

  it('stops at forty of a kind', async () => {
    const { library } = await watching(listed('VOD', Array.from({ length: 60 }, (_, i) => `Film ${i}`)))
    expect(library.catalogue.search('film', PLAIN).films).toHaveLength(40)
  })

  it('finds a name whose letters are more in lower case, and the ones after it', async () => {
    const { library } = await watching(listed('VOD', ['İİİİ Film', 'Heat', 'Ronin']))
    expect(namesOf(library.catalogue.search('heat', PLAIN).films)).toEqual(['Heat'])
    expect(namesOf(library.catalogue.search('nin', PLAIN).films)).toEqual(['Ronin'])
  })

  async function described() {
    const made = await watching(EVERYTHING)
    made.tmdb = (path, url) => {
      if (path === '/configuration') return '{}'
      if (path.startsWith('/search')) return `{"results":[{"id":${{ 'Film Heat': 1, 'Film Dune': 2, Dune: 3 }[url.searchParams.get('query') ?? ''] ?? 9}}]}`
      const about = { 1: ['Crime"},{"name":"Drama', '1995-12-15'], 2: ['Science Fiction', '2021-09-15'], 3: ['Fiction', ''] }[path.split('/')[2] ?? '']
      return about ? `{"genres":[{"name":"${about[0]}"}],"release_date":"${about[1]}"}` : '{}'
    }
    expect(await settled(made.library.titles.saveKey('key'))).toBe('accepted')
    for (const name of ['Film Heat (1995)', 'Film Dune (2021)', 'Dune (1984)']) await settled(made.library.titles.metadata(name, 'VOD'))
    return made
  }

  it('can be narrowed to a genre and a year that are known (AC-SRCH)', async () => {
    const { library } = await described()
    expect(library.catalogue.filters()).toEqual({ genres: ['Crime', 'Drama', 'Fiction', 'Science Fiction'], years: [2021, 1995, 1984] })
    const films = (options: Partial<SearchOptions>, term = '') => namesOf(library.catalogue.search(term, { ...PLAIN, ...options }).films)
    expect(films({ genre: 'crime' })).toEqual(['Film Heat (1995)'])
    expect(films({ genre: 'Fiction' })).toEqual(['Dune (1984)'])
    expect(films({ year: 2021 })).toEqual(['Film Dune (2021)'])
    expect(films({ year: 1984 })).toEqual(['Dune (1984)'])
    expect(films({ genre: 'Crime', year: 2021 })).toEqual([])
    expect(films({ genre: 'Crime' }, 'heat')).toEqual(['Film Heat (1995)'])
    expect(films({ genre: 'Crime' }, 'dune')).toEqual([])
  })

  it('has live channels in a narrowed answer only when they are asked for, and never by year', async () => {
    const { library } = await described()
    const live = (options: Partial<SearchOptions>, term = '') => namesOf(library.catalogue.search(term, { ...PLAIN, ...options }).live)
    expect(live({ genre: 'Drama' })).toEqual([])
    await library.settings.set('showLiveInSearch', true)
    expect(live({ genre: 'Drama' })).toEqual(['Drama One', 'Film Drama'])
    expect(live({ genre: 'Drama' }, 'film')).toEqual(['Film Drama'])
    expect(live({ year: 1995 }, 'film')).toEqual([])
  })

  it('has nothing to be narrowed by without a key', async () => {
    const { library } = await described()
    await settled(library.titles.clearKey())
    expect(library.catalogue.filters()).toEqual({ genres: [], years: [] })
  })
})

describe('what was added lately', () => {
  it('is what the provider dates to the last thirty days, newest first', async () => {
    const { library } = await watching({
      ...listed('VOD', [
        { name: 'Last week', added: NOW - 7 * DAY }, { name: 'Last year', added: NOW - 400 * DAY }, { name: 'Undated' },
        { name: 'Today', added: NOW }, { name: 'Also last week', added: NOW - 7 * DAY },
      ]),
      ...listed('SERIES', [{ name: 'Yesterday', added: NOW - DAY }]),
    })
    const { items, orderedByDate } = library.catalogue.recentlyAdded(15)
    expect([namesOf(items), orderedByDate]).toEqual([['Today', 'Yesterday', 'Last week', 'Also last week'], true])
    expect(namesOf(library.catalogue.recentlyAdded(2).items)).toEqual(['Today', 'Yesterday'])
  })

  it('gives no place to what cannot be read or is hidden (BUG-113)', async () => {
    const { library } = await watching(listed('VOD', [
      { name: 'مسلسل', added: NOW }, { name: 'Hidden', shelf: 'B', added: NOW }, { name: 'Readable', added: NOW - DAY },
    ]))
    await library.settings.set('hiddenScripts', ['Arabic'])
    await library.catalogue.hideCategory('VOD', 'B', true)
    expect(namesOf(library.catalogue.recentlyAdded(1).items)).toEqual(['Readable'])
  })

  it('is the end of each list when nothing has a date, and does not claim more', async () => {
    const { library } = await watching({ ...listed('VOD', ['A', 'B', 'C', 'D']), ...listed('SERIES', ['X', 'Y']) })
    const { items, orderedByDate } = library.catalogue.recentlyAdded(5)
    expect([namesOf(items), orderedByDate]).toEqual([['D', 'Y', 'C', 'X', 'B'], false])
  })
})

describe('a favourite', () => {
  it('is a toggle, sorted by kind and kept over a refresh', async () => {
    const { library } = await watching({ ...listed('LIVE', ['Channel']), ...listed('VOD', ['A', 'B']), ...listed('SERIES', ['X']) })
    for (const name of ['B', 'A', 'X', 'Channel']) await library.catalogue.toggleFavourite(named(library, name))
    await library.history.save(watchedEntry(named(library, 'A'), 40))
    await settled(library.sources.refresh(library.sources.active()?.id ?? 0))
    expect(namesOf(library.catalogue.favourites())).toEqual(['Channel', 'X', 'A', 'B'])
    expect(library.history.resumePosition(1, named(library, 'A').key)).toBe(40)
    await library.catalogue.toggleFavourite(named(library, 'B'))
    expect(library.catalogue.isFavourite(named(library, 'B'))).toBe(false)
    expect(namesOf(library.catalogue.favourites())).toEqual(['Channel', 'X', 'A'])
  })
})
