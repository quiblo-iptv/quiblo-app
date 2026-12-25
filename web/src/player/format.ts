/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * What a stream is, before and after anything of it has arrived.
 *
 * `playlist` is HLS, `transport` a raw MPEG transport stream, and `file` whatever has a beginning and an end.
 */
export type StreamKind = 'playlist' | 'transport' | 'file'

/**
 * What an address says it is. HLS when it says so anywhere, and not only at the end of its path (`BUG-044`,
 * `hlsMimeTypeFor` in `PlaybackDecisions.kt`).
 *
 * An address that says nothing is a transport stream when it is a channel, as every panel has it, and a file when
 * it is a film.
 */
export function kindOfAddress(url: string, isLive: boolean): StreamKind {
  const lower = url.toLowerCase()
  const [path = '', query = ''] = (lower.split('#')[0] ?? '').split('?')
  if (/\.m3u8$/.test(path) || /(^|[&=.])m3u8($|&)/.test(query)) return 'playlist'
  const name = path.slice(path.lastIndexOf('/') + 1)
  const extension = name.indexOf('.') < 0 ? '' : name.slice(name.lastIndexOf('.') + 1)
  if (extension === 'ts' || extension === 'm2ts' || extension === 'mts') return 'transport'
  if (FILE_EXTENSIONS.indexOf(extension) >= 0) return 'file'
  return isLive ? 'transport' : 'file'
}

const FILE_EXTENSIONS = ['mp4', 'm4v', 'm4a', 'mkv', 'webm', 'mov', 'avi', 'flv', 'mp3', 'aac', 'ac3', 'ogg', 'wav']

/** What the server calls it, or null when that settles nothing: panels say `octet-stream` of anything. */
export function kindOfContentType(type: string | null): StreamKind | null {
  const name = (type ?? '').split(';')[0]?.trim().toLowerCase() ?? ''
  if (/mpegurl$/.test(name)) return 'playlist'
  if (/^video\/(mp2t|mp2ts|vnd\.dlna\.mpeg-tts)$/.test(name)) return 'transport'
  if (/^video\/(mp4|webm|x-matroska|quicktime|x-msvideo|x-flv)$/.test(name)) return 'file'
  return null
}

export const PACKET = 188
const SYNC = 0x47

/** What the first bytes of it are, which no server can be wrong about. */
export function kindOfBytes(bytes: Uint8Array): StreamKind | null {
  const head = latin(bytes.subarray(0, 64)).replace(/^\u00ef\u00bb\u00bf/, '').replace(/^\s+/, '')
  if (head.indexOf('#EXTM3U') === 0) return 'playlist'
  if (transportStart(bytes) >= 0) return 'transport'
  if (['ftyp', 'moov', 'mdat', 'free', 'skip', 'wide'].indexOf(latin(bytes.subarray(4, 8))) >= 0) return 'file'
  if (bytes[0] === 0x1a && bytes[1] === 0x45 && bytes[2] === 0xdf && bytes[3] === 0xa3) return 'file'
  if (/^(RIFF|FLV|OggS|ID3)/.test(head)) return 'file'
  return null
}

/** Where the first packet begins, or -1: a stream joined in the middle need not start with one. */
export function transportStart(bytes: Uint8Array): number {
  for (let at = 0; at < PACKET && at + 2 * PACKET < bytes.length; at++) {
    if (bytes[at] === SYNC && bytes[at + PACKET] === SYNC && bytes[at + 2 * PACKET] === SYNC) return at
  }
  return -1
}

export function latin(bytes: Uint8Array): string {
  let text = ''
  for (let at = 0; at < bytes.length; at += 4096) {
    text += String.fromCharCode.apply(null, Array.from(bytes.subarray(at, at + 4096)))
  }
  return text
}

export interface Codecs {
  readonly picture: string | null
  readonly sound: string | null
}

/**
 * What a file or a stream says it holds, whether or not this engine can play it.
 *
 * A web view that has no Dolby plays the picture and says nothing, and one that has no HEVC plays the sound. Only
 * the container tells such a film from a silent one.
 */
export function codecsIn(bytes: Uint8Array): Codecs {
  const start = transportStart(bytes)
  if (start >= 0) return codecsOfTransport(bytes, start)
  const text = latin(bytes)
  let picture: string | null = null
  let sound: string | null = null
  // Matroska writes them out in words, and an MP4 as the four letters at the head of each table of samples.
  for (const [id] of matches(text, /[AV]_[A-Z0-9]+(?:\/[A-Z0-9_]+)*/g)) {
    if (id.charAt(0) === 'V') picture = picture ?? id
    else sound = sound ?? id
  }
  for (const [, id = ''] of matches(text, /stsd[\s\S]{12}([\s\S]{4})/g)) {
    if (PICTURES.indexOf(id) >= 0) picture = picture ?? id
    else if (SOUNDS.indexOf(id) >= 0) sound = sound ?? id
  }
  return { picture, sound }
}

