/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import { startSting } from './sting'
import { rem } from './units'

/** The mark: `QuibloMark.kt`, whose numbers these are. [lit] turns the light in its screen on. */
export function Mark({ size, lit = false }: { size: number; lit?: boolean }) {
  return (
    <svg class="mark" viewBox="0 0 100 100" style={{ width: rem(size), height: rem(size) }} aria-hidden="true">
      <defs>
        <mask id="mark-cut" maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100">
          <rect width="100" height="100" fill="#fff" />
          <path d="M61 61L89 89" stroke="#000" stroke-width="21" stroke-linecap="round" />
        </mask>
        <radialGradient id="mark-light" gradientUnits="userSpaceOnUse" cx="50" cy="54" r="33">
          <stop offset="0" stop-color="#FFD58A" />
          <stop offset=".45" stop-color="#FFB648" />
          <stop offset=".8" stop-color="#FF6A3D" stop-opacity=".55" />
          <stop offset="1" stop-color="#FF6A3D" stop-opacity="0" />
        </radialGradient>
      </defs>
      {lit && <rect class="light" x="20.5" y="20.5" width="59" height="59" rx="19.5" fill="url(#mark-light)" />}
      <rect class="ring" x="14" y="14" width="72" height="72" rx="26" fill="none" stroke="#F3F1EC" stroke-width="13"
        mask="url(#mark-cut)" pathLength={100} />
      <path class="tail" d="M62 62L87 87" stroke="#F3F1EC" stroke-width="13" stroke-linecap="round" pathLength={100} />
    </svg>
  )
}

/** `QuibloWordmark.kt`. */
export function Wordmark({ height }: { height: number }) {
  const bowl = (left: number) => <rect x={left} y="30.25" width="45.5" height="41.5" rx="15" />
  return (
    <svg class="wordmark" viewBox="0 0 297 103" style={{ width: rem(height * 297 / 103), height: rem(height) }} role="img" aria-label="quiblo">
      <g fill="none" stroke="#F3F1EC" stroke-width="12.5">
        {bowl(6.25)}{bowl(158.75)}{bowl(245.25)}
        <path d="M51.75 24V103M72.25 24V56.75A15 15 0 0 0 87.25 71.75H102.75A15 15 0 0 0 117.75 56.75V24M117.75 24V78M138.25 24V78M158.75 0V78M224.75 0V78" />
      </g>
      <rect x="132" y="0" width="12.5" height="12.5" rx="3" fill="#F3F1EC" />
    </svg>
  )
}

/**
 * The splash: the mark is drawn, its light comes on, and the app is seen through it. A shorter telling of
 * `SplashScreen.kt`, in transforms alone, because a television is reading a hundred thousand titles behind it.
 */
export function Splash({ version, ready, onDone }: { version: string; ready: boolean; onDone: () => void }) {
  const [isLeaving, setLeaving] = useState(false)
  const started = useRef(Date.now())
  const sting = useRef<ReturnType<typeof startSting> | null>(null)
  useEffect(() => { sting.current = startSting() }, [])
  useEffect(() => {
    if (isLeaving) return
    const passed = Date.now() - started.current
    const wait = ready ? Math.max(0, SHORTEST - passed) : Math.max(0, LONGEST - passed)
    const timer = setTimeout(() => setLeaving(true), wait)
    return () => clearTimeout(timer)
  }, [ready, isLeaving])
  useEffect(() => {
    if (!isLeaving) return
    sting.current?.dive()
    const timer = setTimeout(onDone, DIVE)
    return () => clearTimeout(timer)
  }, [isLeaving])
  return (
    <div class={`splash ${isLeaving ? 'leaving' : ''}`}>
      <div><Mark size={180} lit /><Wordmark height={68} /></div>
      <p>v{version}</p>
    </div>
  )
}

const SHORTEST = 1600
const LONGEST = 5000
/** Android's, because the second clip lands at the end of it. `.splash` in the stylesheet has the same. */
const DIVE = 700

// --- Faces ------------------------------------------------------------------------------------------------------

