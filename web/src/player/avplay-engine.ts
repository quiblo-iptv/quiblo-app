/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { AspectMode } from '../core/model'
import type { Track, VideoInfo } from '../platform/platform'
import { failureOfStatus, isSuccess } from './decisions'
import type { Failure, PlaybackError } from './decisions'
import { EngineBase } from './engine-base'
import type { EngineServices } from './engine-base'
import { readPiece } from './probe'
import { plainLines } from './subtitles'

/** The part of `webapis.avplay` that is used here. There is one player on the set, and this is it. */
export interface AvPlay {
  open(url: string): void
  close(): void
  prepareAsync(onReady: () => void, onError: (error: unknown) => void): void
  play(): void
  pause(): void
  stop(): void
  seekTo(position: number, onDone: () => void, onError: (error: unknown) => void): void
  suspend(): void
  restore(url: string, position: number, prepare: boolean): void
  getState(): 'NONE' | 'IDLE' | 'READY' | 'PLAYING' | 'PAUSED'
  getDuration(): number
  getCurrentTime(): number
  getTotalTrackInfo(): readonly AvTrack[]
  getCurrentStreamInfo(): readonly AvTrack[]
  setSelectTrack(type: 'AUDIO' | 'TEXT', index: number): void
  setSilentSubtitle(isSilent: boolean): void
  setDisplayRect(x: number, y: number, width: number, height: number): void
  setDisplayMethod(mode: string): void
  setBufferingParam(option: string, unit: string, amount: number): void
  setStreamingProperty(name: string, value: string): void
  setListener(listener: AvListener): void
}

export interface AvTrack {
  readonly index: number
  readonly type: string
  /** JSON, with different names in it on different sets. */
  readonly extra_info: string
}

export interface AvListener {
  onbufferingstart(): void
  onbufferingprogress(percent: number): void
  onbufferingcomplete(): void
  oncurrentplaytime(position: number): void
  onstreamcompleted(): void
  onevent(type: string, data: string): void
  onerror(type: string): void
  onerrormsg(type: string, message: string): void
  onsubtitlechange(duration: string, text: string): void
}

interface Session {
  readonly address: string
  isPrepared: boolean
  isSuspended: boolean
  /** Where it was asked to go before it could, or while it was still on its way to somewhere else. */
  target: number | null
  seekingSince: number
  hasTracks: boolean
  status: number | null
  isFailing: boolean
  readonly stop: AbortController
}

/** The name panels expect a player to give (`STREAM_USER_AGENT`). A web page cannot say it, and AVPlay can. */
const USER_AGENT = 'IPTVSmartersPlayer'

/** AVPlay lays the picture out on a screen of this size, whatever the page thinks its own is. */
const SCREEN_WIDTH = 1920

/** A seek the set never reported the end of. The clock is believed again after this. */
const SEEK_LIMIT = 10_000

/**
 * The engine over Samsung's AVPlay, which plays what the set's own applications play.
 *
 * It draws behind the page, through a hole the page leaves for it. Its calls are allowed only in some of its states
 * and throw in the others, so each goes through [attempt], and what matters is asked of the player and not remembered.
 */
export class AvplayEngine extends EngineBase {
  readonly isBehind = true

  private session: Session | null = null
  private aspect: AspectMode = 'FIT'
  private rect = ''
  private cueTimer = 0
  /** A channel let go of because the app was left, to be opened afresh when it is come back to. */
  private isAway = false
  private readonly surface: HTMLElement
  private readonly onVisibility = () => { if (document.hidden) this.leave(); else this.comeBack() }

  constructor(private readonly host: HTMLElement, services: EngineServices = {}, private readonly av: AvPlay = theirs()) {
    super(services)
    const surface = document.createElement('object')
    surface.type = 'application/avplayer'
    surface.style.position = 'absolute'
    surface.style.top = '0'
    surface.style.left = '0'
    surface.style.width = '100%'
    surface.style.height = '100%'
    host.appendChild(surface)
    this.surface = surface
    document.addEventListener('visibilitychange', this.onVisibility)
  }

  override stop(): void {
    this.isAway = false
    super.stop()
  }

  override destroy(): void {
    super.destroy()
    document.removeEventListener('visibilitychange', this.onVisibility)
    this.surface.remove()
  }

  setAspect(mode: AspectMode): void {
    this.aspect = mode
    if (this.session) this.attempt(() => this.av.setDisplayMethod(DISPLAY[mode]))
  }

  // --- Opening and closing -----------------------------------------------------------------------------------