const PICTURES = ['avc1', 'avc3', 'hvc1', 'hev1', 'dvh1', 'dvhe', 'av01', 'vp08', 'vp09', 'mp4v']
const SOUNDS = [
  'mp4a', 'ac-3', 'ec-3', 'ac-4', 'dtsc', 'dtse', 'dtsh', 'dtsl', 'dtsx', 'mlpa', 'Opus', 'fLaC', 'alac', 'lpcm', 'sowt', 'twos',
]

function matches(text: string, pattern: RegExp): RegExpExecArray[] {
  const found: RegExpExecArray[] = []
  for (let match = pattern.exec(text); match; match = pattern.exec(text)) found.push(match)
  return found
}

const PICTURE_TYPES: Readonly<Record<number, string>> = { 0x01: 'mpeg1', 0x02: 'mpeg2', 0x10: 'mpeg4', 0x1b: 'avc', 0x24: 'hevc' }
const SOUND_TYPES: Readonly<Record<number, string>> = {
  0x03: 'mp2', 0x04: 'mp2', 0x0f: 'aac', 0x11: 'aac', 0x81: 'ac-3', 0x82: 'dts', 0x85: 'dts', 0x87: 'ec-3',
}
/** For a private stream (type 6), which is how Europe carries Dolby: the descriptor says. */
const SOUND_DESCRIPTORS: Readonly<Record<number, string>> = { 0x6a: 'ac-3', 0x7a: 'ec-3', 0x7b: 'dts', 0x7c: 'aac' }

function codecsOfTransport(bytes: Uint8Array, start: number): Codecs {
  let mapId = -1
  for (let at = start; at + PACKET <= bytes.length; at += PACKET) {
    if (bytes[at] !== SYNC) continue
    const flags = byte(bytes, at + 1)
    const id = ((flags & 0x1f) << 8) | byte(bytes, at + 2)
    const beginsHere = (flags & 0x40) !== 0
    if (!beginsHere || (id !== 0 && id !== mapId)) continue
    const adaptation = (byte(bytes, at + 3) >> 4) & 3
    let table = at + 4 + (adaptation & 2 ? 1 + byte(bytes, at + 4) : 0)
    table += 1 + byte(bytes, table)
    if (id === 0) {
      mapId = ((byte(bytes, table + 10) & 0x1f) << 8) | byte(bytes, table + 11)
      continue
    }
    const end = Math.min(at + PACKET, table + 3 + (((byte(bytes, table + 1) & 0x0f) << 8) | byte(bytes, table + 2)) - 4)
    let entry = table + 12 + (((byte(bytes, table + 10) & 0x0f) << 8) | byte(bytes, table + 11))
    let picture: string | null = null
    let sound: string | null = null
    while (entry + 5 <= end) {
      const type = byte(bytes, entry)
      const length = ((byte(bytes, entry + 3) & 0x0f) << 8) | byte(bytes, entry + 4)
      picture = picture ?? PICTURE_TYPES[type] ?? null
      sound = sound ?? SOUND_TYPES[type] ?? null
      for (let tag = entry + 5; type === 6 && tag < entry + 5 + length; tag += 2 + byte(bytes, tag + 1)) {
        sound = sound ?? SOUND_DESCRIPTORS[byte(bytes, tag)] ?? null
      }
      entry += 5 + length
    }
    return { picture, sound }
  }
  return { picture: null, sound: null }
}

const byte = (bytes: Uint8Array, at: number): number => bytes[at] ?? 0

/** The clock of the first packet that carries one, in milliseconds, or null. */
export function firstClock(bytes: Uint8Array): number | null {
  const start = transportStart(bytes)
  if (start < 0) return null
  for (let at = start; at + PACKET <= bytes.length; at += PACKET) {
    const clock = clockIn(bytes, at)
    if (clock !== null) return clock
  }
  return null
}

/** The clock of the last packet that carries one. */
export function lastClock(bytes: Uint8Array): number | null {
  const start = transportStart(bytes)
  if (start < 0) return null
  for (let at = start + (Math.floor((bytes.length - start) / PACKET) - 1) * PACKET; at >= start; at -= PACKET) {
    const clock = clockIn(bytes, at)
    if (clock !== null) return clock
  }
  return null
}

function clockIn(bytes: Uint8Array, at: number): number | null {
  const hasClock = bytes[at] === SYNC && (byte(bytes, at + 3) & 0x20) !== 0 &&
    byte(bytes, at + 4) >= 7 && (byte(bytes, at + 5) & 0x10) !== 0
  if (!hasClock) return null
  const base = byte(bytes, at + 6) * 2 ** 25 + byte(bytes, at + 7) * 2 ** 17 + byte(bytes, at + 8) * 2 ** 9 +
    byte(bytes, at + 9) * 2 + (byte(bytes, at + 10) >> 7)
  return base / 90
}
