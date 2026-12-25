/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren, RefObject } from 'preact'
import { useLayoutEffect, useRef } from 'preact/hooks'
import { useRemote } from './hooks'
import { currentLayer, focus, focusFirst, wasPointed } from './remote'
import './screens.css'
import { rem, toDp } from './units'

/** What the pages of words, forms and settings share: a margin, a way back, and somewhere for the focus to be. */

/**
 * Moves the focus to the first control of [ref] each time [branch] changes.
 *
 * A page that swaps its form for a spinner takes the focus off the page with it. Where there is nothing to press
 * the page itself has it, or Back would be pressed on nothing.
 */
export function useFocusOn(ref: RefObject<HTMLElement | null>, branch: unknown): void {
  useLayoutEffect(() => {
    const page = ref.current
    if (page && !focusFirst(page)) focus(page)
  }, [branch])
}

/** A page opened over the tabs, inside the margin a television needs. [branch] is which of its faces is showing. */
export function Page({ onBack, branch, class: name = '', children }: {
  onBack: () => void
  branch: unknown
  class?: string
  children: ComponentChildren
}) {
  const ref = useRemote<HTMLDivElement>((key) => key === 'back' && (onBack(), true))
  useFocusOn(ref, branch)
  // A row can go away under the focus, such as a message that was read, and the next press would be lost. When the
  // row is still there, the page was only covered, and the layer it is in gives the focus back.
  const last = useRef<Node | null>(null)
  useLayoutEffect(() => {
    const page = ref.current
    if (!page || !last.current || page.contains(last.current)) return
    if (document.activeElement === document.body && currentLayer().contains(page)) focusFirst(page)
  })
  return (
    <div ref={ref} tabIndex={-1} class={`page ${name}`} onFocusIn={(event) => { last.current = event.target as Node }}>
      {children}
    </div>
  )
}

/** How much of the next thing in a strip is left in sight, in dp. */
const PEEK = 28

/**
 * `LazyRow` for a few things of different widths: chips, faces, people. In the middle of the screen while they fit,
 * when [centred].
 */
export function Strip({ children, class: name = '', centred = false }: {
  children: ComponentChildren
  class?: string
  centred?: boolean
}) {
  const view = useRef<HTMLDivElement>(null)
  const track = useRef<HTMLDivElement>(null)
  const offset = useRef(0)
  const place = (wanted: number) => {
    if (!view.current || !track.current) return
    const furthest = Math.max(0, toDp(track.current.offsetWidth - view.current.offsetWidth))
    offset.current = Math.max(0, Math.min(furthest, wanted))
    track.current.style.transform = `translateX(${rem(-offset.current)})`
  }
  const reveal = (target: HTMLElement) => {
    if (!view.current || !track.current) return
    let item = target
    while (item.parentElement && item.parentElement !== track.current) item = item.parentElement
    const width = toDp(view.current.offsetWidth)
    const left = toDp(item.offsetLeft)
    const right = left + toDp(item.offsetWidth)
    if (left - PEEK < offset.current) place(left - PEEK)
    else if (right + PEEK > offset.current + width) place(right + PEEK - width)
  }
  // Chips come and go under the focus, and fewer of them may leave the strip slid past its end.
  useLayoutEffect(() => {
    const at = document.activeElement
    if (at instanceof HTMLElement && track.current?.contains(at)) reveal(at)
    else if (offset.current > 0) place(0)
  })
  return (
    <div
      ref={view} class={`strip ${centred ? 'centred' : ''} ${name}`}
      onFocusIn={(event) => { if (!wasPointed()) reveal(event.target as HTMLElement) }}
    >
      <div ref={track} class="strip-track">{children}</div>
    </div>
  )
}

/**
 * A light that runs round the edge of whatever it is put in (`TravellingGlow.kt`).
 *
 * Three strokes, the widest faintest, because a blur is dear. Chromium 68 has no conic gradient to turn.
 */
export function Glow({ radius, faint = false }: { radius: number; faint?: boolean }) {
  const ring = (width: number, opacity: number) => (
    <rect x="0" y="0" width="100%" height="100%" rx={rem(radius)} pathLength={100} stroke-width={rem(width)} opacity={opacity} />
  )
  return <svg class={`glow ${faint ? 'faint' : ''}`} aria-hidden="true">{ring(13.5, 0.06)}{ring(7.2, 0.16)}{ring(3, 0.7)}</svg>
}
