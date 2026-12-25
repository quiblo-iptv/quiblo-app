/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { spawn } from 'node:child_process'
import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

/**
 * Something to play, drawn by ffmpeg once and kept in `web/.media`.
 *
 * Test cards with a running clock in the picture, so that a glance says whether a seek landed where it was asked
 * to, and a tone of its own for each language, so that ears can tell which one is on.
 */
const RECIPE = '3'

/** Live channels are a loop of this many segments. Forty seconds is a whole number of sound frames at 48 kHz. */
export const SEGMENT_SECONDS = 4
export const SEGMENTS = 10
export const LOOKS = ['card', 'bars', 'fractal', 'dolby', 'low']

const PICTURES = {
  card: 'testsrc=size=640x360:rate=25',
  bars: 'testsrc2=size=640x360:rate=25',
  fractal: 'mandelbrot=size=640x360:rate=25:maxiter=200',
}
const X264 = ['-c:v', 'libx264', '-preset', 'veryfast', '-profile:v', 'main', '-pix_fmt', 'yuv420p', '-bf', '2']
const AAC = ['-c:a', 'aac', '-ar', '48000', '-ac', '2', '-b:a', '96k']
const picture = (source, seconds) => ['-f', 'lavfi', '-t', String(seconds), '-i', source]
const tone = (hertz, seconds) =>
  ['-f', 'lavfi', '-t', String(seconds), '-i', `sine=frequency=${hertz}:sample_rate=48000:beep_factor=4`]

function live(look, source, hertz, sound = AAC, rate = '900k') {
  const seconds = SEGMENTS * SEGMENT_SECONDS
  return [
    ...picture(source, seconds), ...tone(hertz, seconds), ...X264, '-b:v', rate, '-g', '50', '-keyint_min', '50',
    '-sc_threshold', '0', ...sound, '-f', 'segment', '-segment_time', String(SEGMENT_SECONDS), '-segment_format', 'mpegts',
    '-segment_start_number', '0', `live-${look}-%d.ts`,
  ]
}

const hls = (name) => ['-f', 'hls', '-hls_time', '4', '-hls_playlist_type', 'vod', '-hls_segment_filename', `${name}-%d.ts`, `${name}.m3u8`]
const film = (seconds, source, hertz) =>
  [...picture(source, seconds), ...tone(hertz, seconds), ...X264, '-b:v', '500k', '-g', '120', ...AAC, '-shortest']

const STEPS = [
  { args: live('card', PICTURES.card, 440), makes: 'live-card-9.ts' },
  { args: live('bars', PICTURES.bars, 330), makes: 'live-bars-9.ts' },
  { args: live('fractal', PICTURES.fractal, 262), makes: 'live-fractal-9.ts' },
  { args: live('low', 'testsrc=size=320x180:rate=25', 440, AAC, '200k'), makes: 'live-low-9.ts' },
  { args: live('dolby', PICTURES.bars, 500, ['-c:a', 'ac3', '-b:a', '192k']), makes: 'live-dolby-9.ts' },
  { args: [...film(600, 'testsrc=size=640x360:rate=24', 392), '-movflags', '+faststart', 'film-long.mp4'], makes: 'film-long.mp4' },
  // The index at the far end, as half of all providers' files have it.
  { args: [...film(150, PICTURES.bars, 294), 'film-short.mp4'], makes: 'film-short.mp4' },
  { args: [...film(45, PICTURES.card, 350), '-movflags', '+faststart', 'episode.mp4'], makes: 'episode.mp4' },
  { args: [...film(120, PICTURES.card, 311), '-f', 'mpegts', 'film-transport.ts'], makes: 'film-transport.ts' },
  {
    args: [...picture(PICTURES.bars, 60), ...tone(415, 60), ...X264, '-b:v', '500k', '-c:a', 'ac3', '-b:a', '192k',
      '-movflags', '+faststart', 'film-dolby.mp4'],
    makes: 'film-dolby.mp4',
  },
  {
    args: [...picture(PICTURES.bars, 60), ...tone(370, 60), '-c:v', 'libx265', '-preset', 'ultrafast', '-tag:v', 'hvc1',
      '-pix_fmt', 'yuv420p', ...AAC, '-movflags', '+faststart', 'film-hevc.mp4'],
    makes: 'film-hevc.mp4',
  },
  {
    args: [...picture(PICTURES.card, 120), ...tone(440, 120), ...tone(660, 120), '-i', 'english.srt', '-map', '0:v',
      '-map', '1:a', '-map', '2:a', '-map', '3:s', ...X264, '-b:v', '500k', ...AAC, '-c:s', 'srt',
      '-metadata:s:a:0', 'language=eng', '-metadata:s:a:1', 'language=ara', '-metadata:s:s:0', 'language=eng', 'film-matroska.mkv'],
    makes: 'film-matroska.mkv',
  },
  { args: [...picture(PICTURES.card, 120), ...X264, '-b:v', '700k', '-g', '100', '-an', ...hls('hls-video')], makes: 'hls-video.m3u8' },
  { args: [...picture('testsrc=size=320x180:rate=25', 120), ...X264, '-b:v', '160k', '-g', '100', '-an', ...hls('hls-small')], makes: 'hls-small.m3u8' },
  { args: [...tone(440, 120), ...AAC, '-vn', ...hls('hls-english')], makes: 'hls-english.m3u8' },
  { args: [...tone(660, 120), ...AAC, '-vn', ...hls('hls-arabic')], makes: 'hls-arabic.m3u8' },
]

