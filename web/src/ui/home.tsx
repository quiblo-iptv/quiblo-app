/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useMemo, useState } from 'preact/hooks'
import type { FeaturedTitle } from '../core/library'
import type { Channel, FeedEntry, FeedRowId } from '../core/model'
import { cleanedForDisplay } from '../core/titles'
import { Artwork, useAmbientSink } from './artwork'
import { Mark } from './brand'
import { useAsync, useLibrary, useRemote, useTopics } from './hooks'
import type { Section } from './lists'
import { Column, Row } from './lists'
import type { PickKind } from './navigation'
import { useNavigation } from './navigation'
import { ActionButton, IconButton, Message, RatingBadge, Spinner } from './parts'
import type { Tile } from './poster'
import { ContinueTile, Poster, POSTER, posterHeight, tileOf } from './poster'
import type { StringId } from './strings'
import { t } from './strings'

/** Home: `TvForYouScreen.kt`. */
export function Home() {
  const library = useLibrary()
  const navigation = useNavigation()
  const version = useTopics('catalogue', 'categories', 'feeds', 'history', 'sources', 'settings', 'profiles')
  const [shuffle, setShuffle] = useState(0)
  const [pressedUnavailable, setPressedUnavailable] = useState<string | null>(null)
  const isEmpty = library.catalogue.isEmpty('VOD') && library.catalogue.isEmpty('SERIES')
  const featured = useAsync(() => library.titles.featured(shuffle), [library, shuffle, isEmpty])
  // The last five stay while five others are looked for.
  const [slides, setSlides] = useState<readonly FeaturedTitle[]>([])
  useEffect(() => { if (featured.value) setSlides(featured.value) }, [featured.value])
  useEffect(() => { void library.titles.refreshFeeds() }, [library, isEmpty])

  const sections = useMemo(() => {
    const list: Section[] = []
    if (slides.length) {
      list.push({ key: 'hero', height: HERO_HEIGHT, fromTop: true, render: () => <Hero slides={slides} onRefresh={() => setShuffle((it) => it + 1)} /> })
    }
    const history = library.history.continueWatching(['VOD', 'SERIES'])
    if (history.length) list.push(continueSection(history, library, navigation, 'home-continue'))

    const kinds = PICKS.filter((it) => !library.catalogue.isEmpty(it))
    if (kinds.length) {
      const rows = (['POPULAR_MOVIES', 'POPULAR_SERIES', 'YOU_MAY_LIKE'] as const).map((it) => library.titles.feed(it))
      const shown = [
        ...rows.reduce<readonly FeedEntry[]>((all, it) => all.concat(it), []).map((it) => it.channel),
        ...library.catalogue.recentlyAdded(RECENT_LIMIT).items,
      ]
      list.push({
        key: 'picks', height: PICK_TILE_HEIGHT, render: () => (
          <div class="pick-tiles">
            {kinds.map((kind) => (
              <PickTile key={kind} kind={kind} covers={coversOf(kind, shown)} onPress={() => navigation.push({ kind: 'pick', of: kind })} />
            ))}
          </div>
        ),
      })
    }

    const feed = (row: FeedRowId, title: StringId, isRanked: boolean) => {
      const entries = eachOnce(library.titles.feed(row).map(tileOfEntry))
      if (!entries.length) return
      const hasCaption = isRanked || entries.some((it) => it.entry.becauseOf)
      const height = posterHeight(POSTER.width, hasCaption)
      list.push(shelf(row, t(title), height, () => (
        <Row
          count={entries.length} itemWidth={POSTER.width + POSTER.sides + (isRanked ? POSTER.gutter : 0)} height={height}
          memory={`home-${row}`} keyOf={(i) => (entries[i] as TileEntry).tile.key}
          render={(i) => {
            const { tile, entry } = entries[i] as TileEntry
            const caption = !entry.channel
              ? (pressedUnavailable === tile.key ? t('tv_not_available_yet') : null)
              : entry.becauseOf ? t('tv_because_you_watched', entry.becauseOf) : null
            return (
              <Poster
                tile={tile} width={POSTER.width} rank={isRanked ? entry.rank : null} caption={caption} showCaption={hasCaption} showKind
                onPress={() => {
                  setPressedUnavailable(entry.channel ? null : tile.key)
                  if (entry.channel) navigation.open([entry.channel], 0, 'ROW')
                }}
              />
            )
          }}
        />
      )))
    }
    feed('POPULAR_MOVIES', 'tv_row_popular_movies', true)
    feed('POPULAR_SERIES', 'tv_row_popular_series', true)
    const recent = library.catalogue.recentlyAdded(RECENT_LIMIT)
    if (recent.items.length) {
      list.push(posterShelf('recent', t(recent.orderedByDate ? 'tv_row_recently_added' : 'tv_row_latest_in_playlist'),
        recent.items, POSTER.width, (index) => navigation.open(recent.items, index, 'ROW'), true, 'home-recent'))
    }
    feed('YOU_MAY_LIKE', 'tv_row_you_may_like', false)
    return list
  }, [version, slides, pressedUnavailable])

  if (!library.sources.active()) return <Message>{t('tv_no_source')}</Message>
  if (!sections.length) return featured.settled ? <Message>{t('tv_no_films_or_series')}</Message> : <Spinner />
  return (
    <Column
      sections={sections} class={slides.length ? 'home' : 'home bare'} memory="home"
      lead={slides.length ? 0 : BELOW_THE_BAR} trail={LIST_TRAIL}
    />
  )
}

