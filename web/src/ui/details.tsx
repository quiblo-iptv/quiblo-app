/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks'
import type { MetadataRefresh } from '../core/library'
import type { Channel, TitleMetadata, TitleVersion } from '../core/model'
import { cleanedForDisplay } from '../core/titles'
import { Artwork } from './artwork'
import { watchedLine } from './dates'
import { useAsync, useLibrary } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import { Glow } from './pages'
import { Chip } from './parts'
import type { StringId } from './strings'
import { t } from './strings'

/** What a film's page and a series' page share: `TvDetailParts.kt`. */

export function DetailHeader({ urls, title, facts, overview, isWaiting, metadata, children }: {
  urls: readonly (string | null | undefined)[]
  title: string
  facts: readonly (string | null | undefined)[]
  overview: string | null
  /** Something may still be found to say about it. */
  isWaiting: boolean
  metadata: TitleMetadata | null
  children: ComponentChildren
}) {
  const known = facts.filter(Boolean)
  return (
    <div class="detail">
      <div class="art"><Artwork urls={urls} /></div>
      <div class="detail-text">
        <h1 dir="auto">{cleanedForDisplay(title)}</h1>
        {known.length > 0 && <p class="detail-facts">{known.join('  ·  ')}</p>}
        {overview ? <p class="overview" dir="auto">{overview}</p> : isWaiting && <p class="overview waiting">…</p>}
        {metadata?.author && (
          <p class="people">{metadata.authorLabel === 'CREATOR' ? 'Creator' : 'Director'}: {metadata.author}</p>
        )}
        {metadata && metadata.topCast.length > 0 && <p class="people cast">{metadata.topCast.join(', ')}</p>}
        {children}
      </div>
    </div>
  )
}

/** With [label] it says what it does, and without it the picture has to. */
export function DetailButton({ icon, label, name, primary, first, onPress }: {
  icon?: IconName
  label?: string
  name?: string
  primary?: boolean
  first?: boolean
  onPress: () => void
}) {
  return (
    <div
      data-f data-first={first || undefined} tabIndex={-1} role="button" aria-label={name ?? label} onClick={onPress}
      class={`detail-button ${label ? 'worded' : ''} ${primary ? 'primary' : ''}`}
    >
      {icon && <Icon name={icon} size={20} />}{label && <span dir="auto">{label}</span>}
      {primary && <Glow radius={10} intensity={0.34} />}
    </div>
  )
}

export function FavouriteButton({ channel }: { channel: Channel }) {
  const { catalogue } = useLibrary()
  const isFavourite = catalogue.isFavourite(channel)
  return (
    <DetailButton
      icon={isFavourite ? 'heart' : 'heartOutline'} name={t(isFavourite ? 'tv_detail_unfavourite' : 'tv_detail_favourite')}
      onPress={() => void catalogue.toggleFavourite(channel)}
    />
  )
}

/** Whether a page's title has been seen, and what pressing the eye has just done. */
export interface Seen {
  /** When, or null. */
  readonly at: number | null
  readonly said: StringId | null
  toggle(): void
  /** Whatever was being said is over. */
  hush(): void
}

/** How long it says so. Android's own (`WatchedMarks.kt`). */
const NOTICE_MILLIS = 6000

export function useSeen(channel: Channel): Seen {
  const { seen } = useLibrary()
  const [said, setSaid] = useState<StringId | null>(null)
  useEffect(() => {
    if (!said) return
    const timer = setTimeout(() => setSaid(null), NOTICE_MILLIS)
    return () => clearTimeout(timer)
  }, [said])
  return {
    at: seen.at(channel),
    said,
    toggle: () => void seen.toggle(channel).then(({ removed }) => setSaid(removed.length ? 'watched_removed' : 'watched_moved')),
    hush: () => setSaid(null),
  }
}

/** "I've seen this", beside the heart and as independent of it as the heart is of everything else (FEAT-054). */
export function SeenButton({ seen }: { seen: Seen }) {
  const isSeen = seen.at !== null
  return <DetailButton icon={isSeen ? 'eye' : 'eyeOutline'} name={t(isSeen ? 'watched_unmark' : 'watched_mark')} onPress={seen.toggle} />
}

/**
 * A title's buttons, with the day it was seen above them and a line below that names the one the remote is on
 * (`DetailActions` in `TvDetailParts.kt`).
 *
 * All but the first are pictures, and with the eye there are two of them that keep the title in a list. From a sofa
 * nobody finds out which is which by pressing. The line is also where the eye's answer goes: most of what pressing it
 * does happens on another tab. It has its height whether or not it says anything, or the page would move under the
 * remote.
 */
