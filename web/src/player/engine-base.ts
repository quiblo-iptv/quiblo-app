/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { AspectMode } from '../core/model'
import type { Engine, EngineOptions, EngineState, Media, Track, VideoInfo } from '../platform/platform'
import {
  afterLoadTimeout, BUFFER_TIMES, faultOf, INITIAL_LOAD_TIMEOUT, leavesAddress, nextRetry, STALL_LIMIT, STEADY_PLAY,
} from './decisions'
import type { BufferTimes, Failure } from './decisions'
import { linesAt, parseSubtitles } from './subtitles'
import type { Cue } from './subtitles'

export interface EngineServices {
  /** See [Platform.relay]. Every address goes through it. */
  readonly relay?: ((url: string) => string) | undefined
  /** The text of a subtitle file in whatever encoding it was saved. UTF-8 when absent. */
  readonly decode?: ((bytes: Uint8Array) => string) | undefined
}

export const IDLE: EngineState = {
  status: 'idle', wantsToPlay: false, position: 0, duration: 0, audioTracks: [], audioTrack: null, textTracks: [],
  textTrack: null, fault: null, attempt: 0, video: null,
}

export interface FoundTracks {
  readonly audio: readonly Track[]
  readonly audioTrack: string | null
  readonly text: readonly Track[]
}

const TICK = 250
const POSITION_EVERY = 500
const VIDEO_EVERY = 1_000
/** A channel that receives data and shows none of it for this long is not going to. */
const LIVE_BUFFERING_LIMIT = 40_000
const FILE = 'file:'

/**
 * What the two engines have in common: everything `Media3PlayerController` decides around ExoPlayer.
 *
 * An engine under this one opens an address, closes it, and says what happened. When to try again, which address to
 * try, when a silent server counts as a dead one and what the screen is told meanwhile are all decided here, once.
 */
export abstract class EngineBase implements Engine {
  state: EngineState = IDLE
  cues: readonly string[] = []

  protected media: Media | null = null
  protected options: EngineOptions = { bufferMode: 'BALANCED', maxBitrate: null }
  /** What the viewer chose, kept through a reconnection, which brings the tracks back and not the choice. */
  protected audioChoice: string | null = null
  protected textChoice: string | null = null
  /** Whether this item has ever been on the screen. A stream that died and one that never lived differ. */
  protected hasPlayed = false

  private readonly listeners = new Set<() => void>()
  private addresses: readonly string[] = []
  private lastFailure: Failure | null = null
  private startedAt = 0
  private openedAt = 0
  private lastByteAt = 0
  private bufferingSince = 0
  private playingSince = 0
  private pausedAt = 0
  private isResting = false
  private quickEnds = 0
  private stallReloads = 0
  private positionAt = 0
  private videoAt = 0
  private retryTimer = 0
  private watchdog = 0
  private ticker = 0
  private fileCues: readonly Cue[] = []

  constructor(protected readonly services: EngineServices) {}

  // --- What an engine does its own way -----------------------------------------------------------------------

  /** Opens [address] at [startAt] and plays it when the state says so. Nothing of the one before is left. */
  protected abstract open(address: string, startAt: number): void
  /** Lets go of the connection and the decoder. Called when nothing is open, too. */
  protected abstract close(): void
  protected abstract setPlaying(on: boolean): void
  protected abstract moveTo(position: number): void
  /** Millis, or null while there is nothing to ask. */
  protected abstract whereItIs(): number | null
  protected abstract describe(): VideoInfo | null
  protected abstract chooseAudio(id: string): void
  /** One of the stream's own subtitles, or null for none of them. */
  protected abstract chooseText(id: string | null): void
  protected abstract applyOptions(): void
  abstract setAspect(mode: AspectMode): void
  /** A channel paused for so long that its connection is only costing the account a screen. */
  protected rest(): void {}
  /** Four times a second, while something is open. */
  protected beat(_now: number): void {}

