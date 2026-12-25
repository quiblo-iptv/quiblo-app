/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useMemo, useState } from 'preact/hooks'
import type { Channel, MediaKind } from '../core/model'
import { UNGROUPED } from '../core/model'
import { cleanedForDisplay } from '../core/titles'
import { useBackdropSink } from './artwork'
import { useAsync, useLibrary, useSettled, useTopics } from './hooks'
import { continueSection, LIST_TRAIL, posterShelf } from './home'
import type { Section } from './lists'
import { Column, FocusedTile, gridSections } from './lists'
import { useNavigation } from './navigation'
import { Message } from './parts'
import { kindLabel, Poster, POSTER, posterHeight, tileOf } from './poster'
import { t } from './strings'

/** Movies and Series: a shelf for each category, or one wide grid (`TvPosterRows.kt`). */
export function CatalogueTab({ kind }: { kind: 'VOD' | 'SERIES' }) {
  const library = useLibrary()
  const navigation = useNavigation()
  const version = useTopics('catalogue', 'categories', 'history', 'settings', 'profiles')
  const isMerged = library.settings.current().mergeCategories
  const [focusedKey, setFocusedKey] = useState<string | null>(null)

  const { sections, firstItem, find } = useMemo(() => {
    const list: Section[] = []
    const width = POSTER_BELOW_PREVIEW
    if (isMerged) {
      const items = library.catalogue.browse(kind, null)
      const perRow = Math.floor(864 / (POSTER.gridWidth + POSTER.sides))
      list.push(...gridSections(items, perRow, posterHeight(POSTER.gridWidth), (channel, index) => (
        <Poster key={channel.key} tile={tileOf(channel)} width={POSTER.gridWidth} onPress={() => navigation.open(items, index, 'ROW')} />
      )))
      return { sections: list, firstItem: items[0] ?? null, find: finder([items]) }
    }
    const history = library.history.continueWatching([kind])
    if (history.length) list.push(continueSection(history, library, navigation, `${kind}-continue`))
    // One row's titles are asked for when the row is drawn: there can be five hundred rows.
    const drawn = new Map<string, readonly Channel[]>()
    const itemsOf = (title: string) => {
      const held = drawn.get(title) ?? library.catalogue.browse(kind, title)
      drawn.set(title, held)
      return held
    }
    const categories = library.catalogue.categories(kind).filter((it) => it.itemCount > 0)
    for (const category of categories) {
      const shelf = posterShelf(`c-${category.title}`, titleOf(category.displayTitle), [], width, () => {})
      list.push({
        ...shelf,
        render: () => {
          const items = itemsOf(category.title)
          return posterShelf('', titleOf(category.displayTitle), items, width, (index) => navigation.open(items, index, 'ROW'),
            false, `${kind}-${category.title}`).render()
        },
      })
    }
    const firstCategory = categories[0]
    return {
      sections: list,
      firstItem: firstCategory ? itemsOf(firstCategory.title)[0] ?? null : null,
      find: (key: string) => finder([...drawn.values()])(key),
    }
  }, [version, kind, isMerged])

  if (!library.sources.active()) return <Message>{t('tv_no_source')}</Message>
  if (!sections.length) return <Message>{t('tv_no_content')}</Message>
  return (
    <div class="with-preview">
      <Preview channel={(focusedKey && find(focusedKey)) || firstItem} />
      <FocusedTile.Provider value={setFocusedKey}>
        <Column sections={sections} class={isMerged ? 'grid' : ''} memory={kind} lead={isMerged ? GRID_ENDS : LIST_LEAD} trail={isMerged ? GRID_ENDS : LIST_TRAIL} />
      </FocusedTile.Provider>
    </div>
  )
}

/** Favourites: one shelf for each kind, in their own order. */
export function FavouritesTab() {
  const library = useLibrary()
  const navigation = useNavigation()
  const version = useTopics('favourites', 'catalogue', 'profiles')
  const sections = useMemo(() => {
    const items = library.catalogue.favourites()
    const kinds: MediaKind[] = []
    items.forEach((it) => kinds.includes(it.kind) || kinds.push(it.kind))
    const labels = { LIVE: t('tv_tab_live'), VOD: t('tv_tab_movies'), SERIES: t('tv_tab_series') }
    return kinds.map((kind) => {
      const own = items.filter((it) => it.kind === kind)
      return posterShelf(kind, labels[kind], own, POSTER.width, (index) => navigation.open(own, index, 'FAVOURITE'), false, `favourites-${kind}`)
    })
  }, [version])
  if (!sections.length) return <Message>{t('tv_no_content')}</Message>
  return <Column sections={sections} memory="favourites" lead={LIST_LEAD} trail={LIST_TRAIL} />
}

const titleOf = (title: string) => (title === UNGROUPED ? t('tv_category_ungrouped') : title)

function finder(lists: readonly (readonly Channel[])[]) {
  return (key: string): Channel | null => {
    for (const items of lists) {
      const found = items.find((it) => it.key === key)
      if (found) return found
    }
    return null
  }
}

/** `posterWidthFor()` for the room under the preview: a whole poster and its name have to fit. */
const POSTER_BELOW_PREVIEW = 100
const LIST_LEAD = 16
const GRID_ENDS = 14

/** What the focused title is, above the shelves (`TvTitlePreview.kt`). */
function Preview({ channel }: { channel: Channel | null }) {
  const library = useLibrary()
  const backdrop = useBackdropSink()
  const shown = useSettled(channel, 150)
  const lookup = useAsync(
    async () => (shown ? library.titles.metadata(shown.name, shown.kind) : null),
    [library, shown?.key],
  )
  const metadata = lookup.value ?? (shown && library.titles.cached(shown.name, shown.kind))
  const wide = metadata?.backdropUrl
  // A poster stretched wide is a poor picture, so it waits until there is known to be nothing better.
  const urls = !shown || (!wide && !lookup.settled)
    ? []
    : [wide, shown.logoUrl, metadata?.posterUrl].filter((it): it is string => Boolean(it))
  useEffect(() => backdrop(urls), [urls.join()])
  useEffect(() => () => backdrop([]), [])
  if (!shown) return <div class="preview" />
  return (
    <div class="preview">
      <div key={shown.key}>
        <h1 dir="auto">{cleanedForDisplay(shown.name)}</h1>
        <p class="facts">
          {metadata?.releaseYear && <span>{metadata.releaseYear}</span>}
          {metadata?.ageRating && <span class="certificate">{metadata.ageRating}</span>}
          {metadata?.rating ? <span>★ {metadata.rating.toFixed(1)}</span> : null}
          <span>{kindLabel(shown.kind)}</span>
        </p>
        {metadata?.overview && <p class="overview" dir="auto">{metadata.overview}</p>}
      </div>
    </div>
  )
}