/** `AvatarFace.kt`: what a profile stores is the key. */
export const avatarFaces: readonly { key: string; icon: IconName; colour: string }[] = [
  { key: 'face', icon: 'face', colour: '#5C6BC0' },
  { key: 'star', icon: 'star', colour: '#EF6C00' },
  { key: 'pets', icon: 'pets', colour: '#00897B' },
  { key: 'games', icon: 'games', colour: '#8E24AA' },
  { key: 'music', icon: 'music', colour: '#D81B60' },
  { key: 'rocket', icon: 'rocket', colour: '#1E88E5' },
  { key: 'football', icon: 'football', colour: '#43A047' },
  { key: 'sofa', icon: 'sofa', colour: '#6D4C41' },
]
const fallbackColours = ['#3949AB', '#00838F', '#6A1B9A', '#AD1457', '#2E7D32', '#E65100']
const GENERATED = 'boring:'
export const OFFERED_FACES = 12
export const offeredFace = (name: string, index: number) => `${GENERATED}${name.trim() || 'quiblo'}#${index}`

export function Avatar({ name, avatar, size }: { name: string; avatar: string | null; size: number }) {
  if (avatar?.startsWith(GENERATED)) return <GeneratedFace seed={avatar.slice(GENERATED.length)} size={size} />
  const face = avatarFaces.find((it) => it.key === avatar)
  const style = {
    width: rem(size), height: rem(size), fontSize: rem(size * 0.42), lineHeight: rem(size),
    background: face?.colour ?? fallbackColours[Math.abs(hash(name)) % fallbackColours.length],
  }
  return (
    <span class="avatar" style={style}>
      {face ? <Icon name={face.icon} size={size * 0.55} /> : (Array.from(name.trim())[0] ?? '?').toUpperCase()}
    </span>
  )
}

/** Java's `String.hashCode`, in which the generated faces are written. */
function hash(text: string): number {
  let value = 0
  for (let i = 0; i < text.length; i++) value = ((value << 5) - value + text.charCodeAt(i)) | 0
  return value
}

const palette = ['#92A1C6', '#146A7C', '#F0AB3D', '#C271B4', '#C20D90']

/** `BoringAvatar.kt`, after boring-avatars' *beam*: the same seed is the same face on every platform. */
function GeneratedFace({ seed, size }: { seed: string; size: number }) {
  const face = useMemo(() => beam(seed), [seed])
  const mouth = 19 + face.mouthSpread
  return (
    <svg class="avatar" viewBox="0 0 36 36" style={{ width: rem(size), height: rem(size) }} aria-hidden="true">
      <rect width="36" height="36" fill={face.background} />
      <rect width="36" height="36" rx={face.isCircle ? 36 : 6} fill={face.wrapper}
        transform={`translate(${face.x} ${face.y}) rotate(${face.rotate} 18 18) scale(${face.scale})`} />
      <g transform={`translate(${face.faceX} ${face.faceY}) rotate(${face.faceRotate} 18 18)`}>
        {face.isMouthOpen
          ? <path d={`M15 ${mouth}c2 1 4 1 6 0`} stroke={face.ink} fill="none" stroke-linecap="round" />
          : <path d={`M13 ${mouth}a5 3.75 0 0 0 10 0z`} fill={face.ink} />}
        <rect x={14 - face.eyeSpread} y="14" width="1.5" height="2" rx="1" fill={face.ink} />
        <rect x={20 + face.eyeSpread} y="14" width="1.5" height="2" rx="1" fill={face.ink} />
      </g>
    </svg>
  )
}

export function beam(seed: string) {
  const number = Math.abs(hash(seed))
  const digit = (place: number) => Math.floor(number / 10 ** place) % 10
  const isEven = (place: number) => digit(place) % 2 === 0
  const unit = (range: number, place?: number) => (place !== undefined && isEven(place) ? -(number % range) : number % range)
  const nudged = (value: number) => (value < 5 ? value + 4 : value)
  const wrapper = palette[number % palette.length] as string
  const x = nudged(unit(10, 1))
  const y = nudged(unit(10, 2))
  const [red, green, blue] = [1, 3, 5].map((at) => parseInt(wrapper.slice(at, at + 2), 16)) as [number, number, number]
  return {
    background: palette[(number + 13) % palette.length] as string,
    wrapper,
    ink: (red * 299 + green * 587 + blue * 114) / 1000 >= 128 ? '#000' : '#fff',
    x, y,
    rotate: unit(360),
    scale: 1 + unit(3) / 10,
    isCircle: isEven(1),
    isMouthOpen: isEven(2),
    eyeSpread: unit(5),
    mouthSpread: unit(3),
    faceRotate: unit(10, 3),
    faceX: x > 6 ? x / 2 : unit(8, 1),
    faceY: y > 6 ? y / 2 : unit(7, 2),
  }
}
