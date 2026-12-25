/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { SearchResults } from '../core/library'
import type { Channel } from '../core/model'
import { useAmbientSink } from './artwork'
import { posterShelf } from './home'
import { useLibrary, useSettled, useTopics } from './hooks'
import type { Section } from './lists'
import { Column, useExtent } from './lists'
import { useNavigation } from './navigation'
import { Glow, Strip } from './pages'
import { Chip, Message, TextField, Toggle } from './parts'
import { posterWidthFor } from './poster'
import { move } from './remote'
import type { StringId } from './strings'
import { t } from './strings'

/** What is being asked for: the part of `SearchUiState` in `SearchViewModel.kt` that somebody chose. */
interface Question {
  readonly query: string
  readonly genre: string | null
  readonly year: number | null
  readonly includeHidden: boolean
  /** Null until somebody has said so: a plain search then looks at live channels, and an advanced one as set. */
  readonly includeLive: boolean | null
  readonly isAdvanced: boolean
}

const NOTHING: Question = { query: '', genre: null, year: null, includeHidden: false, includeLive: null, isAdvanced: false }

/** The question goes on being there when the tab is left and opened again, for the profile that asked it. */
let kept: { readonly profile: number | null; readonly question: Question } = { profile: null, question: NOTHING }

const SETTLE_MILLIS = 250
const LIST_LEAD = 16
const ROOM_FOR_RESULTS = 288

/** Search, across live channels, films and series at once: `TvSearchScreen.kt`. */
export function SearchTab() {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  const version = useTopics('catalogue', 'categories', 'settings', 'profiles')
  const profile = library.profiles.active()?.id ?? null
  const [question, setQuestion] = useState(() => (kept.profile === profile ? kept.question : NOTHING))
  const ask = (part: Partial<Question>) => setQuestion((it) => ({ ...it, ...part }))
  useEffect(() => { kept = { profile, question } }, [profile, question])
  useEffect(() => {
    ambient({ kind: 'drift' })
    return () => ambient({ kind: 'none' })
  }, [])

  const { query, genre, year, includeHidden, isAdvanced } = question
  const includeLive = question.includeLive ?? (!isAdvanced || library.settings.current().showLiveInSearch)
  const settled = useSettled(query, SETTLE_MILLIS)
  // An emptied field is answered at once. A key press is not: there can be a hundred thousand titles to look at.
  const term = query.trim() ? settled.trim() : ''
  const isActive = Boolean(query.trim()) || genre !== null || year !== null
  const results = useMemo<SearchResults>(() => {
    if (!term && genre === null && year === null) return { live: [], films: [], series: [] }
    const found = library.catalogue.search(term, { genre, year, includeHidden })
    return includeLive ? found : { ...found, live: [] }
  }, [library, version, term, genre, year, includeHidden, includeLive])

  const view = useRef<HTMLDivElement>(null)
  const posterWidth = posterWidthFor(useExtent(view, 'offsetHeight', ROOM_FOR_RESULTS))
  const sections = useMemo<Section[]>(() => {
    const row = (key: string, title: StringId, items: readonly Channel[]) => (items.length
      ? [posterShelf(key, t(title), items, posterWidth, (index) => navigation.open(items, index, 'SEARCH'))]
      : [])
    return [
      ...row('live', 'tv_tab_live', results.live),
      ...row('films', 'tv_tab_movies', results.films),
      ...row('series', 'tv_tab_series', results.series),
    ]
  }, [results, navigation, posterWidth])

  const suggestions = useMemo(() => suggestionsFor(results, query), [results, query])
  return (
    <div class="search">
      <SearchBar question={question} includeLive={includeLive} ask={ask} />
      <Filters
        question={question} isActive={isActive} suggestions={suggestions} ask={ask}
        onClear={() => setQuestion({ ...NOTHING, isAdvanced })}
      />
      <div ref={view} class="results">
        {!library.sources.active() ? <Message>{t('tv_no_source')}</Message>
          : !isActive ? <Message>{t('tv_search_prompt')}</Message>
            // An answer stays until the next one is there, and nothing is said about a word half typed.
            : sections.length ? <Column key={`${term}-${genre}-${year}`} sections={sections} lead={LIST_LEAD} />
              : (query.trim() ? settled === query : true) && <Message>{t('tv_search_empty')}</Message>}
      </div>
    </div>
  )
}

interface Asking {
  readonly question: Question
  readonly ask: (part: Partial<Question>) => void
}

