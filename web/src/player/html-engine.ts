/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import Hls from 'hls.js'
import type { ErrorData } from 'hls.js'
import mpegts from 'mpegts.js'
import type { AspectMode } from '../core/model'
import type { Media, Track, VideoInfo } from '../platform/platform'
import { EMPTY_ANSWER, failureOfStatus, isSuccess } from './decisions'
import type { Failure } from './decisions'
import { EngineBase } from './engine-base'
import type { EngineServices } from './engine-base'
import { codecsIn, kindOfAddress, kindOfBytes, kindOfContentType } from './format'
import type { Codecs, StreamKind } from './format'
import { relayedLoader } from './hls-loader'
import { codecsOfFile, measureTransport, readPiece } from './probe'
import type { TransportFile } from './probe'
import { plainLines } from './subtitles'

export interface HtmlEngineOptions extends EngineServices {
  /** The set's own player takes HLS, transport streams and Dolby by itself. True on LG. */
  readonly playsEverything?: boolean
}

type TransportPlayer = ReturnType<typeof mpegts.createPlayer>

/** One address being played, from its first request to its last. Whatever arrives late for another is dropped. */
interface Session {
  readonly address: string
  readonly kind: StreamKind
  readonly video: HTMLVideoElement
  readonly stop: AbortController
  hls: Hls | null
  transport: TransportPlayer | null
  file: TransportFile | null
  /** The moment of the film that the element calls zero. Only a transport stream joined in the middle has one. */
  origin: number
  /** Where it is to go as soon as it can go anywhere. Until then the element's clock means nothing. */
  goal: number | null
  /** How much has to be in hand before it plays, in milliseconds, or zero to leave that to the element. */
  gate: number
  isHeld: boolean
  /** The last of it has arrived. */
  isComplete: boolean
  recoveries: number
  codecs: Codecs
  pieces: number
  readyAt: number
  isExamined: boolean
  counted: { at: number; bytes: number; frames: number } | null
}

const HLS_TYPE = 'application/vnd.apple.mpegurl'
const NO_CODECS: Codecs = { picture: null, sound: null }
const START_GAP = 0.05

/** Long enough for a decoder to have made something of either half of the film. */
const EXAMINE_AFTER = 3_000

/** What a web view plays, wherever it runs. Anything else it may pass over in silence. */
const COMMON_SOUND = /^(mp4a|aac|A_AAC|Opus|A_OPUS|A_VORBIS|fLaC|A_FLAC|mp2|A_MPEG)/
const COMMON_PICTURE = /^(avc|V_MPEG4\/ISO\/AVC|vp0|V_VP|av01|V_AV1)/

mpegts.LoggingControl.enableAll = false

/**
 * The engine over one `<video>`: a desk's web view, a browser, and LG's televisions.
 *
 * On a desk HLS goes through hls.js and a raw transport stream through mpegts.js, because no web view plays either by
 * itself, and a file is the element's own. On LG everything is the element's own. What an address says it is comes
 * first (`kindOfAddress`), and what it turns out to be corrects that, once.
 */
export class HtmlEngine extends EngineBase {
  private session: Session | null = null
  private aspect: AspectMode = 'FIT'
  /** Addresses that turned out to be something else than they say, for this item. */
  private readonly corrected = new Map<string, StreamKind>()
  private investigation: AbortController | null = null
  /** Measured once: a film is as long after a seek as it was before. */
  private measured: TransportFile | null = null

  constructor(private readonly host: HTMLElement, private readonly how: HtmlEngineOptions = {}) {
    super(how)
  }

  override load(media: Media): void {
    this.corrected.clear()
    this.measured = null
    super.load(media)
  }

  setAspect(mode: AspectMode): void {
    this.aspect = mode
    if (this.session) this.fit(this.session.video)
  }

  // --- Opening and closing -----------------------------------------------------------------------------------

