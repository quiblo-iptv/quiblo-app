/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Verdict } from '../core/library'
import type { AspectMode, Channel, Settings } from '../core/model'
import type { EngineState, PlayRequest, RemoteKey } from '../platform/platform'
import type { Pools } from './artwork'
import { poolsOf, PoolsBackdrop } from './artwork'
import { BackButton } from './back'
import { DetailButton } from './details'
import { useLibrary, useRemote, useTopics } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import { useNavigation } from './navigation'
import { focus } from './remote'
import { asClock, Scrub } from './scrub'
import type { StringId } from './strings'
import { t } from './strings'
import type { MenuKind } from './tracks'
import { subtitleLook, TrackMenu, trackSections } from './tracks'
import { useWatching } from './watching'

const ASPECTS: readonly AspectMode[] = ['FIT', 'FILL', 'ZOOM', 'STRETCH']
const CONTROLS_MILLIS = 6_000
const NOTICE_MILLIS = 2_500

/** What is playing, and everything that comes up over it: `TvPlayerScreen.kt`. */
export function PlayerScreen({ request }: { request: PlayRequest }) {
  const library = useLibrary()
  const navigation = useNavigation()
  useTopics('settings')
  const settings = library.settings.current()
  const host = useRef<HTMLDivElement>(null)
  const { engine, state, verdict, loaded, retry, skip } = useWatching(request, host)

  const [areControlsUp, setControlsUp] = useState(false)
  const [menuAt, setMenuAt] = useState<MenuKind | null>(null)
  const [isInfoUp, setInfoUp] = useState(false)
  const [aspect, setAspect] = useState<AspectMode>('FIT')
  const [declined, setDeclined] = useState<PlayRequest | null>(null)
  const [pressed, setPressed] = useState(0)

  const isLive = request.channel.kind === 'LIVE'
  const isSeekable = !isLive && state.duration > 0
  const hasFailed = state.status === 'error'
  const next = steppedBy(request, 1)
  const isOffering = offersNext(request, loaded, state, declined === request)
  const isPlaying = state.wantsToPlay && state.status !== 'ended' && !hasFailed

  // Whatever is drawn behind the page is seen only while nothing on it is painted.
  const isClear = Boolean(engine?.isBehind) && state.status === 'ready'
  useLayoutEffect(() => {
    document.documentElement.classList.add('playing')
    return () => document.documentElement.classList.remove('playing')
  }, [])
  useEffect(() => engine?.setAspect(aspect), [engine, aspect])

  const show = () => setControlsUp(true)
  const step = (by: 1 | -1) => {
    const stepped = steppedBy(request, by)
    if (stepped) navigation.replaceTop({ kind: 'playing', request: stepped })
  }
  const zap = (by: 1 | -1) => {
    const zapped = zappedBy(request, by)
    if (zapped !== request) navigation.replaceTop({ kind: 'playing', request: zapped })
  }
  const cycleAspect = () => setAspect((it) => ASPECTS[(ASPECTS.indexOf(it) + 1) % ASPECTS.length] as AspectMode)
  const toggle = () => (isPlaying ? engine?.pause() : engine?.play())
  const sections = trackSections(state, settings.subtitleStyle)

  const back = () => {
    if (menuAt) setMenuAt(null)
    else if (areControlsUp && !hasFailed) setControlsUp(false)
    else if (isOffering) setDeclined(request)
    else navigation.pop()
  }
  const root = useRemote<HTMLDivElement>((key) => {
    if (key === 'back') return back(), true
    if (areControlsUp) setPressed((it) => it + 1)
    if (hasFailed || isOffering || menuAt) return key === 'stop' && (navigation.pop(), true)
    const isForTheFocus = key === 'ok' || key === 'up' || key === 'down' || key === 'left' || key === 'right'
    if (areControlsUp && isForTheFocus) return false
    return transport(key)
  })
  const transport = (key: RemoteKey): boolean => {
    switch (key) {
      case 'down': return show(), true
      case 'info': return cycleAspect(), show(), true
      case 'ok': case 'playPause': return toggle(), show(), true
      case 'play': return engine?.play(), show(), true
      case 'pause': return engine?.pause(), show(), true
      case 'stop': return navigation.pop(), true
      case 'left': case 'rewind': return isSeekable && (skip(-1), show(), true)
      case 'right': case 'forward': return isSeekable && (skip(1), show(), true)
      case 'next': return step(1), Boolean(request.episode)
      case 'previous': return step(-1), Boolean(request.episode)
      case 'up': case 'channelUp': return isLive ? zap(-1) : cycleAspect(), true
      case 'channelDown': return isLive && (zap(1), true)
      default: return false
    }
  }

  // With nothing over the picture the remote is the picture's, and there is no button that could have it.
  const isBare = !areControlsUp && !menuAt && !isOffering && !hasFailed
  useLayoutEffect(() => {
    if (isBare && root.current) focus(root.current)
  }, [isBare])
  useEffect(() => {
    if (isOffering) setControlsUp(false)
  }, [isOffering])
  useEffect(() => {
    if (!areControlsUp || menuAt || !isPlaying || state.status !== 'ready') return
    const timer = setTimeout(() => setControlsUp(false), CONTROLS_MILLIS)
    return () => clearTimeout(timer)
  }, [areControlsUp, menuAt, pressed, isPlaying, state.status])

  /** A click on the picture, for whoever has a mouse, is what OK is for a remote. */
  const onClick = (event: MouseEvent) => {
    const button = (event.target as Element).closest('[data-f]')
    if ((button && button !== root.current) || menuAt || hasFailed || isOffering) return
    toggle()
    show()
  }

  const cues = engine?.cues ?? []
  const pools = usePictureColours(host, settings.ambientPlayer && state.status === 'ready')
  const title = request.episode?.title || request.channel.name
  return (
    <div
      ref={root} class={`player ${isClear ? 'clear' : ''}`} data-f={isBare || undefined} tabIndex={-1} onClick={onClick}
      onMouseMove={(event) => {
        // The browser says a mouse has moved when the page has moved under it.
        if (!event.movementX && !event.movementY) return
        if (areControlsUp) setPressed((it) => it + 1)
        else if (isBare) show()
      }}
    >
      {!isClear && <PoolsBackdrop pools={pools} />}
      <div ref={host} class="picture-host" />
      {cues.length > 0 && (
        <div class={`cues ${areControlsUp ? 'raised' : ''}`} style={subtitleLook(settings.subtitleStyle)}>
          {cues.map((line, i) => <p key={i} dir="auto"><span>{line}</span></p>)}
        </div>
      )}
      {isInfoUp && <Information state={state} isLive={isLive} settings={settings} />}
      {(state.status === 'buffering' || state.status === 'opening' || state.status === 'idle') && <Buffering attempt={state.attempt} />}
      {hasFailed && <Failure state={state} verdict={verdict} onRetry={retry} onBack={navigation.pop} />}
      <Notice key={title} title={title} />
      {areControlsUp && !hasFailed && (
        <Controls
          title={title} state={state} isPlaying={isPlaying} isLive={isLive} isSeekable={isSeekable} settings={settings}
          aspect={aspect} hasAudio={sections.some((it) => it.kind === 'AUDIO')}
          hasSubtitles={sections.some((it) => it.kind === 'SUBTITLES')}
          onToggle={toggle} onSkip={skip} onSeek={(position) => engine?.seek(position)}
          onNext={next ? () => step(1) : null} onPrevious={steppedBy(request, -1) ? () => step(-1) : null}
          onMenu={setMenuAt} onAspect={cycleAspect} onInfo={() => setInfoUp((it) => !it)}
        />
      )}
      {/* Back puts the controls away first, and a mouse brings them out again by moving. So this one leaves. */}
      {(areControlsUp || isOffering) && !hasFailed && <BackButton onPress={navigation.pop} />}
      {menuAt && !hasFailed && (
        <TrackMenu
          sections={sections} openAt={menuAt} onDismiss={() => setMenuAt(null)}
          onSelect={(kind, id) => {
            setMenuAt(null)
            if (kind === 'AUDIO') id !== null && engine?.selectAudio(id)
            else if (kind === 'SUBTITLES') engine?.selectText(id)
          }}
          onStyle={(style) => {
            setMenuAt(null)
            void library.settings.set('subtitleStyle', style)
          }}
        />
      )}
      {isOffering && next?.episode && (
        <NextEpisode
          seconds={settings.autoNextSeconds} onPlay={() => step(1)} onStop={() => setDeclined(request)}
          label={`${t('tv_series_episode_number', next.episode.season, next.episode.number)} — ${next.episode.title}`}
        />
      )}
    </div>
  )
}