const PICKS: readonly PickKind[] = ['VOD', 'SERIES']

/**
 * Two covers of one kind for its tile, off the rows already on the screen. None is looked up: a tile that had to ask
 * for its pictures would be the one thing on Home still loading.
 */
function coversOf(kind: PickKind, shown: readonly (Channel | null)[]): readonly string[] {
  const covers: string[] = []
  for (const it of shown) {
    if (it?.kind === kind && it.logoUrl && !covers.includes(it.logoUrl)) covers.push(it.logoUrl)
    if (covers.length === 2) break
  }
  return covers
}

/** The way into Pick for me, for one kind (FEAT-055): `TvPickTiles.kt`. */
function PickTile({ kind, covers, onPress }: { kind: PickKind; covers: readonly string[]; onPress: () => void }) {
  const ambient = useAmbientSink()
  return (
    <div data-f tabIndex={-1} role="button" class="pick-tile" onClick={onPress} onFocus={() => ambient({ kind: 'drift' })}>
      <span>{t(kind === 'VOD' ? 'pick_random_movie' : 'pick_random_series')}</span>
      <div class="fan" aria-hidden="true">
        <i><Artwork urls={[covers[0]]} /></i>
        <i><Artwork urls={[covers[1]]} /></i>
        <b><Mark size={36} lit /></b>
      </div>
    </div>
  )
}

interface TileEntry { readonly tile: Tile; readonly entry: FeedEntry }

function tileOfEntry(entry: FeedEntry): TileEntry {
  if (entry.channel) return { tile: tileOf(entry.channel), entry }
  const tile = { key: `missing:${entry.kind}:${entry.title}`, name: entry.title, kind: entry.kind, artworkUrl: entry.posterUrl, channel: null }
  return { tile, entry }
}

/** A provider can carry one title twice, and a list may hold a key once. */
function eachOnce(entries: readonly TileEntry[]): readonly TileEntry[] {
  const seen = new Set<string>()
  return entries.filter((it) => !seen.has(it.tile.key) && seen.add(it.tile.key))
}

export function shelf(key: string, title: string, height: number, render: () => preact.ComponentChildren): Section {
  return { key, height: height + HEADING, render: () => <><h2 class="shelf-title" dir="auto">{title}</h2>{render()}</> }
}

/** A heading over a row of posters. */
export function posterShelf(
  key: string, title: string, items: readonly Channel[], width: number, onOpen: (index: number) => void, showKind = false,
  memory?: string,
): Section {
  const height = posterHeight(width)
  return shelf(key, title, height, () => (
    <Row
      count={items.length} itemWidth={width + POSTER.sides} height={height} memory={memory}
      keyOf={(i) => (items[i] as Channel).key}
      render={(i) => <Poster tile={tileOf(items[i] as Channel)} width={width} onPress={() => onOpen(i)} showKind={showKind} />}
    />
  ))
}