/** The field and everything that decides what it looks at, on one row. */
function SearchBar({ question, includeLive, ask }: Asking & { includeLive: boolean }) {
  const { query, isAdvanced, includeHidden } = question
  /** `onExitRight`: past its last letter, Right goes to what is beside the field instead of nowhere. */
  const leaveAtEnd = (event: KeyboardEvent) => {
    const input = event.target
    if (event.key !== 'ArrowRight' || !(input instanceof HTMLInputElement) || input.selectionStart !== input.value.length) return
    event.preventDefault()
    event.stopPropagation()
    move('right')
  }
  return (
    <div class="search-bar">
      <div class={`search-field ${isAdvanced ? 'narrow' : ''}`} onKeyDown={leaveAtEnd}>
        <TextField first last value={query} onChange={(text) => ask({ query: text })} label={t('tv_search_field')} />
        <Glow radius={12} />
      </div>
      <Chip label={t('tv_search_advanced')} selected={isAdvanced} onPress={() => ask({ isAdvanced: !isAdvanced })} />
      {isAdvanced && (
        <Toggle label={t('tv_search_include_hidden')} on={includeHidden} onToggle={(on) => ask({ includeHidden: on })} />
      )}
      <Toggle label={t('tv_search_include_live')} on={includeLive} onToggle={(on) => ask({ includeLive: on })} />
    </div>
  )
}

/** The strip under the field: clear, what might be meant, and when asked for the genres or the years there are. */
function Filters({ question, isActive, suggestions, ask, onClear }: Asking & {
  isActive: boolean
  suggestions: readonly string[]
  onClear: () => void
}) {
  const library = useLibrary()
  const version = useTopics('titles', 'catalogue')
  const { genre, year, isAdvanced } = question
  // One list at a time, because there is no room above the results for a second strip.
  const [strip, setStrip] = useState<'genres' | 'years'>('genres')
  const filters = useMemo(
    () => (isAdvanced ? library.catalogue.filters() : { genres: [], years: [] }),
    [library, version, isAdvanced],
  )
  const hint = !isAdvanced || isActive ? null
    : !library.titles.hasKey ? t('tv_search_genres_disabled')
      : !filters.genres.length ? t('tv_search_genres_empty') : null
  const labelled = (name: StringId, chosen: string | null) =>
    (chosen === null ? t(name) : t('tv_search_filter_chosen', t(name), chosen))
  return (
    <>
      {hint && <p class="search-hint">{hint}</p>}
      <Strip class="filters">
        {isActive && <Chip key="clear" label={t('tv_search_clear')} selected={false} onPress={onClear} />}
        {suggestions.map((it) => <Chip key={`suggest-${it}`} label={it} selected={false} onPress={() => ask({ query: it })} />)}
        {isAdvanced && (
          <Chip key="genres" label={labelled('tv_search_filter_genres', genre)} selected={strip === 'genres'} onPress={() => setStrip('genres')} />
        )}
        {isAdvanced && filters.years.length > 0 && (
          <Chip
            key="years" label={labelled('tv_search_filter_years', year === null ? null : String(year))}
            selected={strip === 'years'} onPress={() => setStrip('years')}
          />
        )}
        {isAdvanced && strip === 'genres' && filters.genres.map((it) => (
          <Chip key={`genre-${it}`} label={it} selected={it === genre} onPress={() => ask({ genre: it })} />
        ))}
        {/* Pressed again, a year is given up. Nothing else in this strip means "any year". */}
        {isAdvanced && strip === 'years' && filters.years.map((it) => (
          <Chip key={`year-${it}`} label={String(it)} selected={it === year} onPress={() => ask({ year: it === year ? null : it })} />
        ))}
      </Strip>
    </>
  )
}

const MIN_SUGGESTION_TERM = 2
const MAX_SUGGESTIONS = 6

/** The different titles among what was found: a film in four qualities is one suggestion. It asks nothing anew. */
export function suggestionsFor(results: SearchResults, term: string): readonly string[] {
  if (term.length < MIN_SUGGESTION_TERM) return []
  const seen = new Map<string, string>()
  for (const items of [results.films, results.series, results.live]) {
    for (const { searchTitle, name } of items) {
      const key = searchTitle || name.trim().toLowerCase()
      if (key && !seen.has(key)) seen.set(key, name)
      if (seen.size === MAX_SUGGESTIONS) return [...seen.values()]
    }
  }
  return [...seen.values()]
}