export function Actions({ seen, children }: { seen: Seen; children: ComponentChildren }) {
  const box = useRef<HTMLDivElement>(null)
  const [name, setName] = useState('')
  const read = () => {
    const at = document.activeElement
    const isPicture = box.current?.contains(at) && !at?.classList.contains('worded')
    setName((isPicture && at?.getAttribute('aria-label')) || '')
  }
  // After each drawing as well, because pressing a button renames it without the remote having gone anywhere.
  useLayoutEffect(read)
  return (
    <>
      {seen.at !== null && <p class="seen-line"><Icon name="eye" size={18} />{watchedLine(seen.at)}</p>}
      <div ref={box} class="detail-buttons" onFocusIn={() => { seen.hush(); read() }} onFocusOut={() => setName('')}>{children}</div>
      <p class={`action-line ${seen.said ? 'said' : ''}`} role="status">{seen.said ? t(seen.said) : name}</p>
    </>
  )
}

/** Pressing the one that is lit takes the opinion back. */
export function OpinionButtons({ channel }: { channel: Channel }) {
  const { titles } = useLibrary()
  const opinion = titles.opinion(channel.name)
  const rate = (wanted: 'UP' | 'DOWN') =>
    void titles.setOpinion(channel.name, channel.kind, opinion === wanted ? 'NONE' : wanted)
  return (
    <>
      <DetailButton
        icon={opinion === 'UP' ? 'thumbUp' : 'thumbUpOutline'} name={t(opinion === 'UP' ? 'tv_detail_liked' : 'tv_detail_like')}
        onPress={() => rate('UP')}
      />
      <DetailButton
        icon={opinion === 'DOWN' ? 'thumbDown' : 'thumbDownOutline'}
        name={t(opinion === 'DOWN' ? 'tv_detail_disliked' : 'tv_detail_dislike')} onPress={() => rate('DOWN')}
      />
    </>
  )
}

export function Versions({ versions, shownKey, onSelect }: {
  versions: readonly TitleVersion[]
  shownKey: string
  onSelect: (channel: Channel) => void
}) {
  if (versions.length < 2) return null
  return (
    <div class="versions">
      <p>{t('tv_detail_versions')}</p>
      <div class="chips" data-group>
        {versions.map(({ channel, label }) => (
          <Chip key={channel.key} label={label} selected={channel.key === shownKey} onPress={() => onSelect(channel)} />
        ))}
      </div>
    </div>
  )
}

export interface Enriched {
  readonly metadata: TitleMetadata | null
  readonly isAsking: boolean
  readonly outcome: MetadataRefresh | null
  readonly refresh: () => void
}

/** What The Movie Database says about a page's title, and the button that asks it again. */
export function useEnriched(channel: Channel): Enriched {
  const { titles } = useLibrary()
  const held = titles.cached(channel.name, channel.kind)
  const { value, settled } = useAsync(() => titles.metadata(channel.name, channel.kind), [channel.key])
  const [asking, setAsking] = useState<string | null>(null)
  const [outcome, setOutcome] = useState<{ key: string; value: MetadataRefresh } | null>(null)
  return {
    metadata: held ?? value,
    isAsking: asking === channel.key || (!held && !settled && titles.hasKey),
    outcome: outcome?.key === channel.key ? outcome.value : null,
    refresh: () => {
      if (asking) return
      const { key } = channel
      setAsking(key)
      setOutcome(null)
      titles.refreshMetadata(channel.name, channel.kind).then((result) => {
        setAsking(null)
        setOutcome({ key, value: result })
      })
    },
  }
}

export function RefreshButton({ enriched }: { enriched: Enriched }) {
  const { titles } = useLibrary()
  if (!titles.hasKey) return null
  return (
    <DetailButton
      icon="refresh" name={t(enriched.isAsking ? 'tv_detail_refresh_working' : 'tv_detail_refresh')} onPress={enriched.refresh}
    />
  )
}

const OUTCOMES = {
  'updated': 'tv_detail_refresh_updated',
  'no-match': 'tv_detail_refresh_no_match',
  'rate-limited': 'tv_detail_refresh_rate_limited',
  'key-rejected': 'tv_detail_refresh_key_rejected',
  'unavailable': 'tv_detail_refresh_unavailable',
} as const

export function RefreshOutcomeLine({ outcome }: { outcome: MetadataRefresh | null }) {
  if (!outcome) return null
  const isRefused = outcome !== 'updated' && outcome !== 'no-match'
  return <p class={`outcome ${isRefused ? 'refused' : ''}`} role="status">{t(OUTCOMES[outcome])}</p>
}

/** `RuntimeLabel.kt`: never "0m", which is not a length anybody wants to read. */
export function runtimeLabel(seconds: number | null | undefined): string | null {
  if (!seconds || seconds <= 0) return null
  const total = Math.max(1, Math.floor(seconds / 60))
  const hours = Math.floor(total / 60)
  const minutes = total % 60
  if (!hours) return t('runtime_minutes', minutes)
  return minutes ? t('runtime_hours_minutes', hours, minutes) : t('runtime_hours', hours)
}

export const ratingLabel = (rating: number | null | undefined) => (rating ? `★ ${rating.toFixed(1)}` : null)