  protected open(address: string, startAt: number): void {
    const isLive = this.media?.isLive === true
    const kind = this.corrected.get(address) ?? kindOfAddress(address, isLive)
    const video = document.createElement('video')
    const session: Session = {
      address, kind, video, stop: new AbortController(), hls: null, transport: null, file: null, origin: 0,
      goal: null, gate: 0, isHeld: false, isComplete: false, recoveries: 0, codecs: NO_CODECS, pieces: 0,
      readyAt: 0, isExamined: false, counted: null,
    }
    this.session = session
    this.dress(video)
    this.listen(session)
    this.host.appendChild(video)

    const isOwn = this.how.playsEverything === true
    if (kind === 'playlist' && !(isOwn && video.canPlayType(HLS_TYPE)) && Hls.isSupported()) this.openPlaylist(session, startAt)
    else if (kind === 'transport' && !isOwn && mpegts.isSupported()) void this.openTransport(session, startAt)
    else this.openFile(session, startAt)
  }

  protected close(): void {
    this.investigation?.abort()
    this.investigation = null
    const session = this.session
    if (!session) return
    this.session = null
    session.stop.abort()
    session.hls?.destroy()
    if (session.transport) {
      session.transport.destroy()
      session.transport = null
    }
    const { video } = session
    video.pause()
    while (video.firstChild) video.removeChild(video.firstChild)
    // The element keeps its decoder until it is told to load nothing, and a television has one.
    video.removeAttribute('src')
    video.load()
    video.remove()
  }

  private dress(video: HTMLVideoElement): void {
    const { style } = video
    style.position = 'absolute'
    style.top = '0'
    style.left = '0'
    style.width = '100%'
    style.height = '100%'
    style.backgroundColor = 'transparent'
    video.preload = 'auto'
    video.setAttribute('playsinline', '')
    video.disablePictureInPicture = true
    this.fit(video)
  }

  /** `videoScale` in `VideoScale.kt`, in the words the element has for it. */
  private fit(video: HTMLVideoElement): void {
    const fits: Readonly<Record<AspectMode, string>> = { FIT: 'contain', FILL: 'cover', ZOOM: 'cover', STRETCH: 'fill' }
    video.style.objectFit = fits[this.aspect]
    video.style.transform = this.aspect === 'ZOOM' ? 'scale(1.15)' : ''
  }

  private listen(session: Session): void {
    const { video } = session
    const on = (name: string, action: () => void) =>
      video.addEventListener(name, () => { if (this.session === session) action() })

    on('loadedmetadata', () => {
      this.arrived()
      this.place(session)
      this.findTracks(session)
      this.measure(session)
    })
    on('durationchange', () => this.measure(session))
    on('progress', () => {
      this.arrived()
      this.release(session)
    })
    // Ready is a picture that moves, or one that could and has been told not to.
    on('canplay', () => { if (!this.state.wantsToPlay) this.settled(session) })
    on('playing', () => this.settled(session))
    // The clock also ticks once as a picture runs dry, and there is nothing to play then.
    on('timeupdate', () => { if (!video.paused && video.readyState >= 3) this.settled(session) })
    on('waiting', () => this.ranDry(session))
    on('seeking', () => { session.counted = null })
    on('ended', () => this.ended())
    on('error', () => this.elementFailed(session))
    // Somebody else's doing: a media key, a headset, the system. The app's own is never a surprise to it.
    on('pause', () => {
      const isOurs = session.isHeld || video.ended || video.error !== null || document.hidden
      if (this.state.wantsToPlay && video.paused && !isOurs) this.change({ wantsToPlay: false })
    })
    on('play', () => { if (!this.state.wantsToPlay && !video.paused) this.change({ wantsToPlay: true }) })
    if (video.textTracks?.addEventListener) {
      video.textTracks.addEventListener('addtrack', () => { if (this.session === session) this.findTracks(session) })
    }
  }

  private place(session: Session): void {
    const { goal } = session
    if (goal === null) return
    session.goal = null
    this.moveTo(goal)
  }

  private measure(session: Session): void {
    if (this.media?.isLive) return
    const own = session.file ? session.file.duration : session.video.duration * 1000
    const isEndless = !Number.isFinite(own) || (session.transport !== null && !session.file)
    const duration = isEndless ? 0 : Math.round(own)
    if (duration !== this.state.duration) this.change({ duration })
  }

  private settled(session: Session): void {
    if (session.isHeld) return
    if (!session.readyAt) session.readyAt = Date.now()
    this.ready()
  }

  // --- The element's own player ------------------------------------------------------------------------------

