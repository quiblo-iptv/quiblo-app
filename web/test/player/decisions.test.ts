/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { afterLoadTimeout, failureOfStatus, faultOf, leavesAddress, nextRetry } from '../../src/player/decisions'
import { codecsIn, kindOfAddress, kindOfBytes, kindOfContentType } from '../../src/player/format'

describe('what an address is', () => {
  it.each([
    ['http://example.invalid/live/u/p/1.m3u8', true, 'playlist'],
    ['http://example.invalid/live/u/p/1.ts', true, 'transport'],
    ['http://example.invalid/u/p/1', true, 'transport'],
    ['http://example.invalid/movie/u/p/1.mp4', false, 'file'],
    ['http://example.invalid/movie/u/p/1.mkv?token=a.m3u8b', false, 'file'],
    ['http://example.invalid/movie/u/p/1.ts', false, 'transport'],
    ['http://example.invalid/play.php?file=index.m3u8', true, 'playlist'],
  ])('%s', (url, isLive, kind) => expect(kindOfAddress(url, isLive)).toBe(kind))

  it('is corrected by what is there', () => {
    expect(kindOfContentType('application/x-mpegURL; charset=utf-8')).toBe('playlist')
    expect(kindOfContentType('video/mp2t')).toBe('transport')
    expect(kindOfContentType('text/html')).toBeNull()
    expect(kindOfBytes(new TextEncoder().encode('#EXTM3U\n#EXTINF:4,\na.ts'))).toBe('playlist')
    expect(kindOfBytes(new TextEncoder().encode('<!doctype html>'))).toBeNull()
    const packets = new Uint8Array(188 * 5)
    for (let at = 0; at < packets.length; at += 188) packets[at] = 0x47
    expect(kindOfBytes(packets)).toBe('transport')
    expect(codecsIn(packets)).toEqual({ picture: null, sound: null })
  })
})

describe('what to do about a failure', () => {
  it('reads a status as Android does', () => {
    expect(failureOfStatus(404).error).toBe('gone')
    expect(failureOfStatus(401).error).toBe('rejected')
    expect(failureOfStatus(458).error).toBe('refused')
    expect(failureOfStatus(502).error).toBe('refused')
    expect(faultOf(failureOfStatus(458))).toEqual({ kind: 'http', httpStatus: 458, code: 'HTTP_458' })
  })

  it('waits two and four seconds before the first picture, and no longer than twelve in all', () => {
    expect(nextRetry('refused', false, 0, 100)).toEqual({ delay: 2000, attempt: 1 })
    expect(nextRetry('refused', false, 1, 2200)).toEqual({ delay: 4000, attempt: 2 })
    expect(nextRetry('refused', false, 2, 6300)).toBeNull()
    expect(nextRetry('timeout', false, 1, 11_000)).toBeNull()
    expect(nextRetry('unreachable', false, 0, 0)).toBeNull()
  })

  it('tries three times for one that had played', () => {
    expect([0, 1, 2, 3].map((it) => nextRetry('network', true, it, 0)?.delay ?? null)).toEqual([1500, 3000, 4500, null])
    expect(nextRetry('gone', true, 0, 0)).toBeNull()
    expect(nextRetry('format', true, 0, 0)).toBeNull()
  })

  it('takes the other address for what the first cannot be, and stays for what may pass', () => {
    expect(leavesAddress('gone')).toBe(true)
    expect(leavesAddress('format')).toBe(true)
    expect(leavesAddress('rejected')).toBe(false)
    expect(leavesAddress('refused')).toBe(false)
  })

  it('waits for a film that is arriving, and not for a channel', () => {
    const slow = { isLive: false, hasReceived: true, sinceLastByte: 500, elapsed: 12_000, reloadsSoFar: 0 }
    expect(afterLoadTimeout(slow)).toHaveProperty('wait')
    expect(afterLoadTimeout({ ...slow, sinceLastByte: 5_000 })).toBe('reload')
    expect(afterLoadTimeout({ ...slow, isLive: true })).toBe('give-up')
    expect(afterLoadTimeout({ ...slow, hasReceived: false })).toBe('give-up')
  })
})