const clock = (seconds, mark) => {
  const two = (value) => String(value).padStart(2, '0')
  return `${two(Math.floor(seconds / 3600))}:${two(Math.floor(seconds / 60) % 60)}:${two(seconds % 60)}${mark}000`
}

/** One line every five seconds, each saying its own time: what is on screen can be checked against the clock. */
function lines(seconds, words, mark) {
  const result = []
  for (let at = 0; at < seconds; at += 5) {
    result.push(`${result.length + 1}\n${clock(at, mark)} --> ${clock(at + 4, mark)}\n${words} ${Math.floor(at / 60)}:${String(at % 60).padStart(2, '0')}\n`)
  }
  return result.join('\n')
}

export const subtitles = {
  'english.srt': () => Buffer.from(lines(600, 'The clock says', ',')),
  // As it is found in the wild: Arabic in Windows-1256, and nothing in the file that says so.
  'arabic.srt': () => windows1256(lines(600, 'الساعة الآن', ',')),
  'english.vtt': () => Buffer.from(`WEBVTT\n\n${lines(600, '<i>The clock</i> says', '.')}`),
  'arabic.vtt': () => Buffer.from(`WEBVTT\n\n${lines(600, 'الساعة الآن', '.')}`),
}

function windows1256(text) {
  const decoder = new TextDecoder('windows-1256')
  const bytes = new Map()
  for (let byte = 0; byte < 256; byte++) bytes.set(decoder.decode(Uint8Array.of(byte)), byte)
  return Buffer.from([...text].map((letter) => bytes.get(letter) ?? 0x3f))
}

function run(ffmpeg, args, folder) {
  return new Promise((resolve, reject) => {
    const child = spawn(ffmpeg, ['-hide_banner', '-loglevel', 'error', '-nostdin', '-y', ...args], { cwd: folder })
    let words = ''
    child.stderr.on('data', (chunk) => { words += chunk })
    child.on('error', reject)
    child.on('close', (code) => (code === 0 ? resolve() : reject(new Error(words.trim() || `ffmpeg ended with ${code}`))))
  })
}

/**
 * Resolves true when there is something to play, and false when there is no ffmpeg to make it with.
 *
 * Made in a folder of its own and moved when it is whole, so that an interrupted run is not taken for a finished one.
 */
