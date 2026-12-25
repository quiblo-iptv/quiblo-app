/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, describe, expect, it, vi } from 'vitest'
import { PACKET } from '../../src/player/format'
import { codecsOfFile, measureTransport, readPiece } from '../../src/player/probe'

const { signal } = new AbortController()

/** A server that knows ranges, in front of [file]. */
function serves(file: Uint8Array, knowsRanges = true): string[] {
  const asked: string[] = []
  vi.stubGlobal('fetch', async (_url: string, init: { headers: Record<string, string> }) => {
    const range = init.headers.Range!
    asked.push(range)
    const [, from, to] = /bytes=(\d+)-(\d+)/.exec(range)!
    if (!knowsRanges) return new Response(file as BodyInit, { status: 200 })
    return new Response(file.slice(Number(from), Number(to) + 1), {
      status: 206, headers: { 'Content-Range': `bytes ${from}-${to}/${file.length}` },
    })
  })
  return asked
}

/** A second of film in each hundred packets, and a clock at the start of each. */
function recording(seconds: number, from = 0): Uint8Array {
  const file = new Uint8Array(PACKET * 100 * seconds)
  for (let packet = 0; packet < seconds * 100; packet++) {
    const at = packet * PACKET
    file[at] = 0x47
    file[at + 1] = 0x01
    file[at + 3] = 0x10
    if (packet % 100 !== 0) continue
    const base = (from + packet / 100) * 90_000
    file[at + 3] = 0x30
    file[at + 4] = 7
    file[at + 5] = 0x10
    file.set([Math.floor(base / 2 ** 25) & 255, Math.floor(base / 2 ** 17) & 255, Math.floor(base / 2 ** 9) & 255, Math.floor(base / 2) & 255, (base % 2) * 128], at + 6)
  }
  return file
}

afterEach(() => vi.unstubAllGlobals())

describe('a look at a file', () => {
  it('stops reading when it has enough, from a server that sends it all', async () => {
    serves(new Uint8Array(100_000), false)
    const piece = await readPiece('http://example.invalid/1', 0, 100, signal)
    expect([piece.bytes.length, piece.isPart, piece.size]).toEqual([100, false, null])
  })

  it('finds what an MP4 holds at its far end', async () => {
    const box = (name: string, size: number, body = '') => {
      const bytes = new Uint8Array(size)
      new DataView(bytes.buffer).setUint32(0, size)
      bytes.set(new TextEncoder().encode(name + body), 4)
      return bytes
    }
    const parts = [box('ftyp', 32, 'isom'), box('mdat', 400_000), box('moov', 200, 'stsd............avc1stsd............ac-3')]
    const file = new Uint8Array(400_232)
    let at = 0
    for (const part of parts) {
      file.set(part, at)
      at += part.length
    }
    serves(file)
    expect(await codecsOfFile('http://example.invalid/1.mp4', signal)).toEqual({ picture: 'avc1', sound: 'ac-3' })
  })
})

describe('a film in a transport stream', () => {
  it('is measured by its clock, and searched by it', async () => {
    const asked = serves(recording(300, 1000))
    const file = (await measureTransport('http://example.invalid/1.ts', signal))!
    expect(file.duration).toBe(299_000)
    const place = await file.find(200_000, signal)
    expect(place.position).toBeLessThanOrEqual(200_000)
    expect(place.position).toBeGreaterThan(190_000)
    expect(place.offset % PACKET).toBe(0)
    expect(asked.length).toBeLessThan(8)
  })

  it('cannot be, on a server that sends it all', async () => {
    serves(recording(60), false)
    expect(await measureTransport('http://example.invalid/1.ts', signal)).toBeNull()
  })
})
