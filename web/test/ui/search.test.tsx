// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import type { SearchResults } from '../../src/core/library'
import { SearchTab, suggestionsFor } from '../../src/ui/search'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { channel, choose, fakeLibrary, layOutInOrder, profile, show, source, type } from './fakes'

beforeAll(layOutInOrder)
let screen: Screen
/** The question outlives the tab, by profile. */
let person = 100
beforeEach(() => {
  person++
  vi.useFakeTimers()
})
afterEach(async () => {
  vi.useRealTimers()
  await screen.close()
})

const found: SearchResults = {
  live: [channel(1, 'Harbour TV', { kind: 'LIVE' })],
  films: [channel(2, 'Harbour HD', { searchTitle: 'harbour' }), channel(3, 'Harbour 4K', { searchTitle: 'harbour' })],
  series: [],
}
const open = async (search = vi.fn(() => found), change = {}) => {
  const library = fakeLibrary(
    { catalogue: { search, filters: () => ({ genres: ['Drama', 'Comedy'], years: [2024, 2023] }), ...change } },
    { sources: [source(1, 'Home')], active: profile(person, 'Ada'), hasKey: true },
  )
  screen = await show(<SearchTab />, { library })
  return search
}
const settle = () => act(async () => { vi.advanceTimersByTime(300) })
const text = () => screen.root.textContent ?? ''

describe('search', () => {
  it('waits for the typing to stop', async () => {
    const search = await open()
    expect(text()).toContain(t('tv_search_prompt'))
    await type(t('tv_search_field'), 'har')
    await type('har', 'harb')
    await type('harb', 'harbour')
    expect(search).not.toHaveBeenCalled()
    await settle()
    expect(search).toHaveBeenCalledOnce()
    expect(search).toHaveBeenCalledWith('harbour', { genre: null, year: null, includeHidden: false })
    expect(text()).toContain(t('tv_tab_live'))
    expect(text()).toContain(t('tv_tab_movies'))
    expect(text()).not.toContain(t('tv_tab_series'))
  })

  it('leaves live channels out when asked to', async () => {
    await open()
    await type(t('tv_search_field'), 'harbour')
    await settle()
    await choose(t('tv_search_include_live'))
    expect(text()).not.toContain('Harbour TV')
    expect(text()).toContain('Harbour HD')
  })

  it('finds by genre and by year alone, and a year pressed again is given up', async () => {
    const search = await open()
    await choose(t('tv_search_advanced'))
    await choose('Drama')
    expect(search).toHaveBeenLastCalledWith('', { genre: 'Drama', year: null, includeHidden: false })
    await choose(t('tv_search_filter_years'))
    await choose('2024')
    expect(search).toHaveBeenLastCalledWith('', { genre: 'Drama', year: 2024, includeHidden: false })
    await choose('2024')
    expect(search).toHaveBeenLastCalledWith('', { genre: 'Drama', year: null, includeHidden: false })
    await choose(t('tv_search_clear'))
    expect(text()).toContain(t('tv_search_prompt'))
  })

  it('says when there is nothing, and only once it has looked', async () => {
    await open(vi.fn(() => ({ live: [], films: [], series: [] })))
    await type(t('tv_search_field'), 'zzz')
    expect(text()).not.toContain(t('tv_search_empty'))
    await settle()
    expect(text()).toContain(t('tv_search_empty'))
  })

  it('still has the question when its tab is opened again, for the same person', async () => {
    await open()
    await type(t('tv_search_field'), 'harbour')
    await settle()
    await screen.close()
    await open()
    expect(text()).toContain('Harbour HD')
    await screen.close()
    person++
    await open()
    expect(text()).toContain(t('tv_search_prompt'))
  })

  it('suggests each title once', async () => {
    await open()
    expect(suggestionsFor(found, 'ha')).toEqual(['Harbour HD', 'Harbour TV'])
    expect(suggestionsFor(found, 'h')).toEqual([])
  })
})
