/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { memo } from 'preact/compat'
import { useEffect, useState } from 'preact/hooks'
import type { Channel, HistoryEntry, MediaKind, TitleMetadata } from '../core/model'
import { cleanedForDisplay } from '../core/titles'
import { Artwork, useAmbientSink } from './artwork'
import { useLibrary, useLongPress } from './hooks'
import { Icon } from './icons'
import { useFocusedTile } from './lists'
import { RatingBadge } from './parts'
import { t } from './strings'
import { rem } from './units'

/** A film, a series, or a popular title this provider does not carry (`TvTile`). */
export interface Tile {
  readonly key: string
  readonly name: string
  readonly kind: MediaKind
  readonly artworkUrl: string | null
  /** Null for a title that cannot be played here. */
  readonly channel: Channel | null
}

export const tileOf = (channel: Channel): Tile =>
  ({ key: channel.key, name: channel.name, kind: channel.kind, artworkUrl: channel.logoUrl, channel })

/** The room a poster takes around its picture, in dp: the growth when focused, and the name below. */
export const POSTER = { width: 150, gridWidth: 120, sides: 20, ends: 28, name: 32, caption: 17, gutter: 60 }
export const posterHeight = (width: number, hasCaption = false) =>
  width * 1.5 + POSTER.ends + POSTER.name + (hasCaption ? POSTER.caption : 0)

/**
 * How wide a poster may be for its whole row to fit in this height: `posterWidthFor`. For Search, where the field and
 * its strip are above the rows, and a poster of the usual size had its name below the edge of the screen.
 */
export const posterWidthFor = (available: number) =>
  Math.min(POSTER.width, Math.max(SMALLEST_WIDTH, (available - ROW_WITHOUT_ART) / 1.5))
const SMALLEST_WIDTH = 100
const ROW_WITHOUT_ART = 118

/** What The Movie Database has on a title on the screen: what is held at once, and the rest when it has settled there. */
export function useMetadata(channel: Channel | null, delay = 350): TitleMetadata | null {
  const { titles } = useLibrary()
  const held = channel ? titles.cached(channel.name, channel.kind) : null
  const [asked, setAsked] = useState<{ key: string; value: TitleMetadata | null } | null>(null)
  useEffect(() => {
    if (!channel || held || !titles.hasKey || channel.kind === 'LIVE') return
    let isCurrent = true
    const timer = setTimeout(() => {
      titles.metadata(channel.name, channel.kind).then((value) => isCurrent && setAsked({ key: channel.key, value }))
    }, delay)
    return () => {
      isCurrent = false
      clearTimeout(timer)
    }
  }, [channel?.key, held === null])
  return held ?? (asked && asked.key === channel?.key ? asked.value : null)
}

export function kindLabel(kind: MediaKind): string | null {
  return kind === 'VOD' ? t('tv_kind_movie') : kind === 'SERIES' ? t('tv_kind_series') : null
}

export interface PosterProps {
  readonly tile: Tile
  readonly width: number
  readonly onPress: () => void
  readonly rank?: number | null
  readonly caption?: string | null
  readonly showCaption?: boolean
  readonly showKind?: boolean
  readonly mark?: TileMark | null
  readonly first?: boolean
}

/**
 * What else a tile in My List is: kept as well as seen, or seen as well as kept (`TvTileMark`). Only ever the other
 * list's: every tile under Watched has been seen, and an eye on each of them says what the screen has said once.
 */
export type TileMark = 'favourite' | 'seen'

export const Poster = memo(function Poster(props: PosterProps) {
  const { tile, width, onPress, rank = null, caption, showCaption, showKind, mark, first } = props
  const metadata = useMetadata(tile.channel)
  const ambient = useAmbientSink()
  const focusedTile = useFocusedTile()
  const isPlayable = tile.channel !== null
  const badge = !isPlayable ? t('tv_unavailable') : showKind ? kindLabel(tile.kind) : null
  return (
    <div class={`poster ${isPlayable ? '' : 'unavailable'}`}>
      {rank !== null && <b class={`rank ${rank > 9 ? 'two' : ''}`} data-rank={rank} aria-hidden="true">{rank}</b>}
      <div
        data-f data-grow="1.1" data-first={first || undefined} tabIndex={-1} role="button" aria-label={tile.name}
        class="tile" onClick={onPress}
        onFocus={() => {
          ambient({ kind: 'artwork', url: tile.artworkUrl ?? metadata?.posterUrl ?? null })
          focusedTile(tile.key)
        }}
      >
        <div class="lift" style={{ width: rem(width) }}>
          <div class="art" style={{ height: rem(width * 1.5) }}>
            <Artwork urls={[tile.artworkUrl, metadata?.posterUrl]} fit={tile.kind === 'LIVE' ? 'contain' : 'cover'} />
            {metadata?.rating ? <RatingBadge rating={metadata.rating} /> : null}
            {badge && <span class="badge kind">{badge}</span>}
            {mark && (
              <span class="mark-badge" role="img" aria-label={t(mark === 'seen' ? 'my_list_seen_badge' : 'browse_favorite')}>
                <Icon name={mark === 'seen' ? 'eye' : 'heart'} size={16} />
              </span>
            )}
          </div>
          <p class="name" dir="auto">{cleanedForDisplay(tile.name)}</p>
          {showCaption && <p class="caption" dir="auto">{caption ?? ''}</p>}
        </div>
      </div>
    </div>
  )
})

/** Something half watched (`TvContinueWatchingRow.kt`). Held, it offers to forget it; pressed again, it does. */
export const ContinueTile = memo(function ContinueTile({ entry, onPress, onRemove }: {
  entry: HistoryEntry
  onPress: () => void
  onRemove: () => void
}) {
  const library = useLibrary()
  const [isArmed, setArmed] = useState(false)
  const ambient = useAmbientSink()
  const ref = useLongPress<HTMLDivElement>(() => setArmed(true))
  const channel = library.catalogue.find(entry.sourceId, entry.seriesKey ?? entry.key)
  const metadata = useMetadata(channel)
  const art = [entry.artworkUrl, channel?.logoUrl, metadata?.backdropUrl, metadata?.posterUrl]
  return (
    <div
      ref={ref} data-f data-long data-grow="1.08" tabIndex={-1} role="button" aria-label={entry.title} class="tile wide"
      onClick={() => {
        if (!isArmed) return onPress()
        setArmed(false)
        onRemove()
      }}
      onBlur={() => setArmed(false)}
      onFocus={() => ambient({ kind: 'artwork', url: art.find(Boolean) ?? null })}
    >
      <div class="lift">
        <div class="art">
          <Artwork urls={art} />
          {entry.duration > 0 && (
            <div class="progress"><i style={{ width: `${Math.min(100, (entry.position / entry.duration) * 100)}%` }} /></div>
          )}
        </div>
        <p class={`name ${isArmed ? 'armed' : ''}`} dir="auto">{isArmed ? t('tv_continue_remove_confirm') : entry.title}</p>
        <p class="caption">
          {entry.season !== null && entry.episode !== null ? t('tv_series_episode_number', entry.season, entry.episode) : ''}
        </p>
      </div>
    </div>
  )
})
