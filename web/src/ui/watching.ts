/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RefObject } from 'preact'
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks'
import type { Library, Verdict } from '../core/library'
import type { HistoryEntry, SubtitleFile } from '../core/model'
import type { Engine, EngineState, Media, PlayRequest } from '../platform/platform'
import { useLibrary, usePlatform } from './hooks'

/**
 * One sitting in front of the player: what `PlayerViewModel` does on Android. It gets the address, gives it to the
 * engine, keeps the viewer's place and finds out whose fault it is when nothing plays.
 */
export interface Watching {
  /** Null until there is an element to play in. */
  readonly engine: Engine | null
  readonly state: EngineState
  readonly verdict: Verdict | 'checking' | null
  /** What the engine has, which for a moment after a zap is not yet what was asked for. */
  readonly loaded: PlayRequest | null
  retry(): void
  skip(direction: 1 | -1): void
}

const PERSIST_MILLIS = 10_000
/** How long a film waits for the names of its subtitles before it starts without them. */
const SUBTITLES_MILLIS = 1_500

const IDLE: EngineState = {
  status: 'opening', wantsToPlay: true, position: 0, duration: 0, audioTracks: [], audioTrack: null, textTracks: [],
  textTrack: null, fault: null, attempt: 0, video: null,
}

export function useWatching(request: PlayRequest, host: RefObject<HTMLElement | null>): Watching {
  const library = useLibrary()
  const platform = usePlatform()
  const settings = library.settings.current()
  const [engine, setEngine] = useState<Engine | null>(null)
  const [, redraw] = useState(0)
  const [verdict, setVerdict] = useState<Verdict | 'checking' | null>(null)
  const [hasNoAddress, setHasNoAddress] = useState(false)
  const [tries, setTries] = useState(0)
  const sitting = useRef<Sitting | null>(null)

  useLayoutEffect(() => {
    const made = platform.createEngine(host.current as HTMLElement)
    const stop = made.subscribe(() => {
      sitting.current?.keepPlace()
      redraw((it) => it + 1)
    })
    setEngine(made)
    return () => {
      stop()
      made.destroy()
    }
  }, [])

  useEffect(() => {
    engine?.configure({ bufferMode: settings.bufferMode, maxBitrate: settings.maxBitrate })
  }, [engine, settings.bufferMode, settings.maxBitrate])

  useEffect(() => {
    if (!engine) return
    let isCurrent = true
    setHasNoAddress(false)
    void mediaFor(library, request).then((media) => {
      if (!isCurrent) return
      if (!media) {
        engine.stop()
        return setHasNoAddress(true)
      }
      sitting.current = new Sitting(library, engine, request, media)
      sitting.current.start(document.hidden && !platform.playsHidden)
      redraw((it) => it + 1)
    })
    return () => {
      isCurrent = false
      sitting.current?.leave()
      sitting.current = null
    }
  }, [engine, request, tries])

  useEffect(() => {
    if (platform.playsHidden) return
    const onChange = () => (document.hidden ? sitting.current?.hide() : sitting.current?.show())
    document.addEventListener('visibilitychange', onChange)
    return () => document.removeEventListener('visibilitychange', onChange)
  }, [platform])

  const state = hasNoAddress ? { ...IDLE, status: 'error' as const } : engine?.state ?? IDLE

  const isUnderWay = state.wantsToPlay && (state.status === 'opening' || state.status === 'buffering' || state.status === 'ready')
  useEffect(() => {
    platform.keepAwake?.(isUnderWay)
    return () => platform.keepAwake?.(false)
  }, [isUnderWay])

  const { fault } = state
  const failure = state.status === 'error' && fault ? `${fault.kind} ${fault.httpStatus} ${fault.code}` : null
  useEffect(() => {
    setVerdict(null)
    const at = sitting.current
    if (!failure || !fault || !at) return
    let isCurrent = true
    setVerdict('checking')
    void library.playback.diagnose(fault, at.media.url, at.hasPlayed).then((found) => isCurrent && setVerdict(found))
    return () => { isCurrent = false }
  }, [failure])

  return {
    engine,
    state,
    verdict,
    loaded: sitting.current?.request ?? null,
    retry: () => (sitting.current ? sitting.current.retry() : setTries((it) => it + 1)),
    skip: (direction) => {
      if (engine) engine.seek(Math.max(0, engine.state.position + direction * settings.seekSeconds * 1000))
    },
  }
}

