// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readFileSync } from 'node:fs'
import { act } from 'preact/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { Splash } from '../../src/ui/brand'
import { hush, startSting } from '../../src/ui/sting'
import type { Screen } from './fakes'
import { show } from './fakes'

/** What was done to which clip, in order. */
let calls: string[] = []
let isAllowed = true

class FakeAudio {
  preload = ''
  onended: (() => void) | null = null
  onerror: (() => void) | null = null
  private readonly name: string
  constructor(address: string) {
    this.name = address.includes('intro') ? 'intro' : 'dive'
    clips.set(this.name, this)
  }
  play() { calls.push(`${this.name} plays`); return isAllowed ? Promise.resolve() : Promise.reject(new Error('NotAllowedError')) }
  pause() {}
  removeAttribute() {}
  load() { calls.push(`${this.name} is let go`) }
}
const clips = new Map<string, FakeAudio>()

beforeEach(() => {
  calls = []
  isAllowed = true
  vi.useFakeTimers()
  vi.stubGlobal('Audio', FakeAudio)
})
let screen: Screen | null = null
afterEach(async () => {
  hush()
  await screen?.close()
  screen = null
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
const pass = (ms: number) => act(() => vi.advanceTimersByTimeAsync(ms).then(() => {}))

it('plays the first clip with the mark, and the second when the picture dives', async () => {
  const onDone = vi.fn()
  screen = await show(<Splash version="1" ready={false} onDone={onDone} />)
  expect(calls).toEqual(['intro plays'])
  await pass(4900)
  expect(calls).toEqual(['intro plays'])
  await pass(200)
  expect(calls).toEqual(['intro plays', 'dive plays'])
  await pass(700)
  expect(onDone).toHaveBeenCalledOnce()
  // The app is there, and the sound is left to fade.
  expect(calls).toEqual(['intro plays', 'dive plays'])
})

it('is silent where a page may make no sound before it is clicked', async () => {
  isAllowed = false
  const sting = startSting()
  await pass(0)
  expect(calls).toEqual(['intro plays', 'intro is let go'])
  sting.dive()
  await pass(0)
  expect(calls).toEqual(['intro plays', 'intro is let go', 'dive plays', 'dive is let go'])
})

it('gives the sound back when a clip has ended, and when something is about to play', () => {
  const sting = startSting()
  clips.get('intro')?.onended?.()
  expect(calls).toEqual(['intro plays', 'intro is let go'])
  hush()
  expect(calls).toEqual(['intro plays', 'intro is let go', 'dive is let go'])
  sting.dive()
  hush()
  expect(calls).toHaveLength(3)
})

it.each(['splash_intro.mp3', 'splash_dive.mp3'])('has the %s of the Android app', (name) => {
  const read = (path: string) => readFileSync(new URL(path, import.meta.url))
  expect(read(`../../src/ui/sounds/${name}`).equals(read(`../../../feature/designsystem/src/main/res/raw/${name}`))).toBe(true)
})
