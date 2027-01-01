/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useRef, useState } from 'preact/hooks'
import type { AppTab, Profile } from '../core/model'
import { Backdrop, BackdropContext } from './artwork'
import { BackButton } from './back'
import { Avatar, Mark, Wordmark } from './brand'
import { CatalogueTab } from './catalogue'
import { Home } from './home'
import { useLibrary, useRemote, useSettled, useTopics } from './hooks'
import { Icon } from './icons'
import { LiveTab } from './live'
import { MyListTab } from './my-list'
import { useNavigation } from './navigation'
import { focus, focusFirst } from './remote'
import { SearchTab } from './search'
import type { StringId } from './strings'
import { t } from './strings'

/** `TvTab.kt`. Home and Search cannot be hidden. */
const tabs: readonly { id: Tab; label: StringId; hides?: AppTab }[] = [
  { id: 'home', label: 'tv_tab_for_you' },
  { id: 'search', label: 'tv_tab_search' },
  { id: 'live', label: 'tv_tab_live', hides: 'LIVE' },
  { id: 'films', label: 'tv_tab_movies', hides: 'MOVIES' },
  { id: 'series', label: 'tv_tab_series', hides: 'SERIES' },
  { id: 'favourites', label: 'tv_tab_my_list', hides: 'FAVOURITES' },
]
type Tab = 'home' | 'search' | 'live' | 'films' | 'series' | 'favourites'

const EXIT_WINDOW_MILLIS = 3000

/** The bar and what is under it: `TvShell` in `TvApp.kt`. */
export function Shell({ profile, onSwitchProfile, onExit }: {
  profile: Profile
  onSwitchProfile: () => void
  onExit: (() => void) | null
}) {
  const library = useLibrary()
  const navigation = useNavigation()
  useTopics('settings')
  const [selected, setSelected] = useState<Tab>('home')
  const [backdrop, setBackdrop] = useState<readonly string[]>([])
  const [isExitArmed, setExitArmed] = useState(false)
  const content = useRef<HTMLDivElement>(null)
  const bar = useRef<HTMLDivElement>(null)
  const hidden = library.settings.current().hiddenTabs
  const visible = tabs.filter((it) => !it.hides || !hidden.includes(it.hides))
  const tab = visible.some((it) => it.id === selected) ? selected : 'home'
  // Holding an arrow runs along the bar faster than a television can draw what is under each tab.
  const drawn = useSettled(tab, 120)

  useEffect(() => {
    if (!isExitArmed) return
    const timer = setTimeout(() => setExitArmed(false), EXIT_WINDOW_MILLIS)
    return () => clearTimeout(timer)
  }, [isExitArmed])

  // `TvBackKeys.kt`: to Home first, then a warning, then out.
  const shell = useRemote<HTMLDivElement>((key) => {
    if (key !== 'back') return false
    if (tab !== 'home') {
      setSelected('home')
      if (bar.current) focus(bar.current)
    } else if (onExit) {
      if (isExitArmed) onExit()
      else setExitArmed(true)
    }
    return true
  })
  const enterContent = () => { if (content.current) focusFirst(content.current) }

  return (
    <div ref={shell} class={`shell tab-${drawn}`}>
      {drawn !== 'home' && <Backdrop urls={backdrop} />}
      <BackdropContext.Provider value={setBackdrop}>
        <div ref={content} class="content" key={drawn}>
          {drawn === 'home' ? <Home /> : drawn === 'search' ? <SearchTab /> : drawn === 'live' ? <LiveTab />
            : drawn === 'favourites' ? <MyListTab /> : <CatalogueTab kind={drawn === 'films' ? 'VOD' : 'SERIES'} />}
        </div>
      </BackdropContext.Provider>
      <TopBar
        barRef={bar} tabs={visible} selected={tab} profile={profile} onSelect={setSelected} onEnterContent={enterContent}
        onOpenSettings={() => navigation.push({ kind: 'settings' })} onSwitchProfile={onSwitchProfile}
      />
      {tab !== 'home' && <BackButton />}
      {isExitArmed && <p class="exit-notice">{t('tv_back_again_to_close')}</p>}
    </div>
  )
}

type Spot = 'tabs' | 'gear' | 'profile'

/** One stop for the focus, that moves along itself (`TvBarKeys.kt`). */
function TopBar({ barRef, tabs, selected, profile, onSelect, onEnterContent, onOpenSettings, onSwitchProfile }: {
  barRef: { current: HTMLDivElement | null }
  tabs: readonly { id: Tab; label: StringId }[]
  selected: Tab
  profile: Profile
  onSelect: (tab: Tab) => void
  onEnterContent: () => void
  onOpenSettings: () => void
  onSwitchProfile: () => void
}) {
  const [spot, setSpot] = useState<Spot>('tabs')
  const [pill, setPill] = useState({ left: 0, width: 0 })
  const labels = useRef<HTMLDivElement>(null)
  const index = Math.max(0, tabs.findIndex((it) => it.id === selected))
  useEffect(() => {
    const place = () => {
      const label = labels.current?.children[index + 1] as HTMLElement | undefined
      if (label) setPill({ left: label.offsetLeft, width: label.offsetWidth })
    }
    place()
    // The tabs are measured again once their own letters have arrived.
    void document.fonts?.ready.then(place)
    window.addEventListener('resize', place)
    return () => window.removeEventListener('resize', place)
  }, [index, tabs.length])

  const act = () => (spot === 'gear' ? onOpenSettings() : spot === 'profile' ? onSwitchProfile() : onEnterContent())
  const ref = useRemote<HTMLDivElement>((key) => {
    if (key === 'left') {
      if (spot === 'profile') setSpot('gear')
      else if (spot === 'gear') setSpot('tabs')
      else if (index > 0) onSelect((tabs[index - 1] as { id: Tab }).id)
      return true
    }
    if (key === 'right') {
      if (spot === 'gear') setSpot('profile')
      else if (spot === 'tabs') {
        if (index < tabs.length - 1) onSelect((tabs[index + 1] as { id: Tab }).id)
        else setSpot('gear')
      }
      return true
    }
    if (key === 'down') {
      setSpot('tabs')
      onEnterContent()
      return true
    }
    return key === 'up'
  })
  const at = (name: Spot) => (spot === name ? 'at' : '')
  const tap = (action: () => void) => (event: Event) => {
    event.stopPropagation()
    action()
  }
  return (
    <div class="top-bar">
      <div
        ref={(element) => { ref.current = element; barRef.current = element }}
        data-f data-first tabIndex={-1} class="bar" onClick={act} role="tablist"
      >
        <div class="lockup"><Mark size={30} /><Wordmark height={26} /></div>
        <div ref={labels} class={`tabs ${at('tabs')}`}>
          <i class="pill" style={{ transform: `translateX(${pill.left}px)`, width: `${pill.width}px` }} />
          {tabs.map((tab, i) => (
            <span key={tab.id} role="tab" aria-selected={i === index} class={i === index ? 'selected' : ''}
              onClick={tap(() => { setSpot('tabs'); onSelect(tab.id) })}>{t(tab.label)}</span>
          ))}
        </div>
        <span class={`gear ${at('gear')}`} aria-label={t('tv_settings')} onClick={tap(onOpenSettings)}><Icon name="settings" /></span>
        <span class={`who ${at('profile')}`} aria-label={profile.name} onClick={tap(onSwitchProfile)}>
          <Avatar name={profile.name} avatar={profile.avatar} size={32} />
        </span>
      </div>
    </div>
  )
}