  private openFile(session: Session, startAt: number): void {
    const { video, address, kind } = session
    // hls.js and a transport stream are opened where they should start. This one is moved there.
    if (startAt > 0) session.goal = startAt
    // Through the relay the picture is this page's to look at. Straight from a provider it is not, and asking for
    // that would have the browser refuse a film it can play.
    if (this.services.relay) video.crossOrigin = 'anonymous'
    const url = this.through(address)
    const type = this.how.playsEverything ? typeHint(address, kind, this.options.maxBitrate) : null
    if (type && video.canPlayType(type.split(';')[0] ?? '')) {
      const source = document.createElement('source')
      source.src = url
      source.type = type
      source.addEventListener('error', () => { if (this.session === session) this.elementFailed(session) })
      video.appendChild(source)
    } else {
      video.src = url
    }
    video.load()
    this.start(session)
  }

  private elementFailed(session: Session): void {
    const code = session.video.error?.code ?? 0
    const name = MEDIA_ERRORS[code] ?? 'MEDIA_ERR_NO_SOURCE'
    if (session.hls && code === 3) return this.recover(session, name)
    if (this.hasPlayed) {
      return this.failed({ error: code === 3 ? 'decode' : 'network', httpStatus: null, code: name })
    }
    void this.investigate(session, { error: code === 3 ? 'decode' : 'format', httpStatus: null, code: name })
  }

  // --- HLS ---------------------------------------------------------------------------------------------------

  private openPlaylist(session: Session, startAt: number): void {
    const times = this.times()
    const isLive = this.media?.isLive === true
    const first = this.through(session.address)
    const once = { maxTimeToFirstByteMs: 10_000, maxLoadTimeMs: 20_000, timeoutRetry: null, errorRetry: null }
    const again = (maxNumRetry: number) => ({
      maxTimeToFirstByteMs: 10_000, maxLoadTimeMs: 60_000,
      timeoutRetry: { maxNumRetry, retryDelayMs: 0, maxRetryDelayMs: 0 },
      errorRetry: { maxNumRetry, retryDelayMs: 1_000, maxRetryDelayMs: 8_000 },
    })
    const hls = new Hls({
      startPosition: startAt > 0 ? startAt / 1000 : -1,
      maxBufferLength: times.min / 1000,
      maxMaxBufferLength: times.max / 1000,
      backBufferLength: 30,
      liveSyncDurationCount: { LOW: 2, BALANCED: 3, HIGH: 4 }[this.options.bufferMode],
      // The first answer is asked for once, because when to ask again is decided above this. A channel is let go
      // sooner than a film, whose one long read has a hiccup in it now and then (`loadErrorPolicy`).
      manifestLoadPolicy: { default: once },
      playlistLoadPolicy: { default: again(isLive ? 1 : 3) },
      fragLoadPolicy: { default: again(isLive ? 1 : 5) },
      loader: relayedLoader({
        relay: this.services.relay,
        onLoaded: (data) => {
          if (this.session !== session) return
          this.arrived()
          this.note(session, data)
        },
      }),
      xhrSetup: (request, url) => {
        request.addEventListener('progress', () => { if (this.session === session) this.arrived() })
        if (url === first) request.addEventListener('readystatechange', () => this.checkFirstAnswer(session, request))
      },
    })
    session.hls = hls
    hls.subtitleDisplay = false
    session.video.crossOrigin = 'anonymous'
    const on = (action: () => void) => () => { if (this.session === session) action() }
    hls.on(Hls.Events.MANIFEST_PARSED, on(() => {
      this.cap(hls)
      this.start(session)
    }))
    hls.on(Hls.Events.AUDIO_TRACKS_UPDATED, on(() => this.findTracks(session)))
    hls.on(Hls.Events.AUDIO_TRACK_SWITCHED, on(() => this.findTracks(session)))
    hls.on(Hls.Events.SUBTITLE_TRACKS_UPDATED, on(() => {
      if (!this.textChoice) hls.subtitleTrack = -1
      this.findTracks(session)
    }))
    hls.on(Hls.Events.ERROR, (_name, data) => { if (this.session === session) this.playlistFailed(session, data) })
    hls.loadSource(session.address)
    hls.attachMedia(session.video)
  }