// --- Going from one to another (`TvPlaybackRequest.kt`) ------------------------------------------------------

/** The episode before or after, from its beginning. The run does not go round: after the last there is nothing. */
export function steppedBy(request: PlayRequest, by: 1 | -1): PlayRequest | null {
  const { episode, episodes = [] } = request
  if (!episode) return null
  const at = episodes.findIndex((it) => it.id === episode.id)
  const stepped = at < 0 ? undefined : episodes[at + by]
  return stepped ? { ...request, episode: stepped, startAt: 0 } : null
}

/** The channel before or after. The list does go round, as a television's channels do. */
export function zappedBy(request: PlayRequest, by: 1 | -1): PlayRequest {
  const channels: readonly Channel[] = (request.queue ?? []).filter((it) => it.kind === 'LIVE')
  if (!channels.length) return request
  const at = channels.findIndex((it) => it.key === request.channel.key && it.sourceId === request.channel.sourceId)
  const channel = channels[(at + by + channels.length) % channels.length] as Channel
  return channel.key === request.channel.key ? request : { ...request, channel }
}

/** Only for the episode that was asked for: the one before it ends in the same engine. */
export function offersNext(request: PlayRequest, loaded: PlayRequest | null, state: EngineState, isDeclined: boolean): boolean {
  return !isDeclined && state.status === 'ended' && loaded === request && steppedBy(request, 1) !== null
}