export async function prepareMedia(folder, log) {
  const mark = join(folder, 'recipe')
  if (existsSync(mark) && readFileSync(mark, 'utf8') === RECIPE) return true
  const ffmpeg = process.env.FFMPEG || 'ffmpeg'
  const working = `${folder}-new`
  rmSync(working, { recursive: true, force: true })
  mkdirSync(working, { recursive: true })
  try {
    await run(ffmpeg, ['-version'], working)
  } catch {
    rmSync(working, { recursive: true, force: true })
    log('No ffmpeg on the PATH or in FFMPEG: everything answers but the streams.')
    return false
  }
  for (const [name, make] of Object.entries(subtitles)) writeFileSync(join(working, name), make())
  log('Drawing the test films, once. This takes a minute.')
  for (const step of STEPS) {
    try {
      await run(ffmpeg, step.args, working)
    } catch (error) {
      log(`  ${step.makes} was not made: ${error.message.split('\n')[0]}`)
    }
  }
  writeFileSync(join(working, 'recipe'), RECIPE)
  rmSync(folder, { recursive: true, force: true })
  renameSync(working, folder)
  log('The test films are ready.')
  return true
}

const PACKET = 188
const TICKS = 90000
const WRAP = 2 ** 33

/**
 * The loop played on as if it had no end: every clock in it moved forward by [seconds], and every packet counted
 * on from the one before. A player that saw the clock jump back each forty seconds would be testing something else.
 */
export function moved(chunk, seconds, counters) {
  const out = Buffer.from(chunk)
  const ticks = Math.round(seconds * TICKS)
  for (let at = 0; at + PACKET <= out.length; at += PACKET) {
    if (out[at] !== 0x47) continue
    const pid = ((out[at + 1] & 0x1f) << 8) | out[at + 2]
    const control = (out[at + 3] >> 4) & 3
    if (counters && control & 1) {
      const count = ((counters.get(pid) ?? -1) + 1) & 15
      counters.set(pid, count)
      out[at + 3] = (out[at + 3] & 0xf0) | count
    }
    let payload = at + 4
    if (control & 2) {
      const length = out[at + 4]
      if (length >= 7 && out[at + 5] & 0x10) moveProgramClock(out, at + 6, ticks)
      payload = at + 5 + length
    }
    const starts = out[at + 1] & 0x40
    if (!(control & 1) || !starts || payload + 14 > at + PACKET) continue
    if (out[payload] !== 0 || out[payload + 1] !== 0 || out[payload + 2] !== 1) continue
    const flags = out[payload + 7] >> 6
    if (flags & 2) moveStamp(out, payload + 9, ticks)
    if (flags === 3) moveStamp(out, payload + 14, ticks)
  }
  return out
}

function moveProgramClock(out, at, ticks) {
  const base = out[at] * 2 ** 25 + out[at + 1] * 2 ** 17 + out[at + 2] * 2 ** 9 + out[at + 3] * 2 + (out[at + 4] >> 7)
  const next = (base + ticks) % WRAP
  out[at] = Math.floor(next / 2 ** 25)
  out[at + 1] = Math.floor(next / 2 ** 17) & 0xff
  out[at + 2] = Math.floor(next / 2 ** 9) & 0xff
  out[at + 3] = Math.floor(next / 2) & 0xff
  out[at + 4] = (out[at + 4] & 0x7f) | ((next % 2) << 7)
}

function moveStamp(out, at, ticks) {
  const stamp = ((out[at] >> 1) & 7) * 2 ** 30 +
    (((out[at + 1] << 8) | out[at + 2]) >> 1) * 2 ** 15 + (((out[at + 3] << 8) | out[at + 4]) >> 1)
  const next = (stamp + ticks) % WRAP
  out[at] = (out[at] & 0xf1) | (Math.floor(next / 2 ** 30) << 1)
  const middle = Math.floor(next / 2 ** 15) & 0x7fff
  out[at + 1] = middle >> 7
  out[at + 2] = ((middle & 0x7f) << 1) | 1
  const low = next % 2 ** 15
  out[at + 3] = low >> 7
  out[at + 4] = ((low & 0x7f) << 1) | 1
}
