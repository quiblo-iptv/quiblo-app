/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Channel, Profile, WatchOrigin } from '../core/model'
import type { PlayRequest } from '../platform/platform'
import type { Ambient } from './artwork'
import { AmbientBackdrop, AmbientContext } from './artwork'
import { Splash } from './brand'
import { Consent, needsConsent } from './consent'
import { FilmScreen } from './film'
import { Frame } from './frame'
import type { App as AppServices } from './hooks'
import { AppContext, useLibrary, usePlatform, useTopics } from './hooks'
import { forgetPlaces } from './lists'
import type { Navigation, Overlay } from './navigation'
import { NavigationContext, overlayFor } from './navigation'
import { PhoneRemoteScreen } from './phone'
import { PickScreen } from './pick'
import { PlayerScreen } from './player'
import { ProfileScreen } from './profiles'
import { focus, focusFirst, listen } from './remote'
import { RemoteAppScreen } from './remote-app'
import { SeriesScreen } from './series'
import { SettingsScreen } from './settings'
import { Shell } from './shell'
import { SourcesScreen } from './sources'
import { hush } from './sting'
import { UpdatePrompt } from './update'

/** The app: splash, terms, who is watching, and then the tabs with whatever is open on top of them (`TvApp.kt`). */
export function App(services: AppServices) {
  const { library, platform, storage, receiver } = services
  const [isOpen, setOpen] = useState(false)
  const [asksConsent, setAsksConsent] = useState(false)
  const [hasSplash, setSplash] = useState(true)
  useEffect(() => {
    Promise.all([library.open(), needsConsent(storage)]).then(([, needed]) => {
      setAsksConsent(needed)
      setOpen(true)
    })
    // Before anybody is chosen: the remote is how somebody is.
    void receiver?.start()
    return listen((event) => platform.remoteKey(event), () => {})
  }, [])
  return (
    <AppContext.Provider value={services}>
      {isOpen && (
        <div class={`room ${hasSplash ? 'waiting' : ''}`}>
          {asksConsent ? <Consent onAccepted={() => setAsksConsent(false)} /> : <BehindConsent />}
        </div>
      )}
      {hasSplash && <Splash version={__VERSION__} ready={isOpen} onDone={() => setSplash(false)} />}
      {platform.frame && <Frame frame={platform.frame} />}
    </AppContext.Provider>
  )
}

function BehindConsent() {
  const library = useLibrary()
  useTopics('profiles')
  const profile = library.profiles.active()
  useEffect(() => forgetPlaces(), [profile?.id])
  if (!profile) return <div class="layer" data-layer><ProfileScreen /><UpdatePrompt /></div>
  return <Signed key={profile.id} profile={profile} />
}

function Signed({ profile }: { profile: Profile }) {
  const library = useLibrary()
  const platform = usePlatform()
  const [stack, setStack] = useState<readonly Overlay[]>([])
  const [ambient, setAmbient] = useState<Ambient>({ kind: 'none' })
  const top = stack[stack.length - 1]
  const isPlaying = top?.kind === 'playing'

  // A stale playlist is brought up to date at launch and on coming back, and never under a film.
  const playing = useRef(isPlaying)
  playing.current = isPlaying
  useEffect(() => {
    void library.sources.refreshStale()
    const onShown = () => {
      if (!document.hidden && !playing.current) void library.sources.refreshStale()
    }
    document.addEventListener('visibilitychange', onShown)
    return () => document.removeEventListener('visibilitychange', onShown)
  }, [library])

  const returned = useRef<PlayRequest | null>(null)
  const navigation = useMemo<Navigation>(() => {
    const push = (overlay: Overlay) => {
      if (overlay.kind === 'playing') hush()
      setStack((it) => [...it, overlay])
    }
    return {
      push,
      pop: () => setStack((it) => {
        const left = it[it.length - 1]
        returned.current = left?.kind === 'playing' ? left.request : null
        return it.slice(0, -1)
      }),
      returned,
      replaceTop: (overlay) => setStack((it) => [...it.slice(0, -1), overlay]),
      open: (items: readonly Channel[], index: number, origin: WatchOrigin) => {
        const overlay = overlayFor(items, index, origin)
        if (overlay) push(overlay)
      },
    }
  }, [])
  const switchProfile = useCallback(() => void library.profiles.signOut(), [library])
  const exit = platform.exit && (() => void library.profiles.signOut().then(() => platform.exit?.()))

  return (
    <NavigationContext.Provider value={navigation}>
      <AmbientContext.Provider value={setAmbient}>
        {!isPlaying && <AmbientBackdrop ambient={ambient} />}
        <Layer isTop={!top}>
          <Shell profile={profile} onSwitchProfile={switchProfile} onExit={exit ?? null} />
        </Layer>
        {stack.map((overlay, i) => (
          <Layer key={i} isTop={i === stack.length - 1} isBare={overlay.kind === 'playing'}>
            <OverlayScreen overlay={overlay} />
          </Layer>
        ))}
        {!isPlaying && <UpdatePrompt />}
      </AmbientContext.Provider>
    </NavigationContext.Provider>
  )
}

function OverlayScreen({ overlay }: { overlay: Overlay }) {
  switch (overlay.kind) {
    case 'playing': return <PlayerScreen request={overlay.request} />
    case 'film': return <FilmScreen channel={overlay.channel} origin={overlay.origin} />
    case 'series': return <SeriesScreen channel={overlay.channel} origin={overlay.origin} />
    case 'pick': return <PickScreen of={overlay.of} />
    case 'settings': return <SettingsScreen />
    case 'sources': return <SourcesScreen />
    case 'phone': return <PhoneRemoteScreen />
    case 'remote-app': return <RemoteAppScreen />
  }
}

/**
 * One screen in the pile. What is covered stays where it is and is not drawn, so that Back finds it as it was
 * left, the focus included: what `TvReturnCursor` and `TvReturnSignal` take two files to do on Android.
 */
function Layer({ isTop, isBare = false, children }: { isTop: boolean; isBare?: boolean; children: ComponentChildren }) {
  const layer = useRef<HTMLDivElement>(null)
  const last = useRef<HTMLElement | null>(null)
  useLayoutEffect(() => {
    if (!isTop || !layer.current) return
    if (last.current && layer.current.contains(last.current)) focus(last.current)
    else if (!layer.current.contains(document.activeElement)) focusFirst(layer.current)
  }, [isTop])
  return (
    <div
      ref={layer} class={`layer ${isBare ? 'bare' : ''}`} data-layer style={isTop ? {} : { display: 'none' }}
      onFocusIn={(event) => { last.current = event.target as HTMLElement }}
    >
      {children}
    </div>
  )
}
