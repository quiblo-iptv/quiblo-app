/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { stableKey } from '../../src/core/listing'
import { loadPlaylist, parsePlaylist } from '../../src/core/m3u'
import { UNGROUPED } from '../../src/core/model'
import { RequestError, server } from './server'

/** Ported from `M3uParserTest.kt` and `M3uSourceTest.kt`, over the same playlists. */
const fixtures = join(import.meta.dirname, '../../../source/m3u/src/test/resources/fixtures')
const fixture = (name: string) => parsePlaylist(readFileSync(join(fixtures, name), 'utf8'))

describe('a playlist', () => {
  it('is read with its attributes', async () => {
    const { listings, skipped, hadHeader } = await fixture('valid-basic.m3u')
    expect([listings.length, skipped, hadHeader]).toEqual([3, 0, true])
    expect(listings[0]).toMatchObject({
      name: 'Alpha One', tvgId: 'alpha.1', logoUrl: 'http://logos.example.invalid/alpha.png', group: 'News',
      streamUrl: 'http://stream.example.invalid/live/alpha1.m3u8',
    })
    expect(new Set(listings.map((it) => it.group))).toEqual(new Set(['News', 'Sports']))
  })

  it.each([
    ['bom-prefixed.m3u', ['BOM Channel'], 0],
    ['unescaped-commas.m3u', ['History, Science, and More', 'Wait, What?, The Sequel'], 0],
    ['mixed-garbage.m3u', ['Good One', 'Good Two', 'Bad Duration Still Usable'], 2],
  ])('survives %s (AC-PL-04)', async (name, names, skipped) => {
    const playlist = await fixture(name)
    expect(playlist.listings.map((it) => it.name)).toEqual(names)
    expect(playlist.skipped).toBe(skipped)
  })

  it('keeps no carriage return', async () => {
    const { listings } = await fixture('crlf-line-endings.m3u')
    expect(listings).toHaveLength(2)
    expect(listings.some((it) => /\r/.test(it.streamUrl + it.name))).toBe(false)
  })

  it('needs no header and no last line', async () => {
    expect(await fixture('missing-header.m3u')).toMatchObject({ hadHeader: false, listings: { length: 2 } })
    expect(await fixture('truncated-final-line.m3u')).toMatchObject({ skipped: 1, listings: { length: 1 } })
  })

  it('has nothing in it when it is a page or empty', async () => {
    for (const name of ['html-login-page.html', 'empty.m3u', 'header-only.m3u']) {
      expect((await fixture(name)).listings, name).toHaveLength(0)
    }
  })

  it('never throws', async () => {
    for (const name of readdirSync(fixtures)) await expect(fixture(name), name).resolves.toBeDefined()
  })

  it('takes a category from the attribute, then from the line above, then from nowhere (AC-PL-06)', async () => {
    expect((await fixture('extgrp-directive.m3u')).listings.slice(0, 2).map((it) => it.group)).toEqual(['Kids', 'Attribute Wins'])
    expect((await fixture('no-group-title.m3u')).listings.map((it) => it.group)).toEqual([UNGROUPED, UNGROUPED])
  })

  it('may be written in any style', async () => {
    const { listings } = await fixture('attribute-edge-cases.m3u')
    expect(listings.map((it) => [it.tvgId, it.group])).toEqual([
      ['pad.1', 'Spaced Out'], ['single.1', 'Single Quotes'], ['dash-and.dot.2', 'Odd/Chars & Symbols'],
    ])
    expect(listings[0]?.logoUrl).toBeNull()
  })

  it('names a channel by its guide id, and by its address without one (AC-FAV-03)', async () => {
    const [first] = (await fixture('valid-basic.m3u')).listings
    const second = (await fixture('no-group-title.m3u')).listings[1]
    expect(first && stableKey(first)).toBe('alpha.1')
    expect(second && stableKey(second)).toBe('http://stream.example.invalid/live/ung2.m3u8')
  })

  it('may be long (AC-PL-05)', async () => {
    const entry = (i: number) =>
      `#EXTINF:-1 tvg-id="ch.${i}" group-title="Group ${i % 50}",Channel ${i}\nhttp://stream.example.invalid/live/${i}.m3u8\n`
    const { listings, skipped } = await parsePlaylist(`#EXTM3U\n${Array.from({ length: 20_000 }, (_, i) => entry(i)).join('')}`)
    expect([listings.length, skipped]).toEqual([20_000, 0])
    expect(listings[19_999]).toMatchObject({ name: 'Channel 19999', group: 'Group 49' })
  })
})

describe('asking for a playlist', () => {
  const load = (reply: Parameters<typeof server>[0]) =>
    loadPlaylist(server(reply).request, 'http://list.example.invalid/tv.m3u')

  it.each([
    ['a page', '<!DOCTYPE html><html><body>login</body></html>', 'not-a-playlist'],
    ['nothing in it', '#EXTM3U\n', 'empty'],
    ['no such file', 404, 'not-found'],
    ['no answer', new RequestError('timeout'), 'timeout'],
    ['no connection', new RequestError('offline'), 'offline'],
  ])('says so when there is %s', async (_, reply, failure) => {
    expect(await load(() => reply)).toEqual({ ok: false, failure })
  })

  it('brings its channels', async () => {
    const answer = await load(() => '#EXTM3U\n#EXTINF:-1,One\nhttp://stream.example.invalid/1.ts\n')
    expect(answer).toMatchObject({ ok: true, value: { listings: [{ name: 'One', kind: 'LIVE' }] } })
  })
})