  // --- The interface -----------------------------------------------------------------------------------------

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => { this.listeners.delete(listener) }
  }

  configure(options: EngineOptions): void {
    this.options = options
    if (this.media) this.applyOptions()
  }

  load(media: Media): void {
    this.letGo()
    this.media = media
    this.addresses = [media.url, ...media.alternatives.filter((url) => url !== media.url)]
    this.hasPlayed = false
    this.lastFailure = null
    this.lastByteAt = 0
    this.playingSince = 0
    this.quickEnds = 0
    this.stallReloads = 0
    this.audioChoice = null
    this.textChoice = null
    this.fileCues = []
    this.startedAt = Date.now()
    this.cues = []
    this.change({
      ...IDLE, status: 'opening', wantsToPlay: true, position: media.isLive ? 0 : media.startAt,
      textTracks: this.files(),
    })
    this.ticker = window.setInterval(() => this.tick(), TICK)
    this.watch(this.firstWait())
    this.reopen()
  }

  play(): void {
    if (!this.media || this.state.status === 'error') return
    const wasPausedAt = this.pausedAt
    this.pausedAt = 0
    if (!this.state.wantsToPlay) this.change({ wantsToPlay: true })
    // Finished: from the start again, because there is nothing after the end to play (`BUG-104`).
    if (this.state.status === 'ended') return this.again(0)
    // A broadcast has moved on, and there is nothing to go back to but now (`BUG-036`).
    const isStale = this.isResting || (wasPausedAt > 0 && Date.now() - wasPausedAt > this.times().max)
    if (this.media.isLive && isStale) return this.again(0)
    if (!this.retryTimer) this.setPlaying(true)
  }

  pause(): void {
    if (!this.media || !this.state.wantsToPlay) return
    this.pausedAt = Date.now()
    this.change({ wantsToPlay: false })
    this.setPlaying(false)
  }

  seek(position: number): void {
    if (!this.media || this.media.isLive || this.state.status === 'error' || this.state.status === 'idle') return
    const end = this.state.duration > 0 ? this.state.duration : Infinity
    const target = Math.max(0, Math.min(position, end))
    const hadEnded = this.state.status === 'ended'
    // Said at once: a held arrow works its next step out from the position this reports (`BUG-102`).
    this.change({ position: target })
    if (this.fileCues.length > 0) this.setCues(linesAt(this.fileCues, target))
    if (hadEnded) this.again(target)
    else if (!this.retryTimer) this.moveTo(target)
  }

  stop(): void {
    this.letGo()
    this.media = null
    this.setCues([])
    if (this.state.status !== 'idle') this.change(IDLE)
  }

  selectAudio(id: string): void {
    if (!this.state.audioTracks.some((track) => track.id === id)) return
    this.audioChoice = id
    this.change({ audioTrack: id })
    this.chooseAudio(id)
  }

  selectText(id: string | null): void {
    if (id !== null && !this.state.textTracks.some((track) => track.id === id)) return
    this.textChoice = id
    this.fileCues = []
    this.setCues([])
    this.change({ textTrack: id })
    const file = id !== null && id.indexOf(FILE) === 0
    this.chooseText(file ? null : id)
    if (file) void this.readFile(id as string)
  }

  destroy(): void {
    this.stop()
    this.listeners.clear()
  }

  // --- What an engine says ----------------------------------------------------------------------------------

  protected change(changes: Partial<EngineState>): void {
    this.state = { ...this.state, ...changes }
    this.tell()
  }

  /** Data came in. It is what tells a slow server from a dead one. */
  protected arrived(): void {
    this.lastByteAt = Date.now()
  }

  /** There is a picture, playing or able to. */
  protected ready(): void {
    if (!this.media || this.state.status === 'error') return
    this.hasPlayed = true
    this.lastFailure = null
    this.bufferingSince = 0
    if (!this.playingSince) this.playingSince = Date.now()
    window.clearTimeout(this.watchdog)
    if (this.state.status !== 'ready' || this.state.attempt !== 0) this.change({ status: 'ready', attempt: 0, fault: null })
  }

  /** It ran dry. */
  protected waiting(): void {
    if (this.state.status !== 'ready') return
    this.bufferingSince = Date.now()
    this.change({ status: 'buffering' })
  }

  protected found(tracks: FoundTracks): void {
    const text = [...tracks.text, ...this.files()]
    this.change({
      audioTracks: tracks.audio,
      audioTrack: tracks.audioTrack,
      textTracks: text,
      textTrack: text.some((track) => track.id === this.textChoice) ? this.textChoice : null,
    })
  }

  protected setCues(lines: readonly string[]): void {
    if (lines.join('\n') === this.cues.join('\n')) return
    this.cues = lines
    this.tell()
  }

  /** `scheduleRetry`: another address, the same one after a pause, or the error. */
  protected failed(failure: Failure): void {
    if (!this.media || this.state.status === 'error') return
    this.close()
    // "Not there" about one address says less than what went wrong with the other.
    if (failure.error !== 'gone' || !this.lastFailure) this.lastFailure = failure
    const [address, ...rest] = this.addresses
    if (!this.hasPlayed && rest.length > 0 && address !== undefined) {
      const isLeaving = leavesAddress(failure.error)
      this.addresses = isLeaving ? rest : [...rest, address]
      if (isLeaving) return this.reopen()
    }
    if (this.hasPlayed) this.countQuickEnd()
    const retry = nextRetry(failure.error, this.hasPlayed, this.state.attempt, Date.now() - this.startedAt)
    if (!retry) return this.giveUp()
    this.change({ status: 'buffering', attempt: retry.attempt, fault: null })
    window.clearTimeout(this.retryTimer)
    this.retryTimer = window.setTimeout(() => {
      this.retryTimer = 0
      this.reopen()
    }, retry.delay)
  }

  /** The media ran out. For a channel that is a lost connection, however politely it was closed (`BUG-104`). */
  protected ended(): void {
    if (!this.media || this.state.status === 'error') return
    if (this.media.isLive) return this.failed({ error: 'network', httpStatus: null, code: 'ENDED' })
    this.setCues([])
    this.change({ status: 'ended', position: this.state.duration || this.state.position })
  }

  protected get address(): string {
    return this.addresses[0] ?? ''
  }

  protected through(url: string): string {
    return this.services.relay ? this.services.relay(url) : url
  }

  protected times(): BufferTimes {
    return BUFFER_TIMES[this.options.bufferMode]
  }

  // --- Inside -----------------------------------------------------------------------------------------------

  private tell(): void {
    this.listeners.forEach((listener) => listener())
  }

  /** The current address afresh: at the live edge for a channel, and where it was for a film. */
  protected reopen(): void {
    if (!this.media) return
    this.close()
    this.openedAt = Date.now()
    this.playingSince = 0
    this.isResting = false
    if (this.hasPlayed) this.bufferingSince = this.openedAt
    this.open(this.address, this.media.isLive ? 0 : this.state.position)
  }

  private again(position: number): void {
    window.clearTimeout(this.retryTimer)
    this.retryTimer = 0
    this.change({ status: 'buffering', position })
    this.reopen()
  }

  /**
   * Playing at all starts the count of tries over, so a server that sends two seconds and closes would be asked for
   * a new stream every few seconds for as long as the television is on. Ends that come soon after one another are
   * counted as tries instead. So are a film's, which breaks at the same place each time it is taken up again.
   */
  private countQuickEnd(): void {
    // Nothing was shown since the last try: that one is counted already.
    if (!this.playingSince) return
    if (Date.now() - this.playingSince >= STEADY_PLAY) this.quickEnds = 0
    this.state = { ...this.state, attempt: Math.max(this.state.attempt, this.quickEnds) }
    this.quickEnds++
  }

  private giveUp(): void {
    window.clearTimeout(this.watchdog)
    window.clearTimeout(this.retryTimer)
    this.retryTimer = 0
    // Closed behind the error: the connection would hold the account's screen while somebody reads it (`BUG-062`).
    this.close()
    this.setCues([])
    this.change({ status: 'error', fault: faultOf(this.lastFailure ?? TIMED_OUT) })
  }

  /** Each address gets its share of the budget, so that one that never answers does not use up the other's. */
  private firstWait(): number {
    return INITIAL_LOAD_TIMEOUT / Math.max(1, this.addresses.length)
  }

  private watch(delay: number): void {
    window.clearTimeout(this.watchdog)
    this.watchdog = window.setTimeout(() => this.checkStart(), delay)
  }

  private checkStart(): void {
    if (!this.media || this.hasPlayed) return
    const now = Date.now()
    const elapsed = now - this.startedAt
    if (elapsed < INITIAL_LOAD_TIMEOUT - TICK) {
      const [address, ...rest] = this.addresses
      if (this.lastByteAt < this.openedAt && !this.retryTimer && rest.length > 0 && address !== undefined) {
        this.addresses = [...rest, address]
        this.reopen()
      }
      return this.watch(Math.min(this.firstWait(), INITIAL_LOAD_TIMEOUT - elapsed))
    }
    const step = afterLoadTimeout({
      isLive: this.media.isLive, hasReceived: this.lastByteAt > 0, sinceLastByte: now - this.lastByteAt, elapsed,
      reloadsSoFar: this.stallReloads,
    })
    if (step === 'give-up') {
      this.lastFailure = this.lastFailure ?? (this.lastByteAt > 0 ? TIMED_OUT : NO_ANSWER)
      return this.giveUp()
    }
    if (step !== 'reload') return this.watch(step.wait)
    this.stallReloads++
    window.clearTimeout(this.retryTimer)
    this.retryTimer = 0
    this.change({ status: 'buffering', attempt: this.state.attempt + 1 })
    this.reopen()
    this.watch(INITIAL_LOAD_TIMEOUT)
  }

  private tick(): void {
    const { media, state } = this
    if (!media || state.status === 'error' || state.status === 'idle') return
    const now = Date.now()
    this.showFileCues()
    if (this.retryTimer) return
    this.beat(now)
    if (this.state !== state) return
    if (now - this.positionAt >= POSITION_EVERY && this.hasPlayed && state.status !== 'ended') {
      this.positionAt = now
      const position = media.isLive ? null : this.whereItIs()
      if (position !== null && Math.abs(position - state.position) >= 1) this.change({ position })
    }
    if (now - this.videoAt >= VIDEO_EVERY && state.status === 'ready') {
      this.videoAt = now
      this.change({ video: this.describe() })
    }
    if (this.hasPlayed && state.wantsToPlay && state.status === 'buffering') this.checkStall(now)
    const isLeftPaused = media.isLive && !state.wantsToPlay && this.pausedAt > 0 && now - this.pausedAt > this.times().max
    if (isLeftPaused && !this.isResting) {
      this.isResting = true
      this.rest()
    }
  }

  private checkStall(now: number): void {
    const quietSince = Math.max(this.bufferingSince, this.lastByteAt, this.openedAt)
    const isHopeless = this.media?.isLive === true && now - this.bufferingSince > LIVE_BUFFERING_LIMIT
    if (now - quietSince > STALL_LIMIT || isHopeless) this.failed(TIMED_OUT)
  }

  private letGo(): void {
    window.clearTimeout(this.retryTimer)
    window.clearTimeout(this.watchdog)
    window.clearInterval(this.ticker)
    this.retryTimer = 0
    this.pausedAt = 0
    this.isResting = false
    this.bufferingSince = 0
    this.close()
  }

  // --- Subtitle files ---------------------------------------------------------------------------------------

  private files(): Track[] {
    return (this.media?.subtitles ?? []).map((file, at) => ({
      id: `${FILE}${at}`, label: file.label ?? file.language ?? '', language: file.language,
    }))
  }

  /** A file that will not load leaves the film alone and the choice at none (`BUG-045`). */
  private async readFile(id: string): Promise<void> {
    const media = this.media
    const file = media?.subtitles[Number(id.slice(FILE.length))]
    if (!file) return
    let cues: readonly Cue[] = []
    try {
      const response = await fetch(this.through(file.url))
      if (response.ok) {
        const bytes = new Uint8Array(await response.arrayBuffer())
        cues = parseSubtitles(this.services.decode ? this.services.decode(bytes) : new TextDecoder().decode(bytes))
      }
    } catch {
      // Not there, and said by the choice going back to none.
    }
    if (this.media !== media || this.textChoice !== id) return
    if (cues.length === 0) {
      this.textChoice = null
      return this.change({ textTrack: null })
    }
    this.fileCues = cues
    this.showFileCues()
  }

  private showFileCues(): void {
    if (this.fileCues.length === 0 || this.state.status === 'ended') return
    const position = this.retryTimer ? null : this.whereItIs()
    this.setCues(linesAt(this.fileCues, position ?? this.state.position))
  }
}

const TIMED_OUT: Failure = { error: 'timeout', httpStatus: null, code: 'TIMEOUT' }
const NO_ANSWER: Failure = { error: 'timeout', httpStatus: null, code: 'NO_ANSWER' }
