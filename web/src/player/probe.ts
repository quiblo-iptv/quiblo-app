/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { codecsIn, firstClock, lastClock, latin, PACKET } from './format'
import type { Codecs } from './format'

export interface Piece {
  readonly status: number
  readonly contentType: string | null
  readonly bytes: Uint8Array
  /** Of the whole file, or null when the server does not say. */
  readonly size: number | null
  /** False when the server answered with the beginning, whatever was asked for. */
  readonly isPart: boolean
}

/**
 * Up to [length] bytes of what is at [url], from [from].
 *
 * Never asked while something is playing from there: an account is often allowed one connection, and this is one.
 */
export async function readPiece(url: string, from: number, length: number, signal: AbortSignal): Promise<Piece> {
  const response = await fetch(url, { headers: { Range: `bytes=${from}-${from + length - 1}` }, signal })
  const parts: Uint8Array[] = []
  let total = 0
  const reader = response.body?.getReader()
  while (reader && total < length) {
    const { done, value } = await reader.read()
    if (done || !value) break
    parts.push(value)
    total += value.length
  }
  // A live stream has no end, and a server that does not know ranges sends all of a film.
  void reader?.cancel().catch(() => undefined)
  const bytes = new Uint8Array(total)
  let at = 0
  for (const part of parts) {
    bytes.set(part, at)
    at += part.length
  }
  const size = /\/(\d+)$/.exec(response.headers.get('Content-Range') ?? '')
  return {
    status: response.status, contentType: response.headers.get('Content-Type'), bytes: bytes.subarray(0, length),
    size: size ? Number(size[1]) : null, isPart: response.status === 206,
  }
}

const HEAD = 256 * 1024
const INDEX_LIMIT = 8 * 1024 * 1024
const MOST_BOXES = 12

/** What a film says it holds. An MP4 may keep that at its far end, and is walked box by box to find it. */
export async function codecsOfFile(url: string, signal: AbortSignal): Promise<Codecs> {
  const head = await readPiece(url, 0, HEAD, signal)
  const found = codecsIn(head.bytes)
  if (found.sound || found.picture || latin(head.bytes.subarray(4, 8)) !== 'ftyp') return found
  let at = 0
  for (let box = 0; box < MOST_BOXES; box++) {
    const { bytes, isPart } = await readPiece(url, at, 16, signal)
    if (!isPart || bytes.length < 16) break
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength)
    const short = view.getUint32(0)
    const size = short === 1 ? view.getUint32(8) * 2 ** 32 + view.getUint32(12) : short
    if (latin(bytes.subarray(4, 8)) === 'moov') {
      return codecsIn((await readPiece(url, at, Math.min(size, INDEX_LIMIT), signal)).bytes)
    }
    if (size < 8) break
    at += size
  }
  return found
}

export interface Place {
  /** In bytes, at the start of a packet. */
  readonly offset: number
  /** The moment of the film that is there, in milliseconds. */
  readonly position: number
}

export interface TransportFile {
  readonly duration: number
  /** Somewhere a little before [position]. */
  find(position: number, signal: AbortSignal): Promise<Place>
}

const CLOCK_WRAP = 2 ** 33 / 90
const SAMPLE = PACKET * 1400
const NEAR = 6_000
const MOST_STEPS = 5

/**
 * How long a film in a transport stream is, and where in it a moment lies.
 *
 * The format has no index and no length: a film in it is a recording of a broadcast. ExoPlayer reads the clock at
 * both ends and looks for a moment by halving, and so does this. Null when the server cannot give a part of a file,
 * and the film then plays from its start and cannot be moved through.
 */
export async function measureTransport(url: string, signal: AbortSignal): Promise<TransportFile | null> {
  const head = await readPiece(url, 0, SAMPLE, signal)
  const start = firstClock(head.bytes)
  const { size } = head
  if (start === null || size === null || !head.isPart || size < SAMPLE * 2) return null
  const tail = await readPiece(url, size - SAMPLE, SAMPLE, signal)
  const last = lastClock(tail.bytes)
  if (last === null || !tail.isPart) return null
  const since = (clock: number) => (clock >= start ? clock - start : clock - start + CLOCK_WRAP)
  const duration = since(last)
  if (duration < 1_000) return null

  return {
    duration,
    async find(position, stop) {
      let low: Place = { offset: 0, position: 0 }
      let high: Place = { offset: size, position: duration }
      for (let step = 0; step < MOST_STEPS && position - low.position > NEAR; step++) {
        const share = (position - NEAR / 3 - low.position) / Math.max(1, high.position - low.position)
        const guess = low.offset + (high.offset - low.offset) * Math.max(0, Math.min(0.98, share))
        const offset = Math.floor(guess / PACKET) * PACKET
        if (offset <= low.offset) break
        const clock = firstClock((await readPiece(url, offset, SAMPLE, stop)).bytes)
        if (clock === null) break
        const here = { offset, position: since(clock) }
        if (here.position <= position) low = here
        else high = here
      }
      return low
    },
  }
}