async function mediaFor(library: Library, request: PlayRequest): Promise<Media | null> {
  const { channel, episode } = request
  const [addresses, subtitles] = await Promise.all([
    library.playback.addresses(channel, episode),
    channel.kind === 'VOD' ? within(SUBTITLES_MILLIS, library.playback.subtitles(channel), []) : [],
  ])
  const [url, ...alternatives] = addresses
  if (!url) return null
  const title = episode?.title || channel.name
  return { url, alternatives, isLive: channel.kind === 'LIVE', startAt: request.startAt, subtitles, title }
}

function within(millis: number, answer: Promise<readonly SubtitleFile[]>, otherwise: readonly SubtitleFile[]) {
  return Promise.race([
    answer.catch(() => otherwise),
    new Promise<readonly SubtitleFile[]>((resolve) => setTimeout(() => resolve(otherwise), millis)),
  ])
}

/** One title in the engine, from the moment it is given to it. It writes down that title and no other. */
export class Sitting {
  hasPlayed = false
  private isStopped = false
  private isRecorded = false
  private keptAt = -1
  private readonly startedAt = Date.now()

  constructor(
    private readonly library: Library,
    private readonly engine: Engine,
    readonly request: PlayRequest,
    readonly media: Media,
  ) {}

  /** Behind something else, it waits: a decoder is not taken for a picture nobody sees. */
  start(isHidden: boolean): void {
    if (isHidden) this.isStopped = true
    else this.engine.load(this.media)
  }

  retry(): void {
    const { position } = this.engine.state
    this.engine.load({ ...this.media, startAt: this.media.isLive ? 0 : position || this.media.startAt })
  }

  hide(): void {
    if (this.media.isLive) {
      this.engine.stop()
      this.isStopped = true
    } else this.engine.pause()
    this.keepPlace(true)
    this.record()
  }

  show(): void {
    if (!this.isStopped) return
    this.isStopped = false
    this.engine.load(this.media)
  }

  leave(): void {
    this.keepPlace(true)
    this.record()
    this.engine.stop()
  }

  /** Written down every ten seconds of the film, and at every way out. */
  keepPlace(isLast = false): void {
    const { status, position, duration } = this.engine.state
    if (status === 'ready') this.hasPlayed = true
    if (this.media.isLive || !this.hasPlayed || position <= 0) return
    const step = Math.floor(position / PERSIST_MILLIS)
    if (!isLast && step === this.keptAt) return
    this.keptAt = step
    void this.library.history.save(entryFor(this.request, position, duration), this.request.episodes)
  }

  private record(): void {
    const { position, duration } = this.engine.state
    if (this.isRecorded || this.media.isLive || !this.hasPlayed || position <= 0) return
    this.isRecorded = true
    const fraction = duration > 0 ? Math.min(1, position / duration) : 0
    void this.library.history.watched(this.request.channel, fraction, this.startedAt, this.request.origin, this.request.episode)
  }
}

export function entryFor({ channel, episode }: PlayRequest, position: number, duration: number): HistoryEntry {
  return {
    key: episode ? episode.streamUrl : channel.key,
    sourceId: channel.sourceId,
    kind: channel.kind,
    title: channel.name,
    artworkUrl: channel.logoUrl,
    position,
    duration: Math.max(0, duration),
    watchedAt: Date.now(),
    seriesKey: episode ? channel.key : null,
    season: episode?.season ?? null,
    episode: episode?.number ?? null,
  }
}