  /**
   * A transport stream at an address that ends in `.m3u8`, which some panels answer with. It has no end, so waiting
   * for the whole playlist would be waiting until the time runs out.
   */
  private checkFirstAnswer(session: Session, request: XMLHttpRequest): void {
    if (this.session !== session || request.readyState !== 2 || !isSuccess(request.status)) return
    const kind = kindOfContentType(request.getResponseHeader('Content-Type'))
    if (!kind || kind === 'playlist' || this.corrected.has(session.address)) return
    this.corrected.set(session.address, kind)
    window.setTimeout(() => { if (this.session === session) this.reopen() })
  }

  private playlistFailed(session: Session, data: ErrorData): void {
    if (!data.fatal) return
    const { ErrorDetails, ErrorTypes } = Hls
    const code = data.details as string
    const status = data.response?.code ?? 0
    if (data.details === ErrorDetails.MANIFEST_PARSING_ERROR) {
      return void this.investigate(session, { error: 'format', httpStatus: null, code })
    }
    if (
      data.details === ErrorDetails.MANIFEST_INCOMPATIBLE_CODECS_ERROR ||
      data.details === ErrorDetails.BUFFER_ADD_CODEC_ERROR || data.details === ErrorDetails.BUFFER_INCOMPATIBLE_CODECS_ERROR
    ) return this.failed({ error: 'format', httpStatus: null, code })
    if (data.type === ErrorTypes.MEDIA_ERROR) return this.recover(session, code)
    if (data.type !== ErrorTypes.NETWORK_ERROR) return this.failed({ error: 'decode', httpStatus: null, code })
    if (status >= 400) {
      const failure = failureOfStatus(status)
      // A segment that is not there any more is a channel fallen behind, and not a channel that is gone (`BUG-036`).
      const isBehind = this.media?.isLive === true && this.hasPlayed && failure.error === 'gone'
      return this.failed(isBehind ? { ...failure, error: 'network' } : failure)
    }
    if (/TimeOut$/.test(code)) return this.failed({ error: 'timeout', httpStatus: null, code })
    this.failed({ error: this.hasPlayed ? 'network' : 'unreachable', httpStatus: null, code })
  }

  /** Two decoders thrown away and set up again, the second with the other kind of AAC, and then it is an error. */
  private recover(session: Session, code: string): void {
    session.recoveries++
    if (!session.hls || session.recoveries > 2) return this.failed({ error: 'decode', httpStatus: null, code })
    if (session.recoveries === 2) session.hls.swapAudioCodec()
    session.hls.recoverMediaError()
    this.start(session)
  }

  private cap(hls: Hls): void {
    const { maxBitrate } = this.options
    let highest = -1
    if (maxBitrate !== null) {
      highest = 0
      hls.levels.forEach((level, at) => { if (level.bitrate <= maxBitrate) highest = at })
    }
    hls.autoLevelCapping = highest
  }

  // --- A raw transport stream --------------------------------------------------------------------------------

  private async openTransport(session: Session, startAt: number): Promise<void> {
    const isLive = this.media?.isLive === true
    const url = this.through(session.address)
    let offset = 0
    if (!isLive) {
      try {
        session.file = this.measured ?? await measureTransport(url, session.stop.signal)
        this.measured = session.file
        if (session.file && startAt > 0) {
          const place = await session.file.find(startAt, session.stop.signal)
          offset = place.offset
          session.origin = place.position
        }
      } catch {
        // It plays from its start then, and says for itself what is wrong with it.
      }
      if (this.session !== session) return
    }
    const times = this.times()
    const player = mpegts.createPlayer({ type: 'mpegts', isLive, url }, {
      enableStashBuffer: this.options.bufferMode !== 'LOW',
      lazyLoad: !isLive,
      lazyLoadMaxDuration: times.max / 1000,
      lazyLoadRecoverDuration: times.min / 1000,
      deferLoadAfterSourceOpen: false,
      autoCleanupSourceBuffer: true,
      autoCleanupMaxBackwardDuration: 60,
      autoCleanupMinBackwardDuration: 30,
      ...(offset > 0 ? { seekType: 'custom' as const, customSeekHandler: startingAt(offset) } : {}),
    })
    session.transport = player
    session.gate = times.forPlayback
    session.video.crossOrigin = 'anonymous'
    // Told a moment later: the player is still in the middle of what it was doing, and is about to be destroyed.
    const on = (event: string, action: (...facts: any[]) => void) => player.on(event, (...facts: any[]) => {
      window.setTimeout(() => { if (this.session === session) action(...facts) })
    })
    on(mpegts.Events.ERROR, (type: string, detail: string, info: { code: number; msg: string } | undefined) =>
      this.transportFailed(session, type, detail, info))
    on(mpegts.Events.LOADING_COMPLETE, () => {
      session.isComplete = true
      // Nothing in it to play: an answer with no body, or a page of words. A look at it says which.
      if (session.pieces === 0) return void this.investigate(session, { error: 'format', httpStatus: null, code: 'NO_STREAM' })
      this.release(session)
    })
    on(mpegts.Events.STATISTICS_INFO, ({ speed }: { speed?: number }) => { if (speed) this.arrived() })
    on(mpegts.Events.MEDIA_INFO, () => {
      session.pieces++
      this.arrived()
      this.measure(session)
    })
    player.attachMediaElement(session.video)
    player.load()
    this.start(session)
  }