// --- Over the picture ----------------------------------------------------------------------------------------

function Notice({ title }: { title: string }) {
  const [isUp, setUp] = useState(true)
  useEffect(() => {
    const timer = setTimeout(() => setUp(false), NOTICE_MILLIS)
    return () => clearTimeout(timer)
  }, [])
  return isUp ? <p class="notice" dir="auto">{title}</p> : null
}

function Buffering({ attempt }: { attempt: number }) {
  const words = attempt > 0 ? t('player_reconnecting', attempt) : t('tv_a11y_buffering')
  return (
    <div class="spinner buffering" role="status" aria-label={words}>
      <i />{attempt > 0 && <p>{words}</p>}
    </div>
  )
}

const SIDES: Record<Verdict['side'], readonly [IconName, StringId]> = {
  connection: ['offline', 'player_side_connection'],
  subscription: ['membership', 'player_side_subscription'],
  provider: ['cloudOff', 'player_side_provider'],
  quiblo: ['bug', 'player_side_quiblo'],
  unknown: ['help', 'player_side_unknown'],
}

/** What to say at once, before anybody has looked into it (`PlaybackErrorText.kt`). */
function faultWords(state: EngineState): StringId {
  const { fault } = state
  switch (fault?.kind) {
    case 'http':
      if (fault.httpStatus === 401) return 'player_error_auth'
      if (fault.httpStatus === 403) return 'player_error_refused'
      if (fault.httpStatus === 404 || fault.httpStatus === 410) return 'player_error_gone'
      return 'player_error_unreachable'
    case 'network': return state.position > 0 ? 'player_error_network' : 'player_error_unreachable'
    case 'format': case 'decode': return 'player_error_format'
    default: return 'player_error_unknown'
  }
}

