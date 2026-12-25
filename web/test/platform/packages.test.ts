/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readFileSync } from 'node:fs'
import { crc32, inflateRawSync } from 'node:zlib'
import { describe, expect, it } from 'vitest'
// @ts-expect-error A script of the packaging, which has no types.
import { zip } from '../../scripts/zip.mjs'

const read = (path: string) => readFileSync(new URL(`../../${path}`, import.meta.url), 'utf8')

/** The files of a zip, by the directory at its end, as a television reads it. */
function unzip(bytes: Buffer): Map<string, string> {
  const files = new Map<string, string>()
  const end = bytes.length - 22
  expect(bytes.readUInt32LE(end)).toBe(0x06054b50)
  let at = bytes.readUInt32LE(end + 16)
  for (let left = bytes.readUInt16LE(end + 10); left > 0; left--) {
    expect(bytes.readUInt32LE(at)).toBe(0x02014b50)
    const nameLength = bytes.readUInt16LE(at + 28)
    const name = bytes.toString('utf8', at + 46, at + 46 + nameLength)
    const body = bytes.readUInt32LE(at + 42)
    expect(bytes.readUInt32LE(body)).toBe(0x04034b50)
    const from = body + 30 + bytes.readUInt16LE(body + 26)
    const content = inflateRawSync(bytes.subarray(from, from + bytes.readUInt32LE(at + 20)))
    expect(crc32(content)).toBe(bytes.readUInt32LE(at + 16))
    files.set(name, content.toString('utf8'))
    at += 46 + nameLength
  }
  expect(at).toBe(end)
  return files
}

describe('the packages for the televisions', () => {
  it('packs files that come out as they went in', () => {
    const files = new Map([['index.html', '<p>قناة</p>'], ['fonts/اسم.ttf', 'x'.repeat(10_000)], ['empty', '']])
    const packed = zip(new Map([...files].map(([name, text]) => [name, Buffer.from(text)]))) as Buffer
    expect(unzip(packed)).toEqual(files)
    expect(packed.length).toBeLessThan(1_000)
  })

  it('tells an LG to hand Back over, and opens the page the build makes', () => {
    const info = JSON.parse(read('webos/appinfo.json')) as Record<string, unknown>
    expect(info).toMatchObject({ id: 'dev.quiblo.webos', type: 'web', main: 'index.html', disableBackHistoryAPI: true })
  })

  it('asks a Samsung for the network and for the keys, and for nothing else', () => {
    const asked = [...read('tizen/config.xml').matchAll(/<tizen:privilege name="([^"]+)"/g)].map((it) => it[1])
    expect(asked).toEqual(['http://tizen.org/privilege/internet', 'http://tizen.org/privilege/tv.inputdevice'])
  })

  it('leaves the version to the scripts, which look for exactly this', () => {
    expect(read('webos/appinfo.json')).toContain('"version": "0.0.0"')
    expect(read('tizen/config.xml')).toContain(' version="0.0.0"')
  })
})