  private transportFailed(session: Session, type: string, detail: string, info: { code: number; msg: string } | undefined): void {
    const { ErrorDetails, ErrorTypes } = mpegts
    if (type === ErrorTypes.NETWORK_ERROR) {
      if (detail === ErrorDetails.NETWORK_STATUS_CODE_INVALID) return this.failed(failureOfStatus(info?.code ?? 0))
      if (detail === ErrorDetails.NETWORK_TIMEOUT) return this.failed({ error: 'timeout', httpStatus: null, code: detail })
      return this.failed({ error: this.hasPlayed ? 'network' : 'unreachable', httpStatus: null, code: detail })
    }
    if (detail === ErrorDetails.MEDIA_MSE_ERROR) {
      const codec = /codecs="?([\w.-]+)/.exec(info?.msg ?? '')?.[1]
      return this.failed({ error: this.hasPlayed ? 'decode' : 'format', httpStatus: null, code: codec ? `${detail} ${codec}` : detail })
    }
    void this.investigate(session, { error: 'format', httpStatus: null, code: detail })
  }

  protected override rest(): void {
    // Unloaded and not closed: the picture it was paused on stays where it is.
    this.session?.transport?.unload()
  }

  // --- What went wrong with it -------------------------------------------------------------------------------

  /**
   * One look at an address that could not be read: its status, and what is really there.
   *
   * After the failure and not before it, because the question costs a connection, and on an account allowed one that
   * is the connection (`retriesAsHls`). An address is taken for something else once.
   */
  private async investigate(session: Session, failure: Failure): Promise<void> {
    const { address, kind } = session
    if (this.corrected.has(address)) return this.failed(failure)
    this.close()
    const investigation = new AbortController()
    this.investigation = investigation
    const verdict = await readPiece(this.through(address), 0, 4096, investigation.signal).then(
      (piece): Failure | StreamKind => {
        if (!isSuccess(piece.status)) return failureOfStatus(piece.status)
        if (piece.bytes.length === 0) return EMPTY_ANSWER
        const actual = kindOfBytes(piece.bytes) ?? kindOfContentType(piece.contentType)
        return actual && actual !== kind ? actual : failure
      },
      (): Failure => ({ error: 'unreachable', httpStatus: null, code: failure.code }),
    )
    if (investigation.signal.aborted) return
    this.investigation = null
    if (typeof verdict !== 'string') return this.failed(verdict)
    this.corrected.set(address, verdict)
    this.reopen()
  }

  /** The first few pieces of a stream say what is in it. See [examine]. */
  private note(session: Session, data: unknown): void {
    if (!(data instanceof ArrayBuffer) || session.pieces >= 4) return
    session.pieces++
    const { picture, sound } = codecsIn(new Uint8Array(data, 0, Math.min(data.byteLength, 188 * 100)))
    session.codecs = { picture: session.codecs.picture ?? picture, sound: session.codecs.sound ?? sound }
  }