function Failure({ state, verdict, onRetry, onBack }: {
  state: EngineState
  verdict: Verdict | 'checking' | null
  onRetry: () => void
  onBack: () => void
}) {
  const ready = verdict === 'checking' ? null : verdict
  const buttons = useRef<HTMLDivElement>(null)
  useLayoutEffect(() => {
    const retry = buttons.current?.querySelector<HTMLElement>('[data-f]')
    if (retry) focus(retry)
  }, [])
  const [icon, side] = SIDES[ready?.side ?? 'unknown']
  return (
    <div class="failure" role="alert">
      {ready && <p class="side"><Icon name={icon} size={28} />{t(side)}</p>}
      <h2>{ready ? t(ready.message as StringId, ...ready.values) : t(faultWords(state))}</h2>
      {(ready || verdict === 'checking') && <p class="advice">{ready ? t(ready.advice as StringId) : t('player_checking_why')}</p>}
      <div ref={buttons} class="detail-buttons">
        <DetailButton label={t('player_retry')} primary first onPress={onRetry} />
        <DetailButton label={t('player_back')} onPress={onBack} />
      </div>
      {ready && <p class="evidence">{ready.details}</p>}
    </div>
  )
}

function NextEpisode({ seconds, label, onPlay, onStop }: {
  seconds: number
  label: string
  onPlay: () => void
  onStop: () => void
}) {
  const [left, setLeft] = useState(seconds)
  const banner = useRef<HTMLDivElement>(null)
  useLayoutEffect(() => {
    const play = banner.current?.querySelector<HTMLElement>('[data-first]')
    if (play) focus(play)
  }, [])
  useEffect(() => {
    if (!seconds) return
    if (left <= 0) return onPlay()
    const timer = setTimeout(() => setLeft(left - 1), 1000)
    return () => clearTimeout(timer)
  }, [left])
  return (
    <div ref={banner} class="next-episode" role="status">
      <h2>{seconds ? t('tv_player_next_episode_in', left) : t('tv_player_next_episode_ready')}</h2>
      <p dir="auto">{label}</p>
      <div class="detail-buttons">
        <DetailButton label={t('tv_player_next_episode_stop')} onPress={onStop} />
        <DetailButton label={t('tv_player_next_episode_play')} primary first onPress={onPlay} />
      </div>
    </div>
  )
}

// --- The controls (`TvPlayerControls.kt`) ---------------------------------------------------------------------

interface ControlsProps {
  readonly title: string
  readonly state: EngineState
  readonly isPlaying: boolean
  readonly isLive: boolean
  readonly isSeekable: boolean
  readonly settings: Settings
  readonly aspect: AspectMode
  readonly hasAudio: boolean
  readonly hasSubtitles: boolean
  readonly onToggle: () => void
  readonly onSkip: (direction: 1 | -1) => void
  readonly onSeek: (position: number) => void
  readonly onNext: (() => void) | null
  readonly onPrevious: (() => void) | null
  readonly onMenu: (kind: MenuKind) => void
  readonly onAspect: () => void
  readonly onInfo: () => void
}

const REWIND: Record<number, IconName> = { 5: 'replay5', 30: 'replay30' }
const FORWARD: Record<number, IconName> = { 5: 'forward5', 30: 'forward30' }
/** Each row, and what in it has the focus when it is come into. */
const ROWS = [['.transport', '.play'], ['.timeline-lane', '.timeline-lane'], ['.options', '.options [data-f]']] as const