  protected open(address: string, startAt: number): void {
    const session: Session = {
      address, isPrepared: false, isSuspended: false, target: startAt > 0 ? startAt : null, seekingSince: 0,
      hasTracks: false, status: null, isFailing: false, stop: new AbortController(),
    }
    this.session = session
    this.isAway = false
    try {
      this.av.open(this.through(address))
      this.prepare()
      this.av.setListener(this.listener(session))
      this.av.prepareAsync(
        () => { if (this.session === session) this.prepared(session) },
        (error) => this.wentWrong(session, nameOf(error)),
      )
    } catch (error) {
      // Not inside the call that opened it: the one who called is still setting this item up.
      window.setTimeout(() => this.wentWrong(session, nameOf(error)))
    }
  }

  /** What may only be said between opening and preparing. None of it is worth losing the stream for. */
  private prepare(): void {
    const { forPlayback, forReplay } = this.times()
    const { maxBitrate } = this.options
    const seconds = (millis: number) => Math.ceil(millis / 1000)
    this.attempt(() => this.av.setStreamingProperty('USER_AGENT', USER_AGENT))
    if (maxBitrate !== null) this.attempt(() => this.av.setStreamingProperty('ADAPTIVE_INFO', `BITRATES=0~${maxBitrate}`))
    this.attempt(() => this.av.setBufferingParam('PLAYER_BUFFER_FOR_PLAY', 'PLAYER_BUFFER_SIZE_IN_SECOND', seconds(forPlayback)))
    this.attempt(() => this.av.setBufferingParam('PLAYER_BUFFER_FOR_RESUME', 'PLAYER_BUFFER_SIZE_IN_SECOND', seconds(forReplay)))
    this.rect = ''
    this.layOut()
    this.attempt(() => this.av.setDisplayMethod(DISPLAY[this.aspect]))
  }

  protected close(): void {
    const { session } = this
    this.session = null
    window.clearTimeout(this.cueTimer)
    if (!session) return
    session.stop.abort()
    this.attempt(() => this.av.stop())
    this.attempt(() => this.av.close())
  }

  private prepared(session: Session): void {
    session.isPrepared = true
    this.arrived()
    if (!this.media?.isLive) {
      const duration = this.ask(() => this.av.getDuration()) ?? 0
      this.change({ duration: duration > 0 ? duration : 0 })
    }
    if (session.target !== null) return this.go(session)
    this.begin(session)
  }

  private begin(session: Session): void {
    if (this.state.wantsToPlay) this.attempt(() => this.av.play())
    this.findTracks(session)
    this.ready()
  }

  private listener(session: Session): AvListener {
    const mine = <T extends unknown[]>(action: (...facts: T) => void) => (...facts: T) => {
      if (this.session === session && !session.isSuspended) action(...facts)
    }
    return {
      onbufferingstart: mine(() => {
        this.arrived()
        if (session.isPrepared) this.waiting()
      }),
      onbufferingprogress: mine(() => this.arrived()),
      onbufferingcomplete: mine(() => {
        this.arrived()
        if (session.isPrepared && !this.isSeeking(session)) this.ready()
      }),
      oncurrentplaytime: mine(() => this.arrived()),
      onstreamcompleted: mine(() => this.ended()),
      onevent: mine((type: string, data: string) => {
        if (type === 'PLAYER_MSG_HTTP_ERROR_CODE') session.status = statusIn(data)
      }),
      onerror: (type) => this.wentWrong(session, type),
      onerrormsg: (type) => this.wentWrong(session, type),
      onsubtitlechange: mine((duration: string, text: string) => this.showCue(duration, text)),
    }
  }

  // --- What went wrong ---------------------------------------------------------------------------------------

  /** The set tells of one failure in two or three ways, and only the first counts. */
  private wentWrong(session: Session, name: string): void {
    if (this.session !== session || session.isFailing || session.isSuspended) return
    if (name === 'PLAYER_ERROR_SEEK_FAILED') return
    session.isFailing = true
    void this.explain(session, name)
  }

  /**
   * "Connection failed" is everything from a wrong address to an account that is watching elsewhere. The status says
   * which. Where the set did not give it, the address is asked for it once, after the player has let go of it.
   */
  private async explain(session: Session, name: string): Promise<void> {
    const error = ERRORS[name] ?? 'unknown'
    const failure: Failure = { error: error === 'unreachable' && this.hasPlayed ? 'network' : error, httpStatus: null, code: name }
    if (session.status !== null) return this.failed(failureOfStatus(session.status))
    if (this.hasPlayed || error === 'decode') return this.failed(failure)
    this.attempt(() => this.av.stop())
    this.attempt(() => this.av.close())
    let verdict = failure
    try {
      const { status } = await readPiece(this.through(session.address), 0, 1, session.stop.signal)
      if (!isSuccess(status)) verdict = failureOfStatus(status)
    } catch {
      // The set could not reach it, and neither could this.
    }
    if (this.session === session) this.failed(verdict)
  }

