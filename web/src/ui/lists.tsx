/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren, RefObject } from 'preact'
import { createContext } from 'preact'
import { useCallback, useContext, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks'
import { focus, wasPointed } from './remote'
import { rem, toDp } from './units'

/**
 * Lists that draw only what is near the screen, and move by sliding a layer instead of scrolling.
 *
 * A category can hold ten thousand films, and a television from 2020 cannot keep fifty posters. Sliding is one
 * transform, which its graphics chip does by itself while the processor is busy with the next posters.
 */

/** Where a sliding layer will come to rest, which is not where it is drawn while it moves. */
const resting = new WeakMap<Element, { x: number; y: number }>()

/** The place of [element] in [container] once everything has stopped moving, in dp. */
export function restingRect(element: HTMLElement, container: HTMLElement) {
  let left = 0
  let top = 0
  let at: HTMLElement | null = element
  while (at && at !== container) {
    const shift = resting.get(at)
    left += at.offsetLeft - (shift ? shift.x : 0)
    top += at.offsetTop - (shift ? shift.y : 0)
    at = at.offsetParent as HTMLElement | null
  }
  return { left: toDp(left), top: toDp(top), width: toDp(element.offsetWidth), height: toDp(element.offsetHeight) }
}

function useTrack(): [RefObject<HTMLDivElement | null>, (x: number, y: number) => void] {
  const track = useRef<HTMLDivElement>(null)
  const place = useCallback((x: number, y: number) => {
    const element = track.current
    if (!element) return
    const unit = 1 / toDp(1)
    resting.set(element, { x: x * unit, y: y * unit })
    element.style.transform = `translate3d(${rem(-x)}, ${rem(-y)}, 0)`
  }, [])
  return [track, place]
}

/** The size of [ref] in dp, kept up as the window changes. */
/** How long an element is, in dp: a guess until it is on the screen, and again whenever that changes. */
export function useExtent(ref: RefObject<HTMLElement | null>, axis: 'offsetWidth' | 'offsetHeight', initial: number): number {
  const [extent, setExtent] = useState(initial)
  useLayoutEffect(() => {
    const measure = () => {
      const size = ref.current?.[axis] ?? 0
      if (size > 0) setExtent(toDp(size))
    }
    measure()
    // The element as well as the window: what is above it can grow. Every set here has the first (Chromium 64).
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(measure)
    if (ref.current) observer?.observe(ref.current)
    window.addEventListener('resize', measure)
    return () => {
      observer?.disconnect()
      window.removeEventListener('resize', measure)
    }
  }, [])
  return extent
}

export interface RowProps {
  readonly count: number
  /** In dp, gap included. */
  readonly itemWidth: number
  readonly height: number
  readonly keyOf: (index: number) => string | number
  readonly render: (index: number) => ComponentChildren
  /** The one to show first, when the row opens somewhere in the middle. */
  readonly startAt?: number
  /** A name to come back to the same place by. */
  readonly memory?: string
}

/** How far each list had been moved, for when its tab is opened again. Forgotten with the profile. */
const places = new Map<string, number>()
export const forgetPlaces = () => places.clear()

/** `LazyRow` with `TvRowGlide`: moves no further than it takes to show the whole of what has the focus. */
export function Row({ count, itemWidth, height, keyOf, render, startAt = 0, memory }: RowProps) {
  const view = useRef<HTMLDivElement>(null)
  const [track, place] = useTrack()
  const width = useExtent(view, 'offsetWidth', 864)
  const furthest = Math.max(0, count * itemWidth - width)
  const [offset, setOffset] = useState(() => Math.min((memory && places.get(memory)) || startAt * itemWidth, furthest))
  const shown = Math.min(offset, furthest)

  useLayoutEffect(() => {
    place(shown, 0)
    if (memory) places.set(memory, shown)
  }, [shown])

  const onFocusIn = (event: FocusEvent) => {
    if (wasPointed()) return
    const item = (event.target as HTMLElement).closest<HTMLElement>('[data-index]')
    if (!item) return
    const start = Number(item.dataset['index']) * itemWidth
    const next = start < shown ? start : start + itemWidth > shown + width ? start + itemWidth - width : shown
    // At once and not with the next drawing: the frame round the focus asks where this will rest.
    place(next, 0)
    setOffset(next)
  }

  const first = Math.max(0, Math.floor(shown / itemWidth) - 2)
  const last = Math.min(count, Math.ceil((shown + width) / itemWidth) + 3)
  const items = []
  for (let i = first; i < last; i++) {
    items.push(
      <div key={keyOf(i)} class="item" data-index={i} style={{ left: rem(i * itemWidth), width: rem(itemWidth) }}>
        {render(i)}
      </div>,
    )
  }
  return (
    <div ref={view} class="row" style={{ height: rem(height) }} onFocusIn={onFocusIn}>
      <div ref={track} class="track">{items}</div>
    </div>
  )
}

export interface Section {
  readonly key: string
  /** In dp. */
  readonly height: number
  readonly render: () => ComponentChildren
  /** Shown from its very top, however far down in it the focus is: Home's slider. */
  readonly fromTop?: boolean
}

/**
 * `LazyColumn` on a television: what has the focus is brought to where Compose puts it ([restingPlace]).
 *
 * Holds the white frame as well, which slides from one poster to the next (`TvFocusSlide.kt`). It has to be here:
 * only what moves the rows knows where a poster will stop.
 */
export function Column({ sections, class: name = '', memory, landOn = null, lead = 0, trail = 0 }: {
  sections: readonly Section[]
  class?: string
  memory?: string
  /** Air above the first section and below the last, which moves with them. In dp. */
  lead?: number
  trail?: number
  /** The key of a section to go to and give the focus to, once. */
  landOn?: string | null
}) {
  const view = useRef<HTMLDivElement>(null)
  const frame = useRef<HTMLDivElement>(null)
  const [track, place] = useTrack()
  const height = useExtent(view, 'offsetHeight', 440)
  const tops = useMemo(() => {
    let top = lead
    return sections.map((section) => (top += section.height) - section.height)
  }, [sections, lead])
  const total = sections.length ? (tops[sections.length - 1] as number) + (sections[sections.length - 1] as Section).height + trail : 0
  const furthest = Math.max(0, total - height)
  const [offset, setOffset] = useState(() => (memory && places.get(memory)) || 0)
  const shown = Math.min(offset, furthest)

  useLayoutEffect(() => {
    place(0, shown)
    if (memory) places.set(memory, shown)
  }, [shown])

  const landed = useRef<string | null>(null)
  useLayoutEffect(() => {
    if (landOn === null) landed.current = null
    if (landOn === landed.current) return
    const index = sections.findIndex((it) => it.key === landOn)
    if (index < 0) return
    const row = track.current?.querySelector<HTMLElement>(`[data-section="${index}"] [data-f]`)
    if (!row) return setOffset(Math.max(0, Math.min(furthest, (tops[index] as number) - restingPlace(0, height))))
    landed.current = landOn
    focus(row)
  })

  const onFocusIn = (event: FocusEvent) => {
    const target = event.target as HTMLElement
    const holder = target.closest<HTMLElement>('[data-section]')
    if (!holder || !view.current || !track.current) return
    if (!wasPointed()) {
      const section = sections[Number(holder.dataset['section'])]
      const rect = restingRect(target, track.current)
      const next = section?.fromTop
        ? (tops[Number(holder.dataset['section'])] as number)
        : Math.max(0, Math.min(furthest, rect.top - restingPlace(rect.height, height)))
      place(0, next)
      setOffset(next)
    }
    moveFrame(frame.current, target, view.current)
  }
  const onFocusOut = (event: FocusEvent) => {
    if (!(event.relatedTarget instanceof Node) || !view.current?.contains(event.relatedTarget)) {
      frame.current?.classList.remove('on')
    }
  }

  const visible = sections.map((section, index) => {
    const top = tops[index] as number
    // One section more on each side than can be seen, so that an arrow always has somewhere to go.
    const isNear = top + section.height > shown - REACH && top < shown + height + REACH
    return isNear && (
      <div key={section.key} class="section" data-section={index} style={{ top: rem(top), height: rem(section.height) }}>
        {section.render()}
      </div>
    )
  })
  return (
    <div ref={view} class={`column ${name}`} onFocusIn={onFocusIn} onFocusOut={onFocusOut}>
      <div ref={track} class="track">{visible}</div>
      <div ref={frame} class="slide-frame" />
    </div>
  )
}

const PIVOT = 0.3
/** How far down a list [height] tall the focus rests: what does not fit below that stands on the bottom edge instead. */
const restingPlace = (size: number, height: number) => size > height ? height * PIVOT : Math.min(height * PIVOT, height - size)

const REACH = 330

/** Sends the frame to the picture in [target], or hides it when what has the focus draws its own. */
function moveFrame(frame: HTMLElement | null, target: HTMLElement, container: HTMLElement) {
  if (!frame) return
  const art = target.querySelector<HTMLElement>('.art')
  if (!art) {
    frame.classList.remove('on')
    return
  }
  const whole = restingRect(target.querySelector<HTMLElement>('.lift') ?? target, container)
  const rect = restingRect(art, container)
  const grown = Number(target.dataset['grow'] ?? 1)
  const middleX = whole.left + whole.width / 2
  const middleY = whole.top + whole.height / 2
  const style = frame.style
  const isArriving = !frame.classList.contains('on')
  if (isArriving) style.transition = 'opacity .15s'
  style.transform = `translate3d(${rem(middleX + (rect.left - middleX) * grown)}, ${rem(middleY + (rect.top - middleY) * grown)}, 0)`
  style.width = rem(rect.width * grown)
  style.height = rem(rect.height * grown)
  if (isArriving) {
    void frame.offsetWidth
    style.transition = ''
  }
  frame.classList.add('on')
}

/** A page longer than the screen, drawn whole: settings, a form, an episode list. */
export function Scroller({ children, class: name = '' }: { children: ComponentChildren; class?: string }) {
  const view = useRef<HTMLDivElement>(null)
  const [track, place] = useTrack()
  const offset = useRef(0)
  const reveal = (event: FocusEvent) => {
    if (!view.current || !track.current || wasPointed()) return
    const height = toDp(view.current.offsetHeight)
    const furthest = Math.max(0, toDp(track.current.offsetHeight) - height)
    const rect = restingRect(event.target as HTMLElement, track.current)
    offset.current = Math.max(0, Math.min(furthest, rect.top - restingPlace(rect.height, height)))
    place(0, offset.current)
  }
  return (
    <div ref={view} class={`column ${name}`} onFocusIn={reveal}>
      <div ref={track} class="track flow">{children}</div>
    </div>
  )
}

/** [items] in rows of as many as fit, for [Column]. */
export function gridSections<T>(
  items: readonly T[], perRow: number, height: number, draw: (item: T, index: number) => ComponentChildren,
): Section[] {
  const sections: Section[] = []
  for (let start = 0; start < items.length; start += perRow) {
    sections.push({
      key: `grid-${start}`,
      height,
      render: () => <div class="grid-row">{items.slice(start, start + perRow).map((item, i) => draw(item, start + i))}</div>,
    })
  }
  return sections
}

/** Tells the screen around a list which tile has the focus: the preview above the shelves follows it. */
export const FocusedTile = createContext<(key: string) => void>(() => {})
export const useFocusedTile = () => useContext(FocusedTile)