/** Left to right in every language: a timeline is, and the buttons about it must agree with it. */
function Controls(props: ControlsProps) {
  const { state, isPlaying, isSeekable, settings, onNext, onPrevious } = props
  // Down from any button of the transport is the timeline, and down again the first option, wherever they stand.
  const all = useRemote<HTMLDivElement>((key) => {
    if (key !== 'up' && key !== 'down') return false
    const rows = ROWS.filter(([, first]) => all.current?.querySelector(first))
    const at = rows.findIndex(([row]) => document.activeElement?.closest(row))
    const [, first] = rows[at + (key === 'down' ? 1 : -1)] ?? []
    if (first) focus(all.current?.querySelector(first) as HTMLElement)
    return true
  })
  useLayoutEffect(() => focus(all.current?.querySelector('.play') as HTMLElement), [])
  const seconds = settings.seekSeconds
  return (
    <div ref={all} class="controls" dir="ltr">
      <div class="transport">
        {onPrevious && <CircleButton icon="previous" label={t('tv_a11y_previous_episode')} onPress={onPrevious} />}
        {isSeekable && (
          <CircleButton icon={REWIND[seconds] ?? 'replay10'} label={t('tv_a11y_rewind', seconds)} onPress={() => props.onSkip(-1)} />
        )}
        <CircleButton
          icon={isPlaying ? 'pause' : 'play'} label={t(isPlaying ? 'tv_a11y_pause' : 'tv_a11y_play')} onPress={props.onToggle}
          size={68} class="play"
        />
        {isSeekable && (
          <CircleButton icon={FORWARD[seconds] ?? 'forward10'} label={t('tv_a11y_forward', seconds)} onPress={() => props.onSkip(1)} />
        )}
        {onNext && <CircleButton icon="next" label={t('tv_a11y_next_episode')} onPress={onNext} />}
      </div>
      <div class="below">
        <h2 dir="auto">{props.title}</h2>
        {isSeekable
          ? <Timeline state={state} step={seconds * 1000} onSeek={props.onSeek} />
          : props.isLive && <p class="clock">{t('tv_player_live')}</p>}
        <div class="options">
          {props.hasSubtitles && (
            <CircleButton icon="subtitles" size={44} label={t('tv_player_subtitles')} onPress={() => props.onMenu('SUBTITLES')} />
          )}
          {props.hasAudio && (
            <CircleButton icon="audio" size={44} label={t('tv_player_audio')} onPress={() => props.onMenu('AUDIO')} />
          )}
          <CircleButton icon="aspect" size={44} label={t('tv_a11y_aspect', props.aspect)} onPress={props.onAspect} />
          <CircleButton icon="info" size={44} label={t('tv_player_info')} onPress={props.onInfo} />
          {props.isLive && <p class="hint">{t('tv_player_hint_zap')}</p>}
        </div>
      </div>
    </div>
  )
}

function CircleButton({ icon, label, onPress, size = 52, class: name = '' }: {
  icon: IconName
  label: string
  onPress: () => void
  size?: number
  class?: string
}) {
  return (
    <div
      data-f tabIndex={-1} role="button" aria-label={label} class={`circle ${name}`} onClick={onPress}
      style={{ width: `${size / 10}rem`, height: `${size / 10}rem` }}
    >
      <Icon name={icon} size={size / 2} />
    </div>
  )
}

function Timeline({ state, step, onSeek }: { state: EngineState; step: number; onSeek: (position: number) => void }) {
  const { position, duration } = state
  const scrub = useMemo(() => new Scrub(step), [step])
  const [nudges, setNudges] = useState(0)
  const commit = () => {
    const target = scrub.commit()
    if (target !== null) onSeek(target)
  }
  const lane = useRemote<HTMLDivElement>((key) => {
    if (key !== 'left' && key !== 'right') return false
    scrub.nudge(key === 'left' ? -1 : 1, position, duration)
    setNudges((it) => it + 1)
    return true
  })
  useEffect(() => {
    if (!scrub.isPending) return
    const timer = setTimeout(() => {
      commit()
      setNudges((it) => it + 1)
    }, 500)
    return () => clearTimeout(timer)
  }, [nudges])
  scrub.settle(position)

  const share = (millis: number) => `${Math.max(0, Math.min(1, millis / duration)) * 100}%`
  const shown = scrub.target ?? position
  return (
    <>
      <div
        ref={lane} data-f tabIndex={-1} role="slider" class={`timeline-lane ${scrub.target === null ? '' : 'moving'}`}
        aria-label={t('tv_a11y_timeline')} aria-valuemin={0} aria-valuemax={duration} aria-valuenow={shown} onBlur={commit}
        onClick={(event) => {
          const lane = event.currentTarget.getBoundingClientRect()
          // OK on a remote is a click with no place of its own.
          if (event.detail > 0) onSeek(((event.clientX - lane.left) / lane.width) * duration)
        }}
      >
        <i class="whole" /><i class="marked" style={{ width: share(shown) }} /><i class="played" style={{ width: share(position) }} />
        <b style={{ left: share(shown) }} />
      </div>
      <p class="clock">{asClock(shown)} / {asClock(duration)}</p>
    </>
  )
}

