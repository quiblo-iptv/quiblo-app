// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import type { Library, SeenChannel } from '../../src/core/library'
import type { Channel, HistoryEntry } from '../../src/core/model'
import { monthLabel } from '../../src/ui/dates'
import { FilmScreen } from '../../src/ui/film'
import { MyListTab } from '../../src/ui/my-list'
import { focusFirst } from '../../src/ui/remote'
import { SeriesScreen } from '../../src/ui/series'
import type { Held, Screen } from './fakes'
import { at, channel, choose, fakeLibrary, keys, layOutInOrder, profile, show, source, walkTo } from './fakes'

/** My List, and the eye on a title's own page (FEAT-054). */
beforeAll(layOutInOrder)
let screen: Screen
afterEach(() => screen.close())

const day = (text: string) => new Date(text).getTime()

const FILM = channel(1, 'Night Ferry (2019)')
const OTHER = channel(2, 'Low Tide')
const SERIES = channel(3, 'Harbour', { kind: 'SERIES' })
const NEWS = channel(4, 'News', { kind: 'LIVE' })
let next = 0
const held = (): Held => {
  // The tab remembers what it was left on for whoever is watching, so each test is somebody else.
  const who = profile(++next, `Somebody ${next}`)
  return { profiles: [who], active: who, sources: [source(1, 'Mine')] }
}

/** Keeps what was seen and what is kept, as the real one does. */
function library(seen: SeenChannel[] = [], kept: readonly Channel[] = []): Library {
  const it: Library = fakeLibrary({
    catalogue: { favourites: () => kept, isFavourite: (one) => kept.includes(one) },
    seen: {
      list: () => seen,
      at: (one) => seen.find((it) => it.channel === one)?.at ?? null,
      toggle: async (one) => {
        const mark = seen.find((it) => it.channel === one)
        if (mark) seen.splice(seen.indexOf(mark), 1)
        else seen.unshift({ channel: one, at: Date.now() })
        await it.settings.set('seekSeconds', 10)
        return { channel: one, removed: mark ? [mark as never] : [] }
      },
    },
    guide: { nowNext: () => [{ start: 0, end: Infinity, title: 'The evening news' } as never] },
  }, held())
  return it
}
const words = () => screen.root.textContent ?? ''
const headings = () => Array.from(screen.root.querySelectorAll('.shelf-title')).map((it) => it.textContent)
const marks = () => Array.from(screen.root.querySelectorAll('.mark-badge')).map((it) => it.getAttribute('aria-label'))
const enter = () => act(async () => { focusFirst() })

describe('My List', () => {
  it('has the favourites by what they are, and an eye on the one that was seen', async () => {
    screen = await show(<MyListTab />, { library: library([{ channel: FILM, at: Date.now() }], [NEWS, FILM, SERIES, OTHER]) })
    await enter()
    expect(at()).toBe('Favourites')
    expect(headings()).toEqual(['Movies', 'Series', 'Live'])
    expect(marks()).toEqual(['Watched'])
    expect(words()).toContain('2019')
    expect(words()).toContain('The evening news')
  })

  it('has what was seen by month, and a heart on the one that is kept', async () => {
    const [today, before] = [Date.now(), day('2020-03-07T12:00:00')]
    screen = await show(<MyListTab />, { library: library([{ channel: FILM, at: today }, { channel: SERIES, at: before }], [FILM]) })
    await enter()
    await choose('Watched')
    expect(headings()).toEqual([monthLabel(today, today), 'March 2020'])
    expect(marks()).toEqual(['Favourite'])
    expect(words()).toContain('Today')
    expect(words()).toContain('7 March 2020')
    // A channel has no end, so nobody has seen one.
    expect(words()).not.toContain('Live')
  })

  it('is narrowed to a kind, which the other list knows nothing of', async () => {
    screen = await show(<MyListTab />, { library: library([{ channel: FILM, at: Date.now() }], [FILM, SERIES]) })
    await enter()
    await choose('Live')
    expect(words()).toContain('Tap the heart on any channel')
    await choose('Series')
    expect(headings()).toEqual(['Series'])
    await walkTo('Favourites')
    await choose('Watched')
    expect(headings()).toHaveLength(1)
    expect(words()).toContain('Night Ferry')
  })

  it('opens a title among the others of its row, and says what a favourite was opened from', async () => {
    screen = await show(<MyListTab />, { library: library([], [FILM, OTHER]) })
    await enter()
    await walkTo(OTHER.name)
    await keys('ok')
    expect(screen.navigation.open).toHaveBeenCalledWith([FILM, OTHER], 1, 'FAVOURITE')
  })

  it('says how something gets onto it', async () => {
    screen = await show(<MyListTab />, { library: library() })
    expect(words()).toContain('Tap the heart on anything')
    await enter()
    await choose('Watched')
    expect(words()).toContain('Finish something, or mark it as watched')
  })

  it('is as it was left when it is opened again, for the same person', async () => {
    const it = library([{ channel: FILM, at: Date.now() }])
    screen = await show(<MyListTab />, { library: it })
    await enter()
    await choose('Watched')
    await screen.close()
    screen = await show(<MyListTab />, { library: it })
    expect(words()).toContain('Night Ferry')
  })
})

describe('the eye', () => {
  const line = () => screen.root.querySelector('.action-line')?.textContent

  it('says what it is, then what it did, and turns Play into Watch again', async () => {
    vi.useFakeTimers()
    try {
      screen = await show(<FilmScreen channel={FILM} origin="ROW" />, { library: library() })
      await enter()
      expect([at(), line()]).toEqual(['Play', ''])
      await walkTo('Mark as watched')
      expect(line()).toBe('Mark as watched')
      await keys('ok')
      // Nothing in the fake library says that the mark has changed, and the line that says so draws the page again.
      expect(line()).toBe('Moved to Watched')
      expect(words()).toContain('Watched today')
      expect(words()).toContain('Watch again')
      await act(async () => { vi.advanceTimersByTime(6000) })
      expect(line()).toBe('Remove from Watched')
      await keys('ok')
      expect(line()).toBe('Removed from Watched')
      await walkTo('Like this')
      expect(line()).toBe('Like this')
    } finally {
      vi.useRealTimers()
    }
  })

  it('starts a series that was seen from its beginning', async () => {
    const episode = {
      id: 'e1', title: 'One', season: 1, number: 1, streamUrl: 'http://example.invalid/e1', imageUrl: null, durationSeconds: null,
    }
    const it = library([{ channel: SERIES, at: Date.now() }])
    it.playback.series = async () => ({
      title: 'Harbour', coverUrl: null, overview: null, releaseYear: null, seasons: [{ number: 1, name: '', episodes: [episode] }],
    } as never)
    it.history.resumePosition = () => 90_000
    it.history.entry = () => null as HistoryEntry | null
    screen = await show(<SeriesScreen channel={SERIES} origin="ROW" />, { library: it })
    expect(at()).toBe('Watch again')
    await keys('ok')
    expect(screen.navigation.push).toHaveBeenCalledWith({
      kind: 'playing', request: { channel: SERIES, episode, episodes: [episode], startAt: 0, origin: 'ROW' },
    })
  })
})
