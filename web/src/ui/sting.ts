/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import diveSound from './sounds/splash_dive.mp3'
import introSound from './sounds/splash_intro.mp3'

/**
 * The sound of the splash, in the two clips of `SplashScreen.kt`: the build and the hit at launch, and the whoosh
 * when the picture dives. Two, because the hold between them is as long as the catalogue takes.
 *
 * A browser may keep a page silent until it is clicked, and then the splash is silent.
 */
export function startSting(): { dive: () => void } {
  const [intro, dive] = [open(introSound), open(diveSound)]
  play(intro)
  return { dive: () => play(dive) }
}

/** What has not ended yet. A television may have one player for all sound, so nothing is kept a moment too long. */
const sounding = new Set<HTMLAudioElement>()

/** Before something is played: a set that has one player for all sound needs it back. */
export const hush = () => sounding.forEach(release)

function open(address: string): HTMLAudioElement {
  const audio = new Audio(address)
  audio.preload = 'auto'
  audio.onended = audio.onerror = () => release(audio)
  sounding.add(audio)
  return audio
}

function play(audio: HTMLAudioElement): void {
  if (sounding.has(audio)) audio.play().catch(() => release(audio))
}

function release(audio: HTMLAudioElement): void {
  if (!sounding.delete(audio)) return
  audio.pause()
  audio.removeAttribute('src')
  audio.load()
}