// --- What a report needs (`PlaybackInfoOverlay.kt`) -----------------------------------------------------------

function Information({ state, isLive, settings }: { state: EngineState; isLive: boolean; settings: Settings }) {
  const { video } = state
  const unknown = t('player_info_unknown')
  const megabits = (rate: number | null | undefined) => (rate ? `${(rate / 1e6).toFixed(1)} Mbps` : unknown)
  const buffered = video?.bufferedMs ?? null
  const rows: readonly (readonly [StringId, string, boolean?])[] = [
    ['player_info_state', `${state.status} · ${t(state.wantsToPlay ? 'player_info_playing' : 'player_info_paused')}`],
    ['player_info_kind', t(isLive ? 'player_info_kind_live' : 'player_info_kind_vod')],
    ['player_info_position', asClock(state.position) + (state.duration > 0 ? ` / ${asClock(state.duration)}` : '')],
    ['player_info_buffered', buffered === null ? unknown : `${(buffered / 1000).toFixed(1)} s`, buffered !== null && buffered < 2000],
    ['player_info_buffer_setting', `${settings.bufferMode} · ${settings.maxBitrate ? megabits(settings.maxBitrate) : t('player_info_no_cap')}`],
    ['player_info_size', video?.width ? `${video.width}×${video.height}${video.frameRate ? ` @ ${video.frameRate.toFixed(2)} fps` : ''}` : unknown],
    ['player_info_codec', [video?.videoCodec, video?.audioCodec].filter(Boolean).join(' · ') || unknown],
    ['player_info_bitrate', megabits(video?.bitrate)],
    ['player_info_totals', video?.droppedFrames === null || !video ? unknown : `${unknown} · ${video.droppedFrames} · ${unknown}`],
    ['player_info_display', `${screen.width}×${screen.height}`],
  ]
  return (
    <div class="information">
      <b>{t('player_info_title', new Date().toTimeString().slice(0, 8))}</b>
      {rows.map(([label, value, isBad]) => <p key={label} class={isBad ? 'bad' : ''}>{t(label)}: {value}</p>)}
      {state.fault?.code && <p class="bad">{t('player_info_last_error')}: {state.fault.code}</p>}
    </div>
  )
}

/** The picture's own colours, for the bars beside it. A picture the page may not read gives none. */
function usePictureColours(host: { current: HTMLElement | null }, isWanted: boolean): Pools {
  const [pools, setPools] = useState<Pools>(null)
  useEffect(() => {
    if (!isWanted) return setPools(null)
    const canvas = document.createElement('canvas')
    canvas.width = 32
    canvas.height = 18
    const context = canvas.getContext('2d')
    const sample = () => {
      const video = host.current?.querySelector('video')
      if (!video || !context || !video.videoWidth) return
      const hasBars = Math.abs(video.videoWidth / video.videoHeight - window.innerWidth / window.innerHeight) > 0.02
      if (!hasBars) return setPools(null)
      try {
        context.drawImage(video, 0, 0, 32, 18)
        setPools(poolsOf(context.getImageData(0, 0, 32, 18).data))
      } catch {
        clearInterval(timer)
      }
    }
    const timer = setInterval(sample, 1000)
    return () => clearInterval(timer)
  }, [isWanted])
  return pools
}
