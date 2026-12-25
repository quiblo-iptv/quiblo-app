// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { EngineState, Media } from '../../src/platform/platform'
import { HtmlEngine } from '../../src/player/html-engine'
import type { HtmlEngineOptions } from '../../src/player/html-engine'
import { answer, begins, factsOf, fakeVideo, film, live, refusal, say, settle, URL_BASE, videoIn } from './fakes'

type Listener = (...facts: unknown[]) => void

const { players, FakeHls, transports, fakeMpegts } = vi.hoisted(() => {
  class FakeHls {
    static isSupported = () => true
    static DefaultConfig = { loader: class {} }
    static Events = {
      MANIFEST_PARSED: 'parsed', AUDIO_TRACKS_UPDATED: 'audio', AUDIO_TRACK_SWITCHED: 'switched',
      SUBTITLE_TRACKS_UPDATED: 'text', ERROR: 'error',
    }
    static ErrorTypes = { NETWORK_ERROR: 'networkError', MEDIA_ERROR: 'mediaError' }
    static ErrorDetails = {
      MANIFEST_PARSING_ERROR: 'manifestParsingError', MANIFEST_INCOMPATIBLE_CODECS_ERROR: 'manifestIncompatibleCodecsError',
      BUFFER_ADD_CODEC_ERROR: 'bufferAddCodecError', BUFFER_INCOMPATIBLE_CODECS_ERROR: 'bufferIncompatibleCodecsError',
    }
    listeners = new Map<string, Listener>()
    calls: string[] = []
    levels: { bitrate: number; frameRate?: number; videoCodec?: string }[] = []
    currentLevel = -1
    autoLevelCapping = -1
    audioTracks: { name: string; lang: string }[] = []
    audioTrack = -1
    subtitleTracks: { name: string; lang: string }[] = []
    subtitleTrack = -1
    subtitleDisplay = true
    constructor(readonly config: Record<string, any>) { players.push(this) }
    on(name: string, listener: Listener) { this.listeners.set(name, listener) }
    emit(name: string, data: unknown = {}) { this.listeners.get(name)?.(name, data) }
    loadSource(url: string) { this.calls.push(`load ${url}`) }
    attachMedia() { this.calls.push('attach') }
    recoverMediaError() { this.calls.push('recover') }
    swapAudioCodec() { this.calls.push('swap') }
    destroy() { this.calls.push('destroy') }
  }
  const players: FakeHls[] = []
  class FakeTransport {
    listeners = new Map<string, Listener>()
    calls: string[] = []
    mediaInfo = {}
    constructor(readonly source: { url: string; isLive: boolean }, readonly config: Record<string, any>) { transports.push(this) }
    on(name: string, listener: Listener) { this.listeners.set(name, listener) }
    emit(name: string, ...data: unknown[]) { this.listeners.get(name)?.(...data) }
    attachMediaElement() { this.calls.push('attach') }
    load() { this.calls.push('load') }
    unload() { this.calls.push('unload') }
    destroy() { this.calls.push('destroy') }
  }
  const transports: FakeTransport[] = []
  const fakeMpegts = {
    isSupported: () => true,
    createPlayer: (source: { url: string; isLive: boolean }, config: Record<string, any>) => new FakeTransport(source, config),
    LoggingControl: {},
    Events: { ERROR: 'error', LOADING_COMPLETE: 'complete', STATISTICS_INFO: 'statistics', MEDIA_INFO: 'info' },
    ErrorTypes: { NETWORK_ERROR: 'NetworkError', MEDIA_ERROR: 'MediaError' },
    ErrorDetails: { NETWORK_STATUS_CODE_INVALID: 'HttpStatusCodeInvalid', NETWORK_TIMEOUT: 'ConnectingTimeout', MEDIA_MSE_ERROR: 'MediaMSEError' },
  }
  return { players, FakeHls, transports, fakeMpegts }
})
vi.mock('hls.js', () => ({ default: FakeHls }))
vi.mock('mpegts.js', () => ({ default: fakeMpegts }))

