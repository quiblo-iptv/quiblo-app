/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { createContext } from 'preact'
import { useContext, useEffect, useRef, useState } from 'preact/hooks'
import { usePlatform, useSettled } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'

/** Addresses that gave no picture, so that a title drawn again does not ask again (`TvArtwork.kt`). */
const broken = new Set<string>()
const BROKEN_MAX = 2000

function remember(url: string) {
  if (broken.size >= BROKEN_MAX) broken.delete(broken.values().next().value as string)
  broken.add(url)
}

/** The first of [urls] that is a picture. */
export function useArtwork(urls: readonly (string | null | undefined)[]): { url: string | null; failed: () => void } {
  const [, redraw] = useState(0)
  const url = urls.find((it): it is string => Boolean(it) && !broken.has(it as string)) ?? null
  return {
    url,
    failed: () => {
      if (url) remember(url)
      redraw((it) => it + 1)
    },
  }
}

export function Artwork({ urls, fit = 'cover', icon = 'movie' }: {
  urls: readonly (string | null | undefined)[]
  fit?: 'cover' | 'contain'
  icon?: IconName
}) {
  const platform = usePlatform()
  const { url, failed } = useArtwork(urls)
  const [shown, setShown] = useState<string | null>(null)
  return (
    <div class={`picture ${fit}`}>
      {shown !== url && <div class="placeholder"><Icon name={icon} size={28} /></div>}
      {url && (
        <img
          key={url} class={shown === url ? 'on' : ''} alt="" decoding="async"
          src={platform.relay ? platform.relay(url) : url}
          onLoad={() => setShown(url)} onError={failed}
        />
      )}
    </div>
  )
}

// --- The glow of the room ------------------------------------------------------------------------------------

export type Ambient = { kind: 'none' } | { kind: 'drift' } | { kind: 'artwork'; url: string | null }
export const AmbientContext = createContext<(ambient: Ambient) => void>(() => {})
export const useAmbientSink = () => useContext(AmbientContext)

export type Pools = readonly [string, string] | null
const pools = new Map<string, Pools>()

/** Two soft pools of a picture's own colours behind the screen (`Ambient.kt`). */
export function AmbientBackdrop({ ambient }: { ambient: Ambient }) {
  const platform = usePlatform()
  const wanted = useSettled(ambient.kind === 'artwork' ? ambient.url : null, 180)
  const [layers, setLayers] = useState<readonly Layer[]>([])
  useEffect(() => {
    let isCurrent = true
    const show = (found: Pools) => {
      if (isCurrent) setLayers((before) => [...before.slice(-1), { key: `${wanted}`, pools: found }])
    }
    if (!wanted) show(null)
    else if (pools.has(wanted)) show(pools.get(wanted) ?? null)
    else {
      sample(platform.relay ? platform.relay(wanted) : wanted).then((found) => {
        if (pools.size > 500) pools.clear()
        pools.set(wanted, found)
        show(found)
      })
    }
    return () => { isCurrent = false }
  }, [wanted])
  if (ambient.kind === 'drift') return <div class="ambient drift"><i /><i /></div>
  return <Glow layers={layers} />
}

type Layer = { readonly key: string; readonly pools: Pools }

function Glow({ layers, slow = false }: { layers: readonly Layer[]; slow?: boolean }) {
  return (
    <div class={`ambient ${slow ? 'slow' : ''}`}>
      {layers.map((layer, i) => (
        <div
          key={layer.key} class={i === layers.length - 1 ? 'in' : 'out'}
          style={layer.pools ? {
            background: `radial-gradient(circle at 16% 10%, ${layer.pools[0]}, transparent 72%), `
              + `radial-gradient(circle at 88% 86%, ${layer.pools[1]}, transparent 66%)`,
          } : {}}
        />
      ))}
    </div>
  )
}

/** The same behind a film, whose colours change all the time and must do so slowly. */
export function PoolsBackdrop({ pools: wanted }: { pools: Pools }) {
  const key = wanted ? wanted.join() : ''
  const [layers, setLayers] = useState<readonly Layer[]>([])
  useEffect(() => setLayers((before) => [...before.slice(-1), { key, pools: wanted }]), [key])
  return <Glow layers={layers} slow />
}

/** The strongest and the quietest colour in a picture, or null when its host lets nobody read it. */
function sample(url: string): Promise<Pools> {
  return new Promise((resolve) => {
    const image = new Image()
    image.crossOrigin = 'anonymous'
    image.onerror = () => resolve(null)
    image.onload = () => {
      try {
        const canvas = document.createElement('canvas')
        canvas.width = canvas.height = 6
        const context = canvas.getContext('2d') as CanvasRenderingContext2D
        context.drawImage(image, 0, 0, 6, 6)
        resolve(poolsOf(context.getImageData(0, 0, 6, 6).data))
      } catch {
        resolve(null)
      }
    }
    image.src = url
  })
}

export function poolsOf(pixels: ArrayLike<number>): Pools {
  const found: [number, number][] = []
  for (let i = 0; i + 3 < pixels.length; i += 4) {
    const [hue, saturation, lightness] = hsl(pixels[i] as number, pixels[i + 1] as number, pixels[i + 2] as number)
    if (lightness >= 0.16 && saturation >= 0.12) found.push([hue, saturation])
  }
  if (!found.length) return null
  found.sort((a, b) => a[1] - b[1])
  const glow = ([hue, saturation]: [number, number], alpha: number) =>
    `hsla(${Math.round(hue)}, ${Math.round(Math.max(0.45, saturation) * 100)}%, 42%, ${alpha})`
  return [glow(found[found.length - 1] as [number, number], 0.22), glow(found[0] as [number, number], 0.154)]
}

function hsl(red: number, green: number, blue: number): [number, number, number] {
  const [r, g, b] = [red / 255, green / 255, blue / 255]
  const max = Math.max(r, g, b)
  const min = Math.min(r, g, b)
  const lightness = (max + min) / 2
  const spread = max - min
  if (!spread) return [0, 0, lightness]
  const saturation = spread / (1 - Math.abs(2 * lightness - 1))
  const hue = max === r ? ((g - b) / spread + 6) % 6 : max === g ? (b - r) / spread + 2 : (r - g) / spread + 4
  return [hue * 60, saturation, lightness]
}

// --- The picture behind a catalogue ----------------------------------------------------------------------------

export const BackdropContext = createContext<(urls: readonly string[]) => void>(() => {})
export const useBackdropSink = () => useContext(BackdropContext)

/** The focused title's wide picture, faded into the room on the side of the text (`TvBackdrop.kt`). */
export function Backdrop({ urls }: { urls: readonly string[] }) {
  const platform = usePlatform()
  const { url, failed } = useArtwork(urls)
  const [layers, setLayers] = useState<readonly string[]>([])
  const ready = useRef(new Set<string>())
  const [, redraw] = useState(0)
  useEffect(() => {
    if (url) setLayers((before) => [...before.filter((it) => it !== url), url].slice(-2))
    else setLayers([])
    ready.current.forEach((it) => it !== url && ready.current.delete(it))
  }, [url])
  return (
    <div class="backdrop"><div>
      {layers.map((it) => (
        <img
          key={it} alt="" decoding="async" class={ready.current.has(it) ? 'on' : ''}
          src={platform.relay ? platform.relay(it) : it}
          onLoad={() => { ready.current.add(it); redraw((n) => n + 1) }} onError={failed}
        />
      ))}
    </div></div>
  )
}
