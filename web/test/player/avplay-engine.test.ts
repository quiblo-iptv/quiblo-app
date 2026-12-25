// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Media } from '../../src/platform/platform'
import { AvplayEngine } from '../../src/player/avplay-engine'
import { answer, FakeAvPlay, film, live, settle, URL_BASE } from './fakes'

let host: HTMLElement
let av: FakeAvPlay
let engine: AvplayEngine
let fetched: ReturnType<typeof vi.fn>
let isHidden = false

const plays = (media: Media) => {
  engine.load(media)
  av.ready()
}
const hide = (on: boolean) => {
  isHidden = on
  document.dispatchEvent(new Event('visibilitychange'))
}
const since = (mark: number) => av.calls.slice(mark)

beforeEach(() => {
  vi.useFakeTimers()
  isHidden = false
  Object.defineProperty(document, 'hidden', { configurable: true, get: () => isHidden })
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: 1280 })
  host = document.body.appendChild(document.createElement('div'))
  host.getBoundingClientRect = () => ({ left: 0, top: 0, width: 1280, height: 720 }) as DOMRect
  av = new FakeAvPlay()
  fetched = vi.fn(async () => { throw new TypeError('no') })
  vi.stubGlobal('fetch', fetched)
  engine = new AvplayEngine(host, {}, av)
})
afterEach(() => {
  engine.destroy()
  host.remove()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('AVPlay', () => {
  it('is told things in the order it takes them', () => {
    engine.configure({ bufferMode: 'LOW', maxBitrate: 4_000_000 })
    engine.load(live())
    expect(engine.isBehind).toBe(true)
    expect(engine.state).toMatchObject({ status: 'opening', attempt: 0 })
    expect(host.querySelector('object')!.type).toBe('application/avplayer')
    expect(av.calls).toEqual([
      `open ${live().url}`, 'setStreamingProperty USER_AGENT IPTVSmartersPlayer',
      'setStreamingProperty ADAPTIVE_INFO BITRATES=0~4000000', 'setBufferingParam PLAYER_BUFFER_FOR_PLAY 1',
      'setBufferingParam PLAYER_BUFFER_FOR_RESUME 2', 'setDisplayRect 0 0 1920 1080',
      'setDisplayMethod PLAYER_DISPLAY_MODE_LETTER_BOX', 'setListener', 'prepareAsync',
    ])
    av.ready()
    expect(av.calls).toContain('play')
    expect(engine.state).toMatchObject({ status: 'ready', duration: 0, attempt: 0 })
  })

  it('goes to where a film was left before it plays', () => {
    plays(film({ startAt: 65_000 }))
    expect(av.calls).toContain('seekTo 65000')
    expect(av.calls).not.toContain('play')
    expect(engine.state).toMatchObject({ status: 'opening', position: 65_000, duration: 600_000 })
    av.sought()
    expect(av.calls).toContain('play')
    expect(engine.state.status).toBe('ready')
  })

  it('makes one seek at a time and ends at the last, saying where it goes at once', async () => {
    plays(film())
    const mark = av.calls.length
    engine.seek(10_000)
    engine.seek(20_000)
    engine.seek(30_000)
    expect(engine.state.position).toBe(30_000)
    await vi.advanceTimersByTimeAsync(1000)
    expect(engine.state.position).toBe(30_000)
    av.sought()
    av.sought()
    expect(since(mark).filter((it) => /seekTo/.test(it))).toEqual(['seekTo 10000', 'seekTo 30000'])
    await vi.advanceTimersByTimeAsync(1000)
    expect(engine.state.position).toBe(30_000)
  })

  it('stalls, comes back, and ends', () => {
    plays(film())
    av.listener.onbufferingstart()
    expect(engine.state).toMatchObject({ status: 'buffering', attempt: 0 })
    av.listener.onbufferingcomplete()
    expect(engine.state.status).toBe('ready')
    av.listener.onstreamcompleted()
    expect(engine.state).toMatchObject({ status: 'ended', position: 600_000 })
    engine.play()
    expect(engine.state).toMatchObject({ status: 'buffering', position: 0 })
    expect(av.calls.filter((it) => /^open/.test(it)).length).toBe(2)
  })

  it('counts its tries and is an error after the third', async () => {
    plays(live())
    for (const [attempt, delay] of [[1, 1500], [2, 3000], [3, 4500]] as const) {
      const { listener } = av
      listener.onerror('PLAYER_ERROR_CONNECTION_FAILED')
      listener.onerrormsg('PLAYER_ERROR_CONNECTION_FAILED', `could not open ${live().url}`)
      expect(engine.state).toMatchObject({ status: 'buffering', attempt })
      await vi.advanceTimersByTimeAsync(delay)
    }
    av.listener.onerror('PLAYER_ERROR_CONNECTION_FAILED')
    expect(engine.state).toMatchObject({
      status: 'error', fault: { kind: 'network', httpStatus: null, code: 'PLAYER_ERROR_CONNECTION_FAILED' },
    })
    expect(av.state).toBe('NONE')
  })

  it('takes the status from the set, and asks for it when the set does not say', async () => {
    engine.load(live())
    av.listener.onevent('PLAYER_MSG_HTTP_ERROR_CODE', '404')
    av.fail({ name: 'PLAYER_ERROR_CONNECTION_FAILED' })
    await settle()
    expect(engine.state).toMatchObject({ status: 'error', fault: { kind: 'http', httpStatus: 404 } })
    expect(fetched).not.toHaveBeenCalled()

    fetched.mockImplementation(async () => answer(410))
    engine.load(live({ alternatives: [`${URL_BASE}/live/1.ts`] }))
    av.fail({ name: 'PLAYER_ERROR_CONNECTION_FAILED' })
    await settle()
    expect(engine.state).toMatchObject({ status: 'opening', attempt: 0 })
    expect(av.calls).toContain(`open ${URL_BASE}/live/1.ts`)
  })

  it('has nothing to say of the one before', () => {
    engine.load(live())
    const { listener, ready } = av
    engine.load(live({ url: `${URL_BASE}/live/2.m3u8` }))
    const { state } = engine
    ready()
    listener.onerror('PLAYER_ERROR_CONNECTION_FAILED')
    listener.onstreamcompleted()
    expect(engine.state).toBe(state)
  })

  it('stops and closes, and puts up with being told to twice', () => {
    plays(film())
    engine.stop()
    expect(engine.state.status).toBe('idle')
    expect(av.calls.slice(-2)).toEqual(['stop', 'close'])
    engine.stop()
    engine.destroy()
    expect(host.children.length).toBe(0)
    expect(vi.getTimerCount()).toBe(0)
  })

  it('stretches, and does not cut', () => {
    plays(film())
    engine.setAspect('STRETCH')
    expect(av.calls[av.calls.length - 1]).toBe('setDisplayMethod PLAYER_DISPLAY_MODE_FULL_SCREEN')
    engine.setAspect('FILL')
    expect(av.calls[av.calls.length - 1]).toBe('setDisplayMethod PLAYER_DISPLAY_MODE_LETTER_BOX')
  })
})

describe('its tracks', () => {
  beforeEach(() => {
    av.tracks = [
      { index: 0, type: 'VIDEO', extra_info: '{"fourCC":"H264","Width":"1920","Height":"1080","Bit_rate":"4000000"}' },
      { index: 1, type: 'AUDIO', extra_info: '{"language":"eng","fourCC":"AACL"}' },
      { index: 2, type: 'AUDIO', extra_info: '{"language":"ara"}' },
      { index: 3, type: 'TEXT', extra_info: '{"track_lang":"ara"}' },
      { index: 4, type: 'TEXT', extra_info: 'not json' },
    ]
  })

  it('are read once it plays, whatever is written in them', async () => {
    plays(film())
    expect(engine.state).toMatchObject({
      audioTracks: [{ id: 'audio:1', label: 'eng', language: 'eng' }, { id: 'audio:2', label: 'ara', language: 'ara' }],
      audioTrack: 'audio:1',
      textTracks: [{ id: 'text:3', label: 'ara', language: 'ara' }, { id: 'text:4', label: '', language: null }],
      textTrack: null,
    })
    expect(av.calls).toContain('setSilentSubtitle true')
    await vi.advanceTimersByTimeAsync(1000)
    expect(engine.state.video).toMatchObject({ width: 1920, height: 1080, bitrate: 4_000_000, videoCodec: 'H264', audioCodec: 'AACL' })
  })

  it('are chosen while it plays, and a choice made while paused waits', () => {
    plays(film())
    engine.pause()
    const mark = av.calls.length
    engine.selectAudio('audio:2')
    expect(engine.state.audioTrack).toBe('audio:2')
    expect(since(mark)).toEqual([])
    engine.play()
    expect(since(mark)).toContain('setSelectTrack AUDIO 2')
  })

  it('say their words until their time is up, and only when chosen', async () => {
    plays(film())
    av.listener.onsubtitlechange('1000', 'Nobody asked')
    expect(engine.cues).toEqual([])
    engine.selectText('text:3')
    expect(av.calls).toContain('setSelectTrack TEXT 3')
    const told = vi.fn()
    engine.subscribe(told)
    av.listener.onsubtitlechange('1000', '<i>One</i><br>Two')
    expect(engine.cues).toEqual(['One', 'Two'])
    expect(told).toHaveBeenCalledTimes(1)
    await vi.advanceTimersByTimeAsync(1000)
    expect(engine.cues).toEqual([])
  })
})

describe('leaving the app', () => {
  it('gives the decoder back and takes a film up where it was, as it was', () => {
    plays(film())
    engine.seek(50_000)
    av.sought()
    engine.pause()
    const mark = av.calls.length
    hide(true)
    hide(false)
    expect(since(mark)).toEqual(['suspend', `restore ${film().url} 50000`, 'pause'])
  })

  it('opens it again where the set will not give it back', () => {
    plays(film())
    av.refuses = ['restore']
    hide(true)
    hide(false)
    expect(av.calls.filter((it) => /^open/.test(it)).length).toBe(2)
  })

  it('lets a channel go and joins it again now, unless the screen already has', () => {
    plays(live())
    hide(true)
    expect(av.state).toBe('NONE')
    hide(false)
    expect(av.calls.filter((it) => /^open/.test(it)).length).toBe(2)
    av.ready()
    hide(true)
    engine.stop()
    hide(false)
    expect(av.calls.filter((it) => /^open/.test(it)).length).toBe(2)
  })
})