const TS = `${URL_BASE}/live/1.ts`
const HLS = `${URL_BASE}/live/1.m3u8`

let host: HTMLElement
let engine: HtmlEngine
let states: EngineState[]
let fetched: ReturnType<typeof vi.fn>

function make(options: HtmlEngineOptions = {}): void {
  if (engine) engine.destroy()
  engine = new HtmlEngine(host, options)
  states = []
  engine.subscribe(() => states.push(engine.state))
}
const open = (media: Media) => {
  engine.load(media)
  return videoIn(host)
}
const lastHls = () => players[players.length - 1]!
const lastTransport = () => transports[transports.length - 1]!
const dies = (code: number, details = 'manifestLoadError') =>
  lastHls().emit('error', { fatal: true, type: 'networkError', details, response: { code } })

beforeEach(() => {
  vi.useFakeTimers()
  fakeVideo()
  players.length = 0
  transports.length = 0
  host = document.body.appendChild(document.createElement('div'))
  fetched = vi.fn(async () => answer(404))
  vi.stubGlobal('fetch', fetched)
  make()
})
afterEach(() => {
  engine.destroy()
  host.remove()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('which player gets it', () => {
  it('hls.js for a playlist, mpegts.js for a raw stream, the element for a file', () => {
    open(live())
    expect([players.length, transports.length]).toEqual([1, 0])
    open(live({ url: TS }))
    expect([players.length, transports.length]).toEqual([1, 1])
    expect(open(film()).src).toBe(`${URL_BASE}/movie/1.mp4`)
    expect([players.length, transports.length]).toEqual([1, 1])
  })

  it("on LG the set's own, told what it is, with hls.js only where it says it cannot", () => {
    HTMLMediaElement.prototype.canPlayType = (type) => (/mpegurl|mp4/.test(type) ? 'maybe' : '')
    make({ playsEverything: true })
    engine.configure({ bufferMode: 'BALANCED', maxBitrate: 4_000_000 })
    const source = open(live({ url: `${URL_BASE}/play.php?file=index.m3u8` })).querySelector('source')!
    expect(source.src).toBe(`${URL_BASE}/play.php?file=index.m3u8`)
    expect(source.type).toMatch(/^application\/vnd\.apple\.mpegurl;mediaOption=/)
    expect(JSON.parse(decodeURI(source.type.split('mediaOption=')[1]!))).toEqual({
      mediaTransportType: 'HLS', option: { adaptiveStreaming: { bps: { start: 4_000_000 } } },
    })
    expect(open(live({ url: TS })).src).toBe(TS)
    expect(open(film()).querySelector('source')!.type).toBe('video/mp4')
    expect([players.length, transports.length]).toEqual([0, 0])

    HTMLMediaElement.prototype.canPlayType = () => ''
    open(live())
    expect(players.length).toBe(1)
  })

  it('is put right by the answer, once', async () => {
    open(live())
    const hooks: (() => void)[] = []
    const request = {
      readyState: 2, status: 200, getResponseHeader: () => 'video/mp2t',
      addEventListener: (_name: string, action: () => void) => hooks.push(action),
    }
    lastHls().config.xhrSetup(request, HLS)
    hooks.forEach((it) => it())
    await vi.advanceTimersByTimeAsync(1)
    expect(lastHls().calls).toContain('destroy')
    expect(transports.map((it) => it.source.url)).toEqual([HLS])
  })

  it('looks at what it could not read, and says format when it is a page', async () => {
    fetched.mockImplementation(async () => answer(200, '#EXTM3U\n', { 'Content-Type': 'audio/x-mpegurl' }))
    open(live({ url: TS }))
    lastTransport().emit('error', 'MediaError', 'FormatUnsupported', {})
    await vi.advanceTimersByTimeAsync(10)
    expect(players.length).toBe(1)

    fetched.mockImplementation(async () => answer(200, '<!doctype html>', { 'Content-Type': 'text/html' }))
    open(live({ url: TS }))
    lastTransport().emit('error', 'MediaError', 'FormatUnsupported', {})
    await vi.advanceTimersByTimeAsync(10)
    expect(engine.state).toMatchObject({ status: 'error', fault: { kind: 'format', httpStatus: null } })
  })
})

describe('the picture', () => {
  it('is the only one in the host, clear behind, and changes shape without starting again', () => {
    const video = open(film())
    expect(video.style.backgroundColor).toBe('transparent')
    expect([video.style.width, video.style.height, video.style.objectFit]).toEqual(['100%', '100%', 'contain'])
    engine.setAspect('ZOOM')
    expect([video.style.objectFit, video.style.transform]).toEqual(['cover', 'scale(1.15)'])
    engine.setAspect('STRETCH')
    expect([video.style.objectFit, video.style.transform]).toEqual(['fill', ''])
    expect(videoIn(host)).toBe(video)
  })

  it('may be looked at only through the relay', () => {
    expect(open(film()).crossOrigin).toBeNull()
    make({ relay: (url) => `http://127.0.0.1:9/r?u=${encodeURIComponent(url)}` })
    const video = open(film())
    expect(video.crossOrigin).toBe('anonymous')
    expect(video.src).toBe(`http://127.0.0.1:9/r?u=${encodeURIComponent(film().url)}`)
  })
})

describe('loading, moving and stopping', () => {
  it('starts afresh at once, before anything has arrived', () => {
    begins(open(film({ startAt: 5000 })))
    engine.load(film({ url: `${URL_BASE}/movie/2.mp4`, startAt: 42_000 }))
    expect(engine.state).toMatchObject({
      status: 'opening', wantsToPlay: true, position: 42_000, duration: 0, audioTracks: [], fault: null, attempt: 0, video: null,
    })
    expect(engine.cues).toEqual([])
  })

  it('goes to where it was left as soon as it can, and says so meanwhile', () => {
    const video = open(film({ startAt: 65_000 }))
    expect(factsOf(video).currentTime).toBe(0)
    begins(video)
    expect(factsOf(video).currentTime).toBe(65)
    expect(engine.state).toMatchObject({ status: 'ready', position: 65_000, duration: 600_000 })
  })

  it('says where it is going at once, inside the film', () => {
    const video = open(film())
    begins(video)
    engine.seek(300_000)
    expect([engine.state.position, factsOf(video).currentTime]).toEqual([300_000, 300])
    engine.seek(9_000_000)
    expect(engine.state.position).toBe(600_000)
    engine.seek(-5)
    expect(engine.state.position).toBe(0)
  })

  it('remembers a seek made before there was anything to move', () => {
    const video = open(film({ startAt: 10_000 }))
    engine.seek(20_000)
    begins(video)
    expect(factsOf(video).currentTime).toBe(20)
  })

  it('has nothing to say of the one before', async () => {
    const first = open(live())
    const dead = lastHls()
    const second = open(film())
    states = []
    say(first, 'playing', 'error', 'ended')
    dead.emit('error', { fatal: true, type: 'networkError', details: 'fragLoadError', response: { code: 500 } })
    await settle()
    expect(states).toEqual([])
    expect(dead.calls).toContain('destroy')
    expect(videoIn(host)).toBe(second)
  })

  it('lets go of the decoder', () => {
    const video = open(film())
    begins(video)
    const { loads } = factsOf(video)
    engine.stop()
    expect(engine.state.status).toBe('idle')
    expect([video.getAttribute('src'), factsOf(video).loads, video.isConnected]).toEqual([null, loads + 1, false])
    expect(vi.getTimerCount()).toBe(0)
  })

  it('ends a film and plays it again from its start', () => {
    const video = open(film())
    begins(video)
    say(video, 'ended')
    expect(engine.state).toMatchObject({ status: 'ended', position: 600_000 })
    engine.play()
    expect(engine.state).toMatchObject({ status: 'buffering', position: 0 })
    expect(videoIn(host)).not.toBe(video)
  })

  it('waits for a press where the browser wants one', async () => {
    refusal.name = 'NotAllowedError'
    const video = open(film())
    factsOf(video).readyState = 4
    await settle()
    expect(engine.state).toMatchObject({ status: 'ready', wantsToPlay: false, fault: null })
    factsOf(video).refusal = null
    engine.play()
    expect(factsOf(video).paused).toBe(false)
  })
})

describe('a stream that is lost', () => {
  it('counts each try, stays buffering, and is an error after the third', async () => {
    begins(open(live()))
    for (const [attempt, delay] of [[1, 1500], [2, 3000], [3, 4500]] as const) {
      dies(500, 'fragLoadError')
      expect(engine.state).toMatchObject({ status: 'buffering', attempt, fault: null })
      await vi.advanceTimersByTimeAsync(delay)
    }
    dies(500, 'fragLoadError')
    expect(engine.state).toMatchObject({ status: 'error', fault: { kind: 'http', httpStatus: 500 } })
    expect(host.querySelector('video')).toBeNull()
  })

  it('starts the count over when it plays', async () => {
    begins(open(live()))
    dies(500, 'fragLoadError')
    await vi.advanceTimersByTimeAsync(1500)
    begins(videoIn(host))
    expect(engine.state).toMatchObject({ status: 'ready', attempt: 0 })
  })

  it('gives up on a channel that keeps closing after a moment (BUG-104)', async () => {
    open(live({ url: TS }))
    for (let time = 0; time < 4; time++) {
      begins(videoIn(host))
      expect(engine.state.status).toBe('ready')
      await vi.advanceTimersByTimeAsync(1000)
      say(videoIn(host), 'ended')
      await vi.advanceTimersByTimeAsync(4500)
    }
    expect(engine.state).toMatchObject({ status: 'error', fault: { code: 'ENDED' } })
  })

  it('does not start a paused film again when it comes back (BUG-101)', async () => {
    const video = open(film())
    begins(video)
    engine.pause()
    Object.assign(factsOf(video), { error: { code: 2 } })
    say(video, 'error')
    await vi.advanceTimersByTimeAsync(1500)
    begins(videoIn(host))
    expect([factsOf(videoIn(host)).paused, engine.state.wantsToPlay]).toEqual([true, false])
  })

  it('notices one that goes quiet without closing', async () => {
    const video = open(live({ url: TS }))
    begins(video)
    factsOf(video).readyState = 2
    say(video, 'waiting', 'timeupdate')
    expect(engine.state).toMatchObject({ status: 'buffering', attempt: 0 })
    await vi.advanceTimersByTimeAsync(15_500)
    expect(engine.state).toMatchObject({ status: 'buffering', attempt: 1 })
  })

  it('sets up a broken decoder again twice', () => {
    begins(open(live()))
    const breaks = () => lastHls().emit('error', { fatal: true, type: 'mediaError', details: 'bufferAppendError' })
    breaks()
    breaks()
    expect(lastHls().calls.filter((it) => /recover|swap/.test(it))).toEqual(['recover', 'swap', 'recover'])
    breaks()
    expect(engine.state).toMatchObject({ status: 'buffering', attempt: 1 })
  })
})

describe('a stream that never starts', () => {
  it('is not asked for again when it is not there', () => {
    open(live())
    dies(404)
    expect(engine.state).toMatchObject({ status: 'error', fault: { kind: 'http', httpStatus: 404 } })
  })

  it('takes the other address at once when the first is not there', () => {
    open(live({ alternatives: [TS] }))
    dies(404)
    expect(engine.state).toMatchObject({ status: 'opening', attempt: 0 })
    expect(transports[0]?.source.url).toBe(TS)
  })

  it('asks again after two and four seconds when it was refused', async () => {
    open(live())
    dies(458)
    expect(engine.state).toMatchObject({ status: 'buffering', attempt: 1 })
    await vi.advanceTimersByTimeAsync(2000)
    dies(458)
    expect(engine.state).toMatchObject({ status: 'buffering', attempt: 2 })
    await vi.advanceTimersByTimeAsync(4000)
    expect(players.length).toBe(3)
    dies(458)
    expect(engine.state).toMatchObject({ status: 'error', fault: { httpStatus: 458 } })
  })

  it('is given twelve seconds, shared between its addresses', async () => {
    open(live({ alternatives: [TS] }))
    await vi.advanceTimersByTimeAsync(5900)
    expect(transports.length).toBe(0)
    await vi.advanceTimersByTimeAsync(200)
    expect(transports.length).toBe(1)
    await vi.advanceTimersByTimeAsync(6000)
    expect(engine.state).toMatchObject({ status: 'error', fault: { kind: 'network', code: 'NO_ANSWER' } })
    expect(vi.getTimerCount()).toBe(1)
  })
})

describe('a paused channel', () => {
  it('lets go of its connection after a while, and comes back to now', async () => {
    begins(open(live({ url: TS })))
    engine.pause()
    await vi.advanceTimersByTimeAsync(29_000)
    expect(lastTransport().calls).not.toContain('unload')
    await vi.advanceTimersByTimeAsync(2000)
    expect(lastTransport().calls).toContain('unload')
    expect(engine.state).toMatchObject({ status: 'ready', wantsToPlay: false })
    engine.play()
    expect(transports.length).toBe(2)
  })
})

describe('tracks and words', () => {
  const twoTracks = () => {
    const hls = lastHls()
    hls.audioTracks = [{ name: 'English', lang: 'en' }, { name: 'العربية', lang: 'ar' }]
    hls.audioTrack = 0
    hls.subtitleTracks = [{ name: 'English', lang: 'en' }]
    hls.emit('audio')
    hls.emit('text')
  }

  it('lists the ones in the stream, and keeps the choice through a reconnection', async () => {
    begins(open(live()))
    twoTracks()
    expect(engine.state.audioTracks).toEqual([
      { id: 'audio:0', label: 'English', language: 'en' }, { id: 'audio:1', label: 'العربية', language: 'ar' },
    ])
    engine.selectAudio('audio:1')
    engine.selectText('text:0')
    expect([lastHls().audioTrack, lastHls().subtitleTrack]).toEqual([1, 0])
    dies(500, 'fragLoadError')
    await vi.advanceTimersByTimeAsync(1500)
    twoTracks()
    expect([lastHls().audioTrack, lastHls().subtitleTrack]).toEqual([1, 0])
    expect(engine.state).toMatchObject({ audioTrack: 'audio:1', textTrack: 'text:0' })
  })

  const file = { url: `${URL_BASE}/words.srt`, label: 'English', language: 'en' }

  it('shows a file in step with the film, and tells of each change', async () => {
    fetched.mockImplementation(async () => answer(200, '1\n00:00:10,000 --> 00:00:12,000\nHello\n'))
    const video = open(film({ subtitles: [file] }))
    begins(video)
    expect(engine.state.textTracks).toEqual([{ id: 'file:0', label: 'English', language: 'en' }])
    engine.selectText('file:0')
    await settle()
    expect(engine.cues).toEqual([])
    factsOf(video).currentTime = 11
    states = []
    await vi.advanceTimersByTimeAsync(250)
    expect(engine.cues).toEqual(['Hello'])
    expect(states.length).toBeGreaterThan(0)
    engine.selectText(null)
    expect(engine.cues).toEqual([])
  })

  it('plays on without a file that is not there (BUG-045)', async () => {
    begins(open(film({ subtitles: [file] })))
    engine.selectText('file:0')
    await settle()
    expect(engine.state).toMatchObject({ status: 'ready', textTrack: null, fault: null })
  })
})

describe('the settings', () => {
  it('holds the quality down, now and for the next', () => {
    open(live())
    const hls = lastHls()
    hls.levels = [{ bitrate: 300_000 }, { bitrate: 900_000 }, { bitrate: 4_000_000 }]
    hls.emit('parsed')
    expect(hls.autoLevelCapping).toBe(-1)
    engine.configure({ bufferMode: 'HIGH', maxBitrate: 1_000_000 })
    expect(hls.autoLevelCapping).toBe(1)
    engine.configure({ bufferMode: 'HIGH', maxBitrate: 100_000 })
    expect(hls.autoLevelCapping).toBe(0)
    open(live())
    expect(lastHls().config.maxBufferLength).toBe(30)
  })
})
