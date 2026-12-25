/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useMemo, useRef } from 'preact/hooks'
import type { SubtitleStyle } from '../core/model'
import type { EngineState, Track } from '../platform/platform'
import { useKeptFocus } from './parts'
import { Scroller } from './lists'
import type { StringId } from './strings'
import { t } from './strings'

/** The audio, the subtitles and how they look: `TrackMenu.kt`, `SubtitleAppearance.kt` and `TvTrackMenu.kt`. */
export type MenuKind = 'AUDIO' | 'SUBTITLES' | 'SUBTITLE_SIZE' | 'SUBTITLE_TEXT_COLOUR' | 'SUBTITLE_BACKGROUND'

export interface MenuEntry {
  readonly id: string | null
  readonly label: string
  readonly isSelected: boolean
  /** Set where choosing it changes how subtitles look. */
  readonly style?: SubtitleStyle
}

export interface MenuSection {
  readonly kind: MenuKind
  readonly entries: readonly MenuEntry[]
}

export const HEADINGS: Record<MenuKind, StringId> = {
  AUDIO: 'tv_player_audio',
  SUBTITLES: 'tv_player_subtitles',
  SUBTITLE_SIZE: 'player_subtitles_size',
  SUBTITLE_TEXT_COLOUR: 'player_subtitles_text_colour',
  SUBTITLE_BACKGROUND: 'player_subtitles_background',
}

/** One audio track is no choice. How subtitles look is only asked while there are some to look at. */
export function trackSections(state: EngineState, style: SubtitleStyle): readonly MenuSection[] {
  const entries = (tracks: readonly Track[], selected: string | null): MenuEntry[] =>
    tracks.map(({ id, label }) => ({ id, label: label || t('web_track'), isSelected: id === selected }))
  const sections: MenuSection[] = []
  if (state.audioTracks.length > 1) sections.push({ kind: 'AUDIO', entries: entries(state.audioTracks, state.audioTrack) })
  if (state.textTracks.length > 0) {
    const off: MenuEntry = { id: null, label: t('tv_player_subtitles_off'), isSelected: state.textTrack === null }
    sections.push({ kind: 'SUBTITLES', entries: [off, ...entries(state.textTracks, state.textTrack)] })
  }
  return state.textTrack === null ? sections : [...sections, ...appearance(style)]
}

export function appearance(style: SubtitleStyle): MenuSection[] {
  const choice = (label: StringId, change: Partial<SubtitleStyle>): MenuEntry => {
    const isSelected = (Object.keys(change) as (keyof SubtitleStyle)[]).every((key) => change[key] === style[key])
    return { id: label, label: t(label), isSelected, style: { ...style, ...change } }
  }
  return [
    {
      kind: 'SUBTITLE_SIZE',
      entries: [
        choice('player_subtitles_size_small', { textSize: 'SMALL' }),
        choice('player_subtitles_size_medium', { textSize: 'MEDIUM' }),
        choice('player_subtitles_size_large', { textSize: 'LARGE' }),
        choice('player_subtitles_size_extra_large', { textSize: 'EXTRA_LARGE' }),
      ],
    },
    {
      kind: 'SUBTITLE_TEXT_COLOUR',
      entries: [
        choice('player_subtitles_colour_white', { textColor: 'WHITE' }),
        choice('player_subtitles_colour_yellow', { textColor: 'YELLOW' }),
      ],
    },
    {
      kind: 'SUBTITLE_BACKGROUND',
      entries: [
        choice('player_subtitles_background_none', { background: 'TRANSPARENT', backgroundOpacity: 'NONE' }),
        choice('player_subtitles_background_light', { background: 'BLACK', backgroundOpacity: 'LIGHT' }),
        choice('player_subtitles_background_solid', { background: 'BLACK', backgroundOpacity: 'SOLID' }),
      ],
    },
  ]
}

const SIZES = { SMALL: 4, MEDIUM: 5.33, LARGE: 7, EXTRA_LARGE: 9 }
const COLOURS = { WHITE: '255, 255, 255', YELLOW: '255, 235, 59', BLACK: '0, 0, 0', TRANSPARENT: '0, 0, 0' }
const OPACITIES = { NONE: 0, LIGHT: 0.25, MEDIUM: 0.5, SOLID: 0.8 }

/** A share of the picture's height, as on Android, so that they are as large on every screen. */
export function subtitleLook(style: SubtitleStyle): Record<string, string> {
  const alpha = style.background === 'TRANSPARENT' ? 0 : OPACITIES[style.backgroundOpacity]
  return {
    'fontSize': `${SIZES[style.textSize]}vh`,
    'color': style.textColor === 'TRANSPARENT' ? 'transparent' : `rgb(${COLOURS[style.textColor]})`,
    '--box': `rgba(${COLOURS[style.background]}, ${alpha})`,
    // With nothing behind them, white letters on snow need an edge of their own.
    'textShadow': alpha === 0 ? '0 0 .12em #000, 0 0 .12em #000, .04em .04em .06em #000' : 'none',
  }
}

export function TrackMenu({ sections, openAt, onSelect, onStyle, onDismiss }: {
  sections: readonly MenuSection[]
  openAt: MenuKind
  onSelect: (kind: MenuKind, id: string | null) => void
  onStyle: (style: SubtitleStyle) => void
  onDismiss: () => void
}) {
  const menu = useRef<HTMLDivElement>(null)
  useKeptFocus(menu)
  const landing = useMemo(() => Math.max(0, sections.findIndex((it) => it.kind === openAt)), [])
  return (
    <div ref={menu} class="track-menu" data-layer onClick={(event) => event.target === event.currentTarget && onDismiss()}>
      <div class="track-panel"><Scroller>
        {sections.map((section, at) => (
          <div key={section.kind}>
            <h3>{t(HEADINGS[section.kind])}</h3>
            {section.entries.map((entry, i) => (
              <div
                key={entry.id} data-f data-first={(at === landing && i === 0) || undefined} tabIndex={-1} role="menuitemradio"
                aria-checked={entry.isSelected} class={`track-row ${entry.isSelected ? 'selected' : ''}`}
                onClick={() => (entry.style ? onStyle(entry.style) : onSelect(section.kind, entry.id))}
              >
                <i>{entry.isSelected ? '✓' : ''}</i><span dir="auto">{entry.label}</span>
              </div>
            ))}
          </div>
        ))}
      </Scroller></div>
    </div>
  )
}
