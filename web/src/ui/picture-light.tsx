/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useRef } from 'preact/hooks'

/** How often the picture is looked at, and how long the light takes to become the next one (`PictureLight.kt`). */
const LOOK_MILLIS = 400
/** How much of the light is the newest look. The rest is the ones before it, so a flash is not a flash on the wall. */
const NEWEST = 0.5

/** What is left of the picture before it is spread: enough to say where a colour is, and too little to see a face. */
const SEEN = [32, 18] as const
/** Halved on the way down, because a picture made this small in one go is a few of its pixels and not all of them. */
const STEPS = [[128, 72], [64, 36], SEEN] as const
/** How wide the light is painted, before the screen stretches it. */
const PAINTED = 160

/** Where a normal spread has its nine equal parts. Each is one copy of the edge, and all of them together are light. */
const RAYS = [0, 0.28, -0.28, 0.59, -0.59, 0.97, -0.97, 1.59, -1.59] as const
/** How far along the edge a colour has spread where it leaves the picture, and how much further at the screen's end. */
const SPREAD_AT_EDGE = 0.015
const SPREAD_ON_THE_WAY = 0.05
/**
 * How deep into the picture a bar looks, for its own width, and the most of the picture it ever sees. A whole mirror
 * shows what stands further in, and then a dark tree behind a bright sky is a dark stripe in the light of the sky.
 */
const MIRRORED = 0.45
const MOST_MIRRORED = 0.2

const BRIGHTEST = 0.72
/** Where the light has run out, in heights of the screen. A distance and not a share of the bar: light knows no bars. */
const GONE_AFTER = 0.5

/** Where a whole picture of the shape [ratio] is on a screen, or null when it leaves no bars worth lighting. */
export function barsAround(ratio: number, width: number, height: number): { isStacked: boolean; bar: number } | null {
  if (!(ratio > 0) || !(width > 0) || !(height > 0)) return null
  const isStacked = ratio > width / height
  const bar = isStacked ? (height - width / ratio) / 2 : (width - height * ratio) / 2
  return bar / (isStacked ? height : width) > 0.01 ? { isStacked, bar } : null
}

/** How bright the light is at [distance] from the picture, in heights of the screen. */
export function brightnessAt(distance: number): number {
  return BRIGHTEST * Math.pow(Math.max(0, 1 - distance / GONE_AFTER), 2)
}

/**
 * The light a film throws on the bars around it: each colour goes on from where the picture ends (`BUG-148`).
 *
 * The bar is the picture mirrored at its edge, so where the two meet they are the same colour. From there it spreads
 * and dims as light does. It is only ever drawn and never read, because a film straight from a provider may be drawn by
 * this page and not read by it.
 *
 * Two canvases, the one in front fading in and out over the other. The fade is the compositor's, which costs a
 * television nothing, and the painting is a few hundred pixels now and then.
 */
export function PictureLight({ host }: { host: { current: HTMLElement | null } }) {
  const room = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const [back, front] = [...(room.current?.children ?? [])] as HTMLCanvasElement[]
    const steps = STEPS.map(([width, height]) => canvasOf(width, height))
    const seen = canvasOf(...SEEN)
    if (!back || !front) return
    let isFrontUp = false
    let isFirst = true

    const look = () => {
      const video = host.current?.querySelector('video')
      if (!video || video.readyState < 2 || !host.current) return
      const { clientWidth: width, clientHeight: height } = host.current
      const bars = barsAround(video.videoWidth / video.videoHeight, width, height)
      ;(room.current as HTMLElement).style.visibility = bars ? '' : 'hidden'
      if (!bars) return

      let source: HTMLVideoElement | HTMLCanvasElement = video
      for (const step of steps) {
        contextOf(step)?.drawImage(source, 0, 0, step.width, step.height)
        source = step
      }
      const memory = contextOf(seen)
      if (!memory) return
      memory.globalAlpha = isFirst ? 1 : NEWEST
      memory.drawImage(source, 0, 0)
      isFirst = false

      // The one nobody sees is painted, and then shown.
      paint(isFrontUp ? back : front, seen, bars, width, height)
      isFrontUp = !isFrontUp
      front.style.opacity = isFrontUp ? '1' : '0'
    }
    look()
    const timer = setInterval(look, LOOK_MILLIS)
    return () => clearInterval(timer)
  }, [])
  return <div ref={room} class="picture-light" aria-hidden="true"><canvas /><canvas /></div>
}

function paint(
  canvas: HTMLCanvasElement, seen: HTMLCanvasElement, { isStacked, bar: wide }: { isStacked: boolean; bar: number },
  screenWidth: number, screenHeight: number,
): void {
  const scale = PAINTED / screenWidth
  const [width, height] = [PAINTED, Math.round(screenHeight * scale)]
  if (canvas.width !== width || canvas.height !== height) {
    canvas.width = width
    canvas.height = height
  }
  const context = contextOf(canvas)
  if (!context) return
  const bar = wide * scale
  const [along, across] = isStacked ? [width, height] : [height, width]
  const picture = across - 2 * bar
  const mirrored = Math.max(picture / MIRRORED, bar / MOST_MIRRORED)

  // Under its own picture too, so that there is no dark line where the two meet.
  context.setTransform(1, 0, 0, 1, 0, 0)
  if (isStacked) context.drawImage(seen, 0, bar, along, picture)
  else context.drawImage(seen, bar, 0, picture, along)

  for (const [edge, from] of [[bar, 0], [bar + picture, -mirrored]] as const) {
    context.save()
    context.beginPath()
    const start = from === 0 ? 0 : edge
    if (isStacked) context.rect(0, start, along, bar)
    else context.rect(start, 0, bar, along)
    context.clip()
    RAYS.forEach((ray, i) => {
      // Leaning, so that a copy is further from where it began the further it is from the picture.
      const lean = ray * SPREAD_ON_THE_WAY * along / bar
      const shift = ray * SPREAD_AT_EDGE * along
      context.globalAlpha = 1 / (i + 1)
      if (isStacked) {
        context.setTransform(1, 0, lean, -1, shift, edge)
        context.drawImage(seen, 0, from, along, mirrored)
      } else {
        context.setTransform(-1, lean, 0, 1, edge, shift)
        context.drawImage(seen, from, 0, mirrored, along)
      }
    })
    context.restore()

    const outwards = from === 0 ? -bar : bar
    const dark = isStacked
      ? context.createLinearGradient(0, edge, 0, edge + outwards)
      : context.createLinearGradient(edge, 0, edge + outwards, 0)
    for (let stop = 0; stop <= 8; stop++) {
      dark.addColorStop(stop / 8, `rgba(0, 0, 0, ${1 - brightnessAt((stop / 8) * wide / screenHeight)})`)
    }
    context.fillStyle = dark
    if (isStacked) context.fillRect(0, start, along, bar)
    else context.fillRect(start, 0, bar, along)
  }
}

function canvasOf(width: number, height: number): HTMLCanvasElement {
  const canvas = document.createElement('canvas')
  canvas.width = width
  canvas.height = height
  return canvas
}

function contextOf(canvas: HTMLCanvasElement): CanvasRenderingContext2D | null {
  const context = canvas.getContext('2d', { alpha: false })
  if (context) context.imageSmoothingQuality = 'medium'
  return context
}