  // --- Playing -----------------------------------------------------------------------------------------------

  protected setPlaying(on: boolean): void {
    const { session } = this
    if (!session?.isPrepared || session.isSuspended || this.isSeeking(session)) return
    this.attempt(() => (on ? this.av.play() : this.av.pause()))
    if (on) this.findTracks(session)
  }

  protected moveTo(position: number): void {
    const { session } = this
    if (!session) return
    session.target = position
    if (session.isPrepared && !session.isSuspended && !this.isSeeking(session)) this.go(session)
  }

  /** One seek at a time. A held arrow asks for a dozen, and only the last of them is worth going to. */
  private go(session: Session): void {
    const { target } = session
    if (target === null) return
    session.target = null
    session.seekingSince = Date.now()
    const done = () => {
      if (this.session !== session || !session.seekingSince) return
      session.seekingSince = 0
      if (session.target !== null) return this.go(session)
      if (!this.state.wantsToPlay) this.attempt(() => { if (this.av.getState() === 'PLAYING') this.av.pause() })
      this.begin(session)
    }
    try {
      this.av.seekTo(target, done, done)
    } catch {
      done()
    }
  }

  private isSeeking(session: Session): boolean {
    return session.seekingSince > 0 && Date.now() - session.seekingSince < SEEK_LIMIT
  }

  protected whereItIs(): number | null {
    const { session } = this
    if (!session?.isPrepared || session.isSuspended || session.target !== null || this.isSeeking(session)) return null
    return this.ask(() => this.av.getCurrentTime())
  }

  protected override beat(): void {
    const { session } = this
    if (!session) return
    this.layOut()
    if (!session.hasTracks) this.findTracks(session)
  }

  /** Buffers and the limit are read when a stream is opened, and AVPlay takes them at no other time. */
  protected applyOptions(): void {}

  private layOut(): void {
    const { left, top, width, height } = this.host.getBoundingClientRect()
    const scale = SCREEN_WIDTH / window.innerWidth
    const rect = [left, top, width, height].map((it) => Math.round(it * scale)) as [number, number, number, number]
    if (rect.join() === this.rect) return
    this.rect = rect.join()
    this.attempt(() => this.av.setDisplayRect(...rect))
  }

  // --- Leaving the app and coming back -----------------------------------------------------------------------

  /** The decoder belongs to whatever is on the screen, and Samsung asks for it back when that is not this app. */
  private leave(): void {
    const { session } = this
    if (!session) return
    if (this.media?.isLive || !session.isPrepared) {
      this.close()
      this.isAway = true
      return
    }
    session.isSuspended = true
    this.attempt(() => this.av.suspend())
  }

  private comeBack(): void {
    if (this.isAway) {
      this.isAway = false
      return this.reopen()
    }
    const { session } = this
    if (!session?.isSuspended) return
    try {
      this.av.restore(this.through(session.address), Math.round(this.state.position), false)
      session.isSuspended = false
      session.seekingSince = 0
      this.setPlaying(this.state.wantsToPlay)
    } catch {
      this.reopen()
    }
  }

  // --- Tracks ------------------------------------------------------------------------------------------------

  /** The list is complete only while it plays. */
  private findTracks(session: Session): void {
    if (session.hasTracks || !session.isPrepared || session.isSuspended) return
    if (this.ask(() => this.av.getState()) !== 'PLAYING') return
    const all = this.ask(() => this.av.getTotalTrackInfo())
    if (!all) return
    session.hasTracks = true
    const current = this.ask(() => this.av.getCurrentStreamInfo()) ?? []
    const heard = current.filter((track) => track.type === 'AUDIO')[0]
    const audio = all.filter((track) => track.type === 'AUDIO')
    const kept = audio.some((track) => `${AUDIO}${track.index}` === this.audioChoice)
    this.found({
      audio: audio.map((track) => trackOf(AUDIO, track)),
      audioTrack: kept ? this.audioChoice : heard ? `${AUDIO}${heard.index}` : null,
      text: all.filter((track) => track.type === 'TEXT').map((track) => trackOf(TEXT, track)),
    })
    if (kept && this.audioChoice) this.chooseAudio(this.audioChoice)
    this.chooseText(this.state.textTrack)
  }