  /**
   * Whether half of the film is missing: Dolby sound or an HEVC picture that this web view passes over without a word.
   *
   * It says so rather than playing silently (`PLAN-WEB.md` §7). Only when the engine counts what it decoded and
   * counted none, and only when the film itself says that there is something there.
   */
  private async examine(session: Session): Promise<void> {
    session.isExamined = true
    const { video } = session
    const { webkitAudioDecodedByteCount: heard } = video as unknown as { webkitAudioDecodedByteCount?: number }
    const isSilent = heard === 0
    const isBlind = video.videoWidth === 0
    if ((!isSilent && !isBlind) || this.how.playsEverything) return
    let codecs = session.codecs
    if (session.kind === 'file') {
      try {
        codecs = await codecsOfFile(this.through(session.address), session.stop.signal)
      } catch {
        return
      }
      if (this.session !== session) return
    }
    if (isSilent && codecs.sound && !COMMON_SOUND.test(codecs.sound)) {
      return this.failed({ error: 'format', httpStatus: null, code: `SOUND ${codecs.sound}` })
    }
    if (isBlind && codecs.picture && !COMMON_PICTURE.test(codecs.picture)) {
      this.failed({ error: 'format', httpStatus: null, code: `PICTURE ${codecs.picture}` })
    }
  }

  // --- Playing -----------------------------------------------------------------------------------------------

  protected setPlaying(on: boolean): void {
    const session = this.session
    if (!session) return
    if (on) return this.start(session)
    session.isHeld = false
    session.video.pause()
  }

  /** Plays it, once there is enough of it. */
  private start(session: Session): void {
    if (!this.state.wantsToPlay || this.session !== session) return
    if (session.gate > 0 && !this.hasEnough(session)) {
      session.isHeld = true
      return
    }
    session.isHeld = false
    session.gate = 0
    const { video } = session
    // Sound begins a moment before the first whole picture does, and the element waits at zero for both.
    if (session.transport && video.buffered.length > 0 && video.buffered.start(0) > video.currentTime) {
      video.currentTime = video.buffered.start(0) + START_GAP
    }
    const playing = video.play() as Promise<void> | undefined
    playing?.catch((reason: unknown) => {
      if (this.session !== session || (reason as Error | null)?.name !== 'NotAllowedError') return
      // A browser that wants a press before there is sound. It waits, as if it had been paused.
      this.change({ wantsToPlay: false })
      if (video.readyState >= 3) this.settled(session)
    })
  }

  private release(session: Session): void {
    if (session.isHeld) this.start(session)
  }

  private hasEnough(session: Session): boolean {
    return session.isComplete || this.ahead(session.video) >= session.gate
  }

  /** How much is in hand past where it is, in milliseconds. */
  private ahead(video: HTMLVideoElement): number {
    const { buffered, currentTime } = video
    for (let at = 0; at < buffered.length; at++) {
      const isHere = buffered.end(at) > currentTime && (buffered.start(at) <= currentTime + START_GAP || (at === 0 && currentTime === 0))
      if (isHere) return (buffered.end(at) - Math.max(currentTime, buffered.start(at))) * 1000
    }
    return 0
  }

  /**
   * Out of data. A raw stream is held until there is a good piece of it again, because it comes at the speed it is
   * watched: played at once it would stop at the next hiccup, a moment later (`bufferForPlaybackAfterRebuffer`).
   */
  private ranDry(session: Session): void {
    if (session.goal === null) this.waiting()
    if (!session.transport || session.isComplete || !this.state.wantsToPlay || this.ahead(session.video) > 1_000) return
    session.gate = this.times().forReplay
    session.isHeld = true
    session.video.pause()
  }

  protected moveTo(position: number): void {
    const session = this.session
    if (!session) return
    const { video } = session
    if (video.readyState === 0) {
      session.goal = position
      return
    }
    if (session.transport) {
      const time = (position - session.origin) / 1000
      if (time >= 0 && isBuffered(video, time)) {
        video.currentTime = time
      } else if (session.file) {
        this.waiting()
        this.reopen()
      }
      return
    }
    video.currentTime = position / 1000
  }

  protected whereItIs(): number | null {
    const session = this.session
    if (!session || session.goal !== null || session.video.readyState === 0) return null
    return session.origin + session.video.currentTime * 1000
  }

