/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Library } from '../core/library'
import type { Channel, MediaKind } from '../core/model'
import { releaseYearIn } from '../core/titles'
import { useAmbientSink } from './artwork'
import { monthLabel, monthOf, watchedNote } from './dates'
import { shelf } from './home'
import { useClock, useLibrary, useTopics } from './hooks'
import type { Section } from './lists'
import { Column, Row, useExtent } from './lists'
import { useNavigation } from './navigation'
import { Chip, Message } from './parts'
import { Poster, POSTER, posterHeight, posterWidthFor, tileOf } from './poster'
import type { StringId } from './strings'
import { t } from './strings'

/** The two lists. Neither is part of the other, so a title can be on both, and each shows the other's mark on it. */
type List = 'favourites' | 'watched'

interface Filter {
  readonly list: List
  /** Null for everything. */
  readonly kind: MediaKind | null
}

const START: Filter = { list: 'favourites', kind: null }

/** What a list can be narrowed to. A channel has no end, so nobody has seen one. */
const KINDS: Readonly<Record<List, readonly MediaKind[]>> = { favourites: ['VOD', 'SERIES', 'LIVE'], watched: ['VOD', 'SERIES'] }
const LABELS: Readonly<Record<MediaKind, StringId>> = { LIVE: 'media_kind_live', VOD: 'media_kind_movies', SERIES: 'media_kind_series' }
const LIST_LEAD = 16
const ROOM_FOR_ROWS = 340

/** Still there when the tab is left and opened again, for the profile that chose it. */
let kept: { readonly profile: number | null; readonly filter: Filter } = { profile: null, filter: START }

/** My List: what the viewer keeps near, and what they have seen (FEAT-054). `TvMyListScreen.kt`. */
export function MyListTab() {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  const version = useTopics('favourites', 'watched', 'catalogue', 'profiles')
  const profile = library.profiles.active()?.id ?? null
  const [filter, setFilter] = useState(() => (kept.profile === profile ? kept.filter : START))
  useEffect(() => { kept = { profile, filter } }, [profile, filter])
  useEffect(() => {
    ambient({ kind: 'drift' })
    return () => ambient({ kind: 'none' })
  }, [])

  const view = useRef<HTMLDivElement>(null)
  const width = posterWidthFor(useExtent(view, 'offsetHeight', ROOM_FOR_ROWS) - POSTER.caption)
  const groups = useMemo(() => groupsOf(library, filter, Date.now()), [library, version, filter])
  const sections = useMemo<Section[]>(() => {
    const height = posterHeight(width, true)
    return groups.map(({ key, title, channels }) => shelf(key, title, height, () => (
      <Row
        count={channels.length} itemWidth={width + POSTER.sides} height={height} memory={`my-list-${filter.list}-${key}`}
        keyOf={(i) => (channels[i] as Channel).key}
        render={(i) => (
          <Kept
            channel={channels[i] as Channel} list={filter.list} width={width}
            onPress={() => navigation.open(channels, i, filter.list === 'favourites' ? 'FAVOURITE' : 'ROW')}
          />
        )}
      />
    )))
  }, [groups, width, navigation])

  return (
    <div class="my-list">
      <div class="my-list-chips" data-group>
        {(Object.keys(KINDS) as List[]).map((list) => (
          <Chip
            key={list} label={t(`my_list_${list}`)} selected={list === filter.list} first={list === filter.list}
            // From its beginning: what was picked was about the list that is being left.
            onPress={() => setFilter((it) => (it.list === list ? it : { list, kind: null }))}
          />
        ))}
        <i />
        {[null, ...KINDS[filter.list]].map((kind) => (
          <Chip
            key={kind ?? 'all'} label={t(kind ? LABELS[kind] : 'my_list_all')} selected={kind === filter.kind}
            onPress={() => setFilter((it) => ({ ...it, kind }))}
          />
        ))}
      </div>
      <div ref={view} class="results">
        {!library.sources.active() ? <Message>{t('tv_no_source')}</Message>
          : sections.length
            ? <Column key={`${filter.list}-${filter.kind}`} sections={sections} memory={`my-list-${filter.list}-${filter.kind}`} lead={LIST_LEAD} />
            : <Message>{t(emptyText(filter))}</Message>}
      </div>
    </div>
  )
}

/** What an empty list says: how something gets onto it. */
function emptyText({ list, kind }: Filter): StringId {
  if (list === 'watched') return 'my_list_watched_empty'
  return kind === 'LIVE' ? 'my_list_channels_empty' : 'my_list_favourites_empty'
}

interface Group {
  readonly key: string
  readonly title: string
  readonly channels: readonly Channel[]
}

/** Favourites by what they are. What has been seen by when, the latest first, as it arrives. */
export function groupsOf({ catalogue, seen }: Library, { list, kind }: Filter, now: number): readonly Group[] {
  if (list === 'favourites') {
    const all = catalogue.favourites()
    return KINDS.favourites.flatMap((each) => {
      const channels = kind === null || kind === each ? all.filter((it) => it.kind === each) : []
      return channels.length ? [{ key: each, title: t(LABELS[each]), channels }] : []
    })
  }
  const months = new Map<number, { title: string; channels: Channel[] }>()
  for (const { channel, at } of seen.list()) {
    if (kind !== null && kind !== channel.kind) continue
    const held = months.get(monthOf(at))
    if (held) held.channels.push(channel)
    else months.set(monthOf(at), { title: monthLabel(at, now), channels: [channel] })
  }
  return [...months].map(([month, it]) => ({ key: String(month), ...it }))
}

/** One thing kept, with a line about what its list is about, and the other list's mark when it is on that too. */
function Kept({ channel, list, width, onPress }: { channel: Channel; list: List; width: number; onPress: () => void }) {
  const { catalogue, seen } = useLibrary()
  const onNow = useOnNow(channel)
  const at = channel.kind === 'LIVE' ? null : seen.at(channel)
  const mark = list === 'watched' ? catalogue.isFavourite(channel) && 'favourite' : at !== null && 'seen'
  const caption = list === 'watched' ? at !== null && watchedNote(at)
    : channel.kind === 'LIVE' ? onNow : releaseYearIn(channel.name)?.toString()
  return <Poster tile={tileOf(channel)} width={width} onPress={onPress} caption={caption || null} showCaption mark={mark || null} />
}

/**
 * What a favourite channel is showing. Asked for here, where the catalogue does not ask: this list shows it, and is as
 * long as somebody made it by hand.
 */
function useOnNow(channel: Channel): string | null {
  const { guide } = useLibrary()
  const isLive = channel.kind === 'LIVE'
  useTopics(...(isLive ? ['guide' as const] : []))
  const now = useClock(30_000)
  useEffect(() => { if (isLive) void guide.refresh(channel) }, [channel.key])
  return isLive ? guide.nowNext(channel).find((it) => it.start <= now && now < it.end)?.title ?? null : null
}