  protected chooseAudio(id: string): void {
    const { session } = this
    if (!session) return
    // Refused while it is paused. The list is read again when it plays, and the choice is made then.
    if (this.ask(() => this.av.getState()) !== 'PLAYING') session.hasTracks = false
    else this.attempt(() => this.av.setSelectTrack('AUDIO', Number(id.slice(AUDIO.length))))
  }

  protected chooseText(id: string | null): void {
    const own = id !== null && id.indexOf(TEXT) === 0 ? Number(id.slice(TEXT.length)) : null
    if (own !== null) this.attempt(() => this.av.setSelectTrack('TEXT', own))
    this.attempt(() => this.av.setSilentSubtitle(own === null))
  }

  /** Some sets go on telling of subtitles nobody chose, so what was chosen is asked here. */
  private showCue(duration: string, text: string): void {
    if (!this.textChoice || this.textChoice.indexOf(TEXT) !== 0) return
    window.clearTimeout(this.cueTimer)
    this.setCues(plainLines(text))
    const length = Number(duration)
    if (length > 0) this.cueTimer = window.setTimeout(() => this.setCues([]), length)
  }

  protected describe(): VideoInfo | null {
    const current = this.ask(() => this.av.getCurrentStreamInfo())
    if (!current) return null
    const facts = (type: string) => detailsOf(current.filter((track) => track.type === type)[0])
    const picture = facts('VIDEO')
    const sound = facts('AUDIO')
    return {
      width: amount(picture.Width), height: amount(picture.Height), frameRate: null, bitrate: amount(picture.Bit_rate),
      videoCodec: word(picture.fourCC), audioCodec: word(sound.fourCC), bufferedMs: null, droppedFrames: null,
    }
  }

  // --- Asking the player -------------------------------------------------------------------------------------

  private attempt(action: () => void): void {
    this.ask(action)
  }

  private ask<T>(question: () => T): T | null {
    try {
      return question()
    } catch {
      return null
    }
  }
}

const AUDIO = 'audio:'
const TEXT = 'text:'

/**
 * AVPlay fits a picture or stretches it. Nothing it offers an app on a set in a living room cuts the edges off, so
 * the two modes that do show the whole picture instead: a stretched one would be the wrong shape.
 */
const DISPLAY: Readonly<Record<AspectMode, string>> = {
  FIT: 'PLAYER_DISPLAY_MODE_LETTER_BOX', FILL: 'PLAYER_DISPLAY_MODE_LETTER_BOX', ZOOM: 'PLAYER_DISPLAY_MODE_LETTER_BOX',
  STRETCH: 'PLAYER_DISPLAY_MODE_FULL_SCREEN',
}

const ERRORS: Readonly<Record<string, PlaybackError>> = {
  PLAYER_ERROR_NO_SUCH_FILE: 'gone',
  PLAYER_ERROR_CONNECTION_FAILED: 'unreachable',
  PLAYER_ERROR_AUTHENTICATION_FAILED: 'rejected',
  PLAYER_ERROR_NOT_SUPPORTED_FILE: 'format',
  PLAYER_ERROR_NOT_SUPPORTED_FORMAT: 'format',
  PLAYER_ERROR_INVALID_OPERATION: 'decode',
  PLAYER_ERROR_INVALID_STATE: 'decode',
}

function theirs(): AvPlay {
  return (window as unknown as { webapis: { avplay: AvPlay } }).webapis.avplay
}

/** A name and nothing else: the message may have the address in it. */
function nameOf(error: unknown): string {
  if (typeof error === 'string') return error
  const name = (error as { name?: unknown } | null)?.name
  return typeof name === 'string' ? name : 'PLAYER_ERROR_UNKNOWN'
}

/** Samsung documents the event and not what comes with it, so any three digits that are an error status will do. */
function statusIn(data: unknown): number | null {
  const found = /(?:^|\D)([45]\d\d)(?!\d)/.exec(typeof data === 'string' ? data : JSON.stringify(data) ?? '')
  return found ? Number(found[1]) : null
}

function detailsOf(track: AvTrack | undefined): Readonly<Record<string, unknown>> {
  try {
    return (JSON.parse(track?.extra_info ?? '') as Record<string, unknown> | null) ?? {}
  } catch {
    return {}
  }
}

function trackOf(prefix: string, track: AvTrack): Track {
  const details = detailsOf(track)
  const language = word(details.language) ?? word(details.track_lang)
  return { id: `${prefix}${track.index}`, label: language ?? '', language }
}

function word(value: unknown): string | null {
  return typeof value === 'string' && value.trim() !== '' && value !== 'und' ? value.trim() : null
}

function amount(value: unknown): number | null {
  const number = Number(value)
  return value !== undefined && value !== null && number > 0 ? number : null
}