export function continueSection(
  entries: ReturnType<ReturnType<typeof useLibrary>['history']['continueWatching']>,
  library: ReturnType<typeof useLibrary>, navigation: ReturnType<typeof useNavigation>, memory: string,
): Section {
  return shelf('continue', t('tv_continue_watching'), CONTINUE_HEIGHT, () => (
    <Row
      count={entries.length} itemWidth={282} height={CONTINUE_HEIGHT} memory={memory}
      keyOf={(i) => (entries[i] as typeof entries[number]).key}
      render={(i) => {
        const entry = entries[i] as typeof entries[number]
        return (
          <ContinueTile
            entry={entry} onRemove={() => void library.history.remove(entry)}
            onPress={() => {
              const channel = library.catalogue.find(entry.sourceId, entry.seriesKey ?? entry.key)
              if (channel) navigation.open([channel], 0, 'CONTINUE')
            }}
          />
        )
      }}
    />
  ))
}

export const HEADING = 56
export const LIST_TRAIL = 32
/** What the bar covers, and the gaps round the row of what is half watched, which Android's list keeps when it is empty. */
const BELOW_THE_BAR = 108
const CONTINUE_HEIGHT = 216
/** A tile, and the room round it that the frame of a focused one needs. */
const PICK_TILE_HEIGHT = 166
const HERO_HEIGHT = 560
const HERO_CYCLE_MILLIS = 8000
const RECENT_LIMIT = 60

/** The slider (`TvHeroSlider.kt`): it moves by itself until somebody is on one of its buttons. */
function Hero({ slides, onRefresh }: { slides: readonly FeaturedTitle[]; onRefresh: () => void }) {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  useTopics('favourites')
  const [index, setIndex] = useState(0)
  const [isHeld, setHeld] = useState(false)
  const names = slides.map((it) => it.channel.key).join()
  useEffect(() => setIndex(0), [names])
  const slide = slides[index % slides.length] as FeaturedTitle
  const { channel, metadata } = slide
  const step = (by: number) => setIndex((it) => (it + by + slides.length) % slides.length)

  useEffect(() => ambient({ kind: 'artwork', url: metadata.backdropUrl ?? metadata.posterUrl }), [slide])
  useEffect(() => {
    if (isHeld || slides.length < 2) return
    const timer = setTimeout(() => step(1), HERO_CYCLE_MILLIS)
    return () => clearTimeout(timer)
  }, [names, index, isHeld])

  const dots = useRemote<HTMLDivElement>((key) => {
    if (slides.length < 2) return false
    if (key === 'right' || key === 'forward' || key === 'next') return step(1), true
    if (key === 'left' || key === 'rewind' || key === 'previous') return step(-1), true
    return false
  })
  const isFavourite = library.catalogue.isFavourite(channel)
  return (
    <div class="hero">
      <div key={channel.key} class="hero-picture"><Artwork urls={[metadata.backdropUrl, metadata.posterUrl]} /></div>
      <div class="hero-shade" />
      <div class="hero-text">
        <h1 dir="auto">{cleanedForDisplay(channel.name)}</h1>
        <p class="facts">
          {metadata.rating ? <RatingBadge rating={metadata.rating} /> : null}
          <span>{metadata.genres.slice(0, 3).join(' • ')}</span>
        </p>
        {metadata.overview && <p class="overview" dir="auto">{metadata.overview}</p>}
        <div class="buttons" onFocusIn={() => setHeld(true)} onFocusOut={() => setHeld(false)}>
          <ActionButton icon="play" label={t('tv_detail_play')} onPress={() => navigation.open([channel], 0, 'ROW')} />
          <IconButton
            icon={isFavourite ? 'heart' : 'heartOutline'} class="heart"
            label={t(isFavourite ? 'tv_detail_unfavourite' : 'tv_detail_favourite')}
            onPress={() => void library.catalogue.toggleFavourite(channel)}
          />
        </div>
      </div>
      <div ref={dots} data-f tabIndex={-1} class="dots" role="slider" aria-valuenow={index + 1} aria-valuemax={slides.length}>
        {slides.map((it, i) => <i key={it.channel.key} class={i === index ? 'on' : ''} />)}
      </div>
      <IconButton icon="refresh" class="hero-refresh" label={t('tv_hero_refresh')} onPress={onRefresh} />
    </div>
  )
}
