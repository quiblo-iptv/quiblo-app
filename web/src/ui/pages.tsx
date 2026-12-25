/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren, RefObject } from 'preact'
import { useId, useLayoutEffect, useRef } from 'preact/hooks'
import { BackButton } from './back'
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
      <BackButton />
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

/** `TravellingGlow.kt`: the width and the brightness of each stroke, and how far the light reaches from its middle. */
const BLOOM = [[13.5, 0.1], [7.2, 0.26], [3, 1]] as const
const REACH = 0.08 * 2 * Math.PI
/** So many that no step between two is seen. */
const STEPS = 24
/** Further than the corner of anything it is put in. */
const FAR = 4000

/**
 * The light as wedges about the middle, each narrower than the one before and all of them faint. Where they lie over
 * one another it is bright, and from there it fades to nothing on both sides.
 */
const wedges = Array.from({ length: STEPS }, (_, i) => {
  const angle = REACH * (1 - i / STEPS)
  const [x, y] = [Math.round(-FAR * Math.cos(angle)), Math.round(FAR * Math.sin(angle))]
  // Each takes the brightness one step further, through all that lie under it.
  return <path key={i} d={`M0 0L${x} ${y}V${-y}z`} opacity={1 / (STEPS - i)} />
})

/**
 * A point of light that runs round the edge of whatever it is put in, and fades behind it (`TravellingGlow.kt`).
 *
 * As there, it is the light that turns, about the middle, and the edge stands still and shows what falls on it. So it
 * is slow along the middle of a side and flies round the corners. Chromium 68 has no conic gradient, so the light is
 * made of [wedges].
 */
export function Glow({ radius, intensity = 1 }: { radius: number; intensity?: number }) {
  const edge = useId()
  return (
    <svg class="glow" aria-hidden="true">
      <mask id={edge} maskUnits="userSpaceOnUse" x="-10%" y="-50%" width="120%" height="200%">
        {BLOOM.map(([width, brightness]) => (
          <rect
            key={width} width="100%" height="100%" rx={rem(radius)} stroke-width={rem(width)}
            stroke-opacity={brightness * intensity}
          />
        ))}
      </mask>
      <g mask={`url(#${edge})`}>
        <svg x="50%" y="50%" overflow="visible"><g class="light">{wedges}</g></svg>
      </g>
    </svg>
  )
}