  protected override beat(now: number): void {
    const session = this.session
    if (!session) return
    this.release(session)
    if (!session.isExamined && session.readyAt > 0 && now - session.readyAt > EXAMINE_AFTER && this.state.wantsToPlay) {
      void this.examine(session)
    }
  }

  protected applyOptions(): void {
    if (this.session?.hls) this.cap(this.session.hls)
  }

  // --- Tracks ------------------------------------------------------------------------------------------------

  private findTracks(session: Session): void {
    const { hls, video } = session
    const words = this.ownText(video)
    if (hls) {
      const chosen = this.audioChoice && Number(this.audioChoice.slice(AUDIO.length))
      if (typeof chosen === 'number' && hls.audioTracks[chosen] && hls.audioTrack !== chosen) hls.audioTrack = chosen
      this.found({
        audio: hls.audioTracks.map((track, at) => ({ id: `${AUDIO}${at}`, label: track.name || track.lang || '', language: track.lang || null })),
        audioTrack: hls.audioTrack >= 0 ? `${AUDIO}${hls.audioTrack}` : null,
        text: [
          ...hls.subtitleTracks.map((track, at) => ({ id: `${TEXT}${at}`, label: track.name || track.lang || '', language: track.lang || null })),
          ...words.filter(({ track }) => track.kind === 'captions').map(({ option }) => option),
        ],
      })
    } else {
      const list = ownAudio(video)
      const chosen = list.filter((_track, at) => `${AUDIO}${at}` === this.audioChoice)[0]
      if (chosen && !chosen.enabled) list.forEach((track) => { track.enabled = track === chosen })
      const current = list.map((track) => track.enabled).indexOf(true)
      this.found({
        audio: list.map((track, at) => ({ id: `${AUDIO}${at}`, label: track.label || track.language || '', language: track.language || null })),
        audioTrack: current >= 0 ? `${AUDIO}${current}` : null,
        text: words.map(({ option }) => option),
      })
    }
    if (this.textChoice) this.chooseText(this.textChoice)
  }

  private ownText(video: HTMLVideoElement): { readonly track: TextTrack; readonly option: Track }[] {
    return Array.from(video.textTracks ?? [])
      .map((track, at) => ({ track, option: { id: `${ELEMENT_TEXT}${at}`, label: track.label || track.language, language: track.language || null } }))
      .filter(({ track }) => track.kind === 'subtitles' || track.kind === 'captions')
  }

  protected chooseAudio(id: string): void {
    const session = this.session
    if (!session) return
    const wanted = Number(id.slice(AUDIO.length))
    if (session.hls) session.hls.audioTrack = wanted
    else ownAudio(session.video).forEach((track, at) => { track.enabled = at === wanted })
  }

  protected chooseText(id: string | null): void {
    const session = this.session
    if (!session) return
    const { hls, video } = session
    const wanted = id !== null && id.indexOf(TEXT) === 0 ? Number(id.slice(TEXT.length)) : -1
    if (hls && hls.subtitleTrack !== wanted) hls.subtitleTrack = wanted
    const name = hls?.subtitleTracks[wanted]?.name
    this.ownText(video).forEach(({ track, option }) => {
      const isChosen = option.id === id || (name !== undefined && track.kind === 'subtitles' && track.label === name)
      // Hidden and not showing: the element hands the words over and does not draw them, because the app does.
      const mode = isChosen ? 'hidden' : 'disabled'
      if (track.mode !== mode) track.mode = mode
      track.oncuechange = isChosen ? () => { if (this.session === session) this.setCues(wordsOf(track)) } : null
      if (isChosen) this.setCues(wordsOf(track))
    })
  }

  // --- The information overlay -------------------------------------------------------------------------------

  protected describe(): VideoInfo | null {
    const session = this.session
    if (!session) return null
    const { hls, transport, video } = session
    const level = hls && hls.currentLevel >= 0 ? hls.levels[hls.currentLevel] : undefined
    const info = transport?.mediaInfo as { videoCodec?: string; audioCodec?: string; fps?: number } | undefined
    const counted = this.count(session)
    return {
      width: video.videoWidth || null,
      height: video.videoHeight || null,
      frameRate: level?.frameRate || info?.fps || counted.frameRate,
      bitrate: level?.bitrate || counted.bitrate,
      videoCodec: level?.videoCodec ?? info?.videoCodec ?? session.codecs.picture,
      audioCodec: level?.audioCodec ?? info?.audioCodec ?? session.codecs.sound,
      bufferedMs: Math.round(this.ahead(video)),
      droppedFrames: video.getVideoPlaybackQuality ? video.getVideoPlaybackQuality().droppedVideoFrames : null,
    }
  }

