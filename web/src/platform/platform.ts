/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Channel, Episode, SubtitleFile } from '../core/model'

/**
 * What the app needs from the machine it runs on, and the only thing that differs between them.
 *
 * Four implementations: a browser (for development), the desktop app, LG webOS and Samsung Tizen. A screen
 * that has to ask which one it is on is a sign that something is missing here.
 */
export interface Platform {
  readonly kind: 'browser' | 'desktop' | 'webos' | 'tizen'
  /** For the user agent and the *About* line, e.g. `Quiblo/0.38.0 (webOS)`. */
  readonly version: string

  /** A GET that no page's origin gets in the way of. Rejects with [RequestError] and nothing else. */
  request(request: Request): Promise<Response>

  /** A new player in [host], which it fills. One lives at a time. */
  createEngine(host: HTMLElement): Engine

  /**
   * The address this page may load a stream or a picture from, for one the provider gave.
   *
   * The desktop's web view hands a page nothing from another host, so there it is a port on this computer
   * (Amendment 15). An answer through it carries the address it really came from in `X-Quiblo-Url`. Absent
   * where the address works as it is.
   */
  relay?(url: string): string

  /** What a key press means here, or null when it means nothing to this app. */
  remoteKey(event: KeyboardEvent): RemoteKey | null

  /** A field with the focus brings up a keyboard over half of the screen, as on a television. */
  readonly hasScreenKeyboard?: boolean

  /** Leaves the app, from the last screen there is. Absent where a page cannot. */
  exit?(): void

  /** A desk's window goes on playing when another covers it. A television's app stops, as Android's does. */
  readonly playsHidden?: boolean

  /** Keeps the screen on while something plays. */
  keepAwake?(on: boolean): void

  /** Opens an address outside the app. Absent on a television, where there is nowhere to open it. */
  openOutside?(url: string): void

  /** The top of the window, for the app to draw. Absent where the system draws it, and where there is no window. */
  readonly frame?: WindowFrame

  /** Set where somebody may have only a mouse in the hand, so that the screens have a button for Back (BUG-142). */
  readonly hasNoBackKey?: true

  /** A phone as a remote and a keyboard, by a QR code (FEAT-046). Absent where nothing can listen for one. */
  readonly phone?: PhoneLink

  /** The phone app Quiblo Remote (FEAT-052). Absent where nothing here can be found by it. */
  readonly remote?: RemoteLink
}

export type WindowSize = 'normal' | 'maximized' | 'full'

export interface WindowFrame {
  /** Tells how the window is, now and each time that changes. Gives the way to stop. */
  watch(onSize: (size: WindowSize) => void): () => void
  minimize(): void
  /** As large as the screen has room for, or back again. */
  toggleMaximized(): void
  close(): void
  /** The window goes with the mouse until its button is let go. */
  drag(): void
}

export interface Request {
  readonly url: string
  readonly headers?: Readonly<Record<string, string>>
  readonly timeoutMs?: number
  readonly signal?: AbortSignal
}

export interface Response {
  readonly status: number
  /** Where it was answered from, after any redirects. */
  readonly url: string
  text(): Promise<string>
}

/** `status` for an answer that was not a success, and null when there was no answer. */
export class RequestError extends Error {
  constructor(
    readonly reason: 'offline' | 'timeout' | 'unreachable' | 'cancelled' | 'cut-off',
    message: string = reason,
  ) {
    super(message)
  }
}

export type RemoteKey =
  | 'up' | 'down' | 'left' | 'right' | 'ok' | 'back'
  | 'play' | 'pause' | 'playPause' | 'stop' | 'rewind' | 'forward' | 'next' | 'previous'
  | 'channelUp' | 'channelDown' | 'info'
  | '0' | '1' | '2' | '3' | '4' | '5' | '6' | '7' | '8' | '9'

/** A key that is held says so again and again until it is let go of. */
export type KeyState = 'down' | 'repeat' | 'up'

/** What the phone sent. The keys arrive as key presses of their own and need nobody's attention. */
export interface PhoneSetup {
  readonly name: string
  readonly url: string
  readonly username: string
  readonly password: string
  readonly tmdbKey: string
}

export interface PhoneLink {
  /** What may keep a phone out before it has said a word: the firewall. Absent where nothing does. */
  readonly door?: PhoneDoor
  /**
   * Starts listening and gives the link for the QR code.
   *
   * `setup` ends by itself with the first complete form, as on Android TV. `remote` goes on until [stop].
   */
  start(purpose: 'setup' | 'remote', handlers: PhoneHandlers): Promise<string>
  stop(): void
}

/** A phone that may be the remote, and the key only it and this Quiblo have. */
export interface KnownPhone {
  readonly name: string
  readonly key: readonly number[]
}

/** A phone that wants to be the remote. It shows [number] too, if it is the one it says it is. */
export interface RemoteQuestion {
  readonly phone: string
  readonly number: string
}

