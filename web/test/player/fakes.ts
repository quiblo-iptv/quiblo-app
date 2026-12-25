/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { vi } from 'vitest'
import type { Media } from '../../src/platform/platform'
import type { AvListener, AvPlay, AvTrack } from '../../src/player/avplay-engine'

export const URL_BASE = 'http://example.invalid:8080'

export const film = (change: Partial<Media> = {}): Media => ({
  url: `${URL_BASE}/movie/1.mp4`, alternatives: [], isLive: false, startAt: 0, subtitles: [], title: 'A film', ...change,
})
export const live = (change: Partial<Media> = {}): Media => film({ url: `${URL_BASE}/live/1.m3u8`, isLive: true, ...change })

// --- The element -----------------------------------------------------------------------------------------------

interface Faked {
  paused: boolean
  ended: boolean
  readyState: number
  currentTime: number
  duration: number
  error: { code: number } | null
  loads: number
  /** Seconds in hand, from zero. */
  buffered: number
  refusal: string | null
}

const facts = new WeakMap<HTMLMediaElement, Faked>()

export function factsOf(video: HTMLMediaElement): Faked {
  const known = facts.get(video)
  if (known) return known
  const fresh: Faked = {
    paused: true, ended: false, readyState: 0, currentTime: 0, duration: NaN, error: null, loads: 0, buffered: 0,
    refusal: refusal.name,
  }
  facts.set(video, fresh)
  return fresh
}

/** Set to a name to have every `play()` refused with it. */
export const refusal: { name: string | null } = { name: null }

/** jsdom has the element and none of what it does. */
export function fakeVideo(): void {
  refusal.name = null
  const media = HTMLMediaElement.prototype
  const read = (name: keyof Faked) => ({
    configurable: true,
    get(this: HTMLMediaElement) { return factsOf(this)[name] },
    set(this: HTMLMediaElement, value: never) { (factsOf(this) as unknown as Record<string, unknown>)[name] = value },
  })
  for (const name of ['paused', 'ended', 'readyState', 'currentTime', 'duration', 'error'] as const) {
    Object.defineProperty(media, name, read(name))
  }
  Object.defineProperty(media, 'buffered', {
    configurable: true,
    get(this: HTMLMediaElement) {
      const { buffered } = factsOf(this)
      return { length: buffered > 0 ? 1 : 0, start: () => 0, end: () => buffered }
    },
  })
  media.canPlayType = () => ''
  media.load = function () { factsOf(this).loads++ }
  media.pause = function () {
    const it = factsOf(this)
    if (it.paused) return
    it.paused = true
    this.dispatchEvent(new Event('pause'))
  }
  media.play = function () {
    const it = factsOf(this)
    if (it.refusal) return Promise.reject(Object.assign(new Error('no'), { name: it.refusal }))
    it.paused = false
    return Promise.resolve()
  }
}

export const videoIn = (host: HTMLElement): HTMLVideoElement => {
  const all = host.querySelectorAll('video')
  if (all.length !== 1) throw new Error(`${all.length} videos`)
  return all[0] as HTMLVideoElement
}

export const say = (video: HTMLVideoElement, ...names: string[]): void =>
  names.forEach((name) => video.dispatchEvent(new Event(name)))

/** The element has the beginning of it, and moves. */
export function begins(video: HTMLVideoElement, seconds = 600): void {
  Object.assign(factsOf(video), { readyState: 4, duration: seconds, buffered: 30 })
  say(video, 'loadedmetadata', 'progress', 'playing')
}

// --- Answers --------------------------------------------------------------------------------------------------

export function answer(status: number, body: string | Uint8Array = '', headers: Record<string, string> = {}): Response {
  return new Response(body as BodyInit, { status, headers })
}

export const settle = async (): Promise<void> => { await vi.advanceTimersByTimeAsync(0) }

// --- Samsung's player -----------------------------------------------------------------------------------------

export class FakeAvPlay implements AvPlay {
  readonly calls: string[] = []
  state: ReturnType<AvPlay['getState']> = 'NONE'
  listener!: AvListener
  time = 0
  duration = 600_000
  tracks: AvTrack[] = []
  ready: () => void = () => {}
  fail: (error: unknown) => void = () => {}
  sought: () => void = () => {}
  /** The names of calls that throw, as they do in the wrong state. */
  refuses: string[] = []

  private note(name: string, ...facts: unknown[]): void {
    if (this.refuses.includes(name)) throw Object.assign(new Error('no'), { name: 'InvalidStateError' })
    this.calls.push([name, ...facts].join(' '))
  }

  private only(name: string, ...states: string[]): void {
    if (!states.includes(this.state)) throw Object.assign(new Error(`${name} in ${this.state}`), { name: 'InvalidStateError' })
  }

  open(url: string): void { this.only('open', 'NONE'); this.note('open', url); this.state = 'IDLE' }
  close(): void { this.note('close'); this.state = 'NONE' }
  prepareAsync(onReady: () => void, onError: (error: unknown) => void): void {
    this.only('prepareAsync', 'IDLE')
    this.note('prepareAsync')
    this.ready = () => { this.state = 'READY'; onReady() }
    this.fail = onError
  }
  play(): void { this.only('play', 'READY', 'PAUSED', 'PLAYING'); this.note('play'); this.state = 'PLAYING' }
  pause(): void { this.only('pause', 'PLAYING', 'PAUSED'); this.note('pause'); this.state = 'PAUSED' }
  stop(): void { this.only('stop', 'READY', 'PLAYING', 'PAUSED'); this.note('stop'); this.state = 'IDLE' }
  seekTo(position: number, onDone: () => void): void {
    this.note('seekTo', position)
    this.sought = () => { this.time = position; onDone() }
  }
  suspend(): void { this.note('suspend') }
  restore(url: string, position: number): void { this.note('restore', url, position); this.state = 'PAUSED' }
  getState(): ReturnType<AvPlay['getState']> { return this.state }
  getDuration(): number { return this.duration }
  getCurrentTime(): number { return this.time }
  getTotalTrackInfo(): readonly AvTrack[] { this.only('getTotalTrackInfo', 'PLAYING'); return this.tracks }
  getCurrentStreamInfo(): readonly AvTrack[] { return this.tracks.filter((it) => it.index < 2) }
  setSelectTrack(type: string, index: number): void { this.only('setSelectTrack', 'PLAYING', 'PAUSED'); this.note('setSelectTrack', type, index) }
  setSilentSubtitle(isSilent: boolean): void { this.note('setSilentSubtitle', isSilent) }
  setDisplayRect(...rect: number[]): void { this.note('setDisplayRect', ...rect) }
  setDisplayMethod(mode: string): void { this.note('setDisplayMethod', mode) }
  setBufferingParam(option: string, _unit: string, amount: number): void { this.only('setBufferingParam', 'IDLE'); this.note('setBufferingParam', option, amount) }
  setStreamingProperty(name: string, value: string): void { this.only('setStreamingProperty', 'IDLE'); this.note('setStreamingProperty', name, value) }
  setListener(listener: AvListener): void { this.note('setListener'); this.listener = listener }
}