  /** Counted from what was decoded since the last seek, for a stream that does not say. */
  private count(session: Session): { readonly frameRate: number | null; readonly bitrate: number | null } {
    const { video } = session
    const counters = video as unknown as { webkitVideoDecodedByteCount?: number; webkitAudioDecodedByteCount?: number }
    const bytes = (counters.webkitVideoDecodedByteCount ?? 0) + (counters.webkitAudioDecodedByteCount ?? 0)
    const frames = video.getVideoPlaybackQuality ? video.getVideoPlaybackQuality().totalVideoFrames : 0
    const now = { at: video.currentTime, bytes, frames }
    if (!session.counted) session.counted = now
    const { counted } = session
    const seconds = now.at - counted.at
    if (seconds < 2) return { frameRate: null, bitrate: null }
    return {
      frameRate: now.frames > counted.frames ? Math.round(((now.frames - counted.frames) / seconds) * 10) / 10 : null,
      bitrate: now.bytes > counted.bytes ? Math.round(((now.bytes - counted.bytes) * 8) / seconds) : null,
    }
  }
}

const AUDIO = 'audio:'
const TEXT = 'text:'
const ELEMENT_TEXT = 'own:'

const MEDIA_ERRORS: Readonly<Record<number, string>> = {
  1: 'MEDIA_ERR_ABORTED', 2: 'MEDIA_ERR_NETWORK', 3: 'MEDIA_ERR_DECODE', 4: 'MEDIA_ERR_SRC_NOT_SUPPORTED',
}

interface OwnAudioTrack {
  enabled: boolean
  readonly label: string
  readonly language: string
}

/** Safari and LG's sets have this list. Chromium does not, and plays the first sound there is. */
function ownAudio(video: HTMLVideoElement): OwnAudioTrack[] {
  return Array.from((video as unknown as { audioTracks?: ArrayLike<OwnAudioTrack> }).audioTracks ?? [])
}

function wordsOf(track: TextTrack): string[] {
  const lines: string[] = []
  Array.from(track.activeCues ?? []).forEach((cue) => lines.push(...plainLines((cue as VTTCue).text ?? '')))
  return lines
}

function isBuffered(video: HTMLVideoElement, time: number): boolean {
  for (let at = 0; at < video.buffered.length; at++) {
    if (time >= video.buffered.start(at) && time <= video.buffered.end(at)) return true
  }
  return false
}

/** For mpegts.js, which knows no way of being told to begin in the middle of a file. */
function startingAt(offset: number) {
  return class {
    getConfig(url: string, range: { readonly from: number; readonly to: number }) {
      const end = range.to > 0 ? offset + range.to : ''
      return { url, headers: { Range: `bytes=${offset + range.from}-${end}` } }
    }

    removeURLParameters(url: string): string {
      return url
    }
  }
}

/**
 * What LG's player is told about an address: a type, and a `mediaOption` with it.
 *
 * It recognises HLS by itself only when the address has `m3u8` in it, so it is told outright. A limit on the bitrate is
 * only where it starts: LG documents no other.
 */
function typeHint(address: string, kind: StreamKind, maxBitrate: number | null): string | null {
  if (kind === 'playlist') {
    const option = { mediaTransportType: 'HLS', ...(maxBitrate === null ? {} : { option: { adaptiveStreaming: { bps: { start: maxBitrate } } } }) }
    return `${HLS_TYPE};mediaOption=${encodeURI(JSON.stringify(option))}`
  }
  if (kind === 'transport') return 'video/mp2t'
  const path = (address.split('?')[0] ?? '').toLowerCase()
  if (/\.(mp4|m4v|mov)$/.test(path)) return 'video/mp4'
  if (/\.mkv$/.test(path)) return 'video/x-matroska'
  if (/\.webm$/.test(path)) return 'video/webm'
  return null
}