/** Key presses arrive as key presses of their own. */
export interface RemoteHandlers {
  onState(state: { readonly question: RemoteQuestion | null; readonly connected: readonly string[] }): void
  /** What comes next in the field with the focus. */
  onText(text: string): void
  onErase(): void
}

export interface RemoteLink {
  /** What carries it: Bluetooth, or where that is not an app's to use, the network at home (FEAT-053). */
  readonly way: 'bluetooth' | 'home'
  /** Can be found by phones from now on, unless that is off or there is none. [id] is this Quiblo's own. */
  open(id: readonly number[], phones: readonly KnownPhone[], handlers: RemoteHandlers): Promise<'on' | 'off' | 'none'>
  close(): Promise<void>
  /** Whether a phone that is not known may ask. */
  wait(isWaiting: boolean): Promise<void>
  /** Answers the question. Gives the phone to remember. */
  answer(isYes: boolean): Promise<KnownPhone | null>
  forget(phone: KnownPhone): Promise<void>
}

export interface PhoneDoor {
  isOpen(): Promise<boolean>
  /** Has the system ask its owner, and gives how it is afterwards. */
  open(): Promise<boolean>
}

export interface PhoneHandlers {
  onSetup?(form: PhoneSetup): void
  onKey?(key: RemoteKey): void
  /** Text for the field that has the focus. */
  onText?(text: string): void
  onConnected?(): void
}

// --- Playing -------------------------------------------------------------------------------------------------

/** One thing to play, with the address already worked out. */
export interface Media {
  readonly url: string
  /** Tried in order when [url] cannot be opened: the other container, for a live channel. */
  readonly alternatives: readonly string[]
  readonly isLive: boolean
  readonly startAt: number
  readonly subtitles: readonly SubtitleFile[]
  readonly title: string
}

export interface Track {
  readonly id: string
  readonly label: string
  readonly language: string | null
}

export type EngineStatus = 'idle' | 'opening' | 'buffering' | 'ready' | 'ended' | 'error'

/** Why nothing plays, as far as an engine can tell. `core/diagnosis.ts` decides whose fault it is. */
export interface EngineFault {
  readonly kind: 'network' | 'http' | 'format' | 'decode' | 'unknown'
  readonly httpStatus: number | null
  /** The engine's own words, for the details line and never for the message. */
  readonly code: string | null
}

export interface EngineState {
  readonly status: EngineStatus
  /** What the viewer asked for, which a stall does not change. */
  readonly wantsToPlay: boolean
  /** Millis. */
  readonly position: number
  /** Zero when unknown, and always zero for a live channel. */
  readonly duration: number
  readonly audioTracks: readonly Track[]
  readonly audioTrack: string | null
  readonly textTracks: readonly Track[]
  readonly textTrack: string | null
  readonly fault: EngineFault | null
  /** Which try this is to get a lost stream back, and zero while nothing is lost. */
  readonly attempt: number
  readonly video: VideoInfo | null
}

/** For the information overlay. Every field is null when the platform does not say. */
export interface VideoInfo {
  readonly width: number | null
  readonly height: number | null
  readonly frameRate: number | null
  readonly bitrate: number | null
  readonly videoCodec: string | null
  readonly audioCodec: string | null
  readonly bufferedMs: number | null
  readonly droppedFrames: number | null
}

export interface EngineOptions {
  readonly bufferMode: 'LOW' | 'BALANCED' | 'HIGH'
  readonly maxBitrate: number | null
}

export interface Engine {
  readonly state: EngineState
  /** The picture is drawn behind the page, so nothing may be painted where it goes. */
  readonly isBehind?: boolean
  /** Called after every change, position included, and at most a few times a second. */
  subscribe(listener: () => void): () => void
  configure(options: EngineOptions): void
  load(media: Media): void
  play(): void
  pause(): void
  seek(position: number): void
  /** Lets go of the stream and the decoder. The engine can be given something else afterwards. */
  stop(): void
  selectAudio(id: string): void
  /** Null is no subtitles. */
  selectText(id: string | null): void
  setAspect(mode: 'FIT' | 'FILL' | 'ZOOM' | 'STRETCH'): void
  /** What the subtitles say now, for the app to draw. Empty lines are no subtitle. */
  readonly cues: readonly string[]
  destroy(): void
}

/** What a screen asks to be played, before anybody has looked its address up. */
export interface PlayRequest {
  readonly channel: Channel
  /** Set for an episode, with the ones around it in the order they are watched. */
  readonly episode?: Episode
  readonly episodes?: readonly Episode[]
  /** For a channel: the list it was opened from, so that up and down move along it. */
  readonly queue?: readonly Channel[]
  readonly startAt: number
  readonly origin: 'SEARCH' | 'ROW' | 'FAVOURITE' | 'CONTINUE'
}
