// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { WindowSize } from '../../src/platform/platform'
import { Frame } from '../../src/ui/frame'
import { Chip } from '../../src/ui/parts'
import { t } from '../../src/ui/strings'
import { at, keys, layOutInOrder, show, type Screen } from './fakes'

let screen: Screen
let tell: (size: WindowSize) => void
const frame = {
  watch: vi.fn((onSize: (size: WindowSize) => void) => { tell = onSize; return () => {} }),
  minimize: vi.fn(), toggleMaximized: vi.fn(), close: vi.fn(), drag: vi.fn(),
}

beforeEach(async () => {
  layOutInOrder()
  vi.useFakeTimers()
  screen = await show(<><Chip first label="Film" selected={false} onPress={() => {}} /><Frame frame={frame} /></>)
})
afterEach(async () => {
  await screen.close()
  vi.useRealTimers()
  vi.clearAllMocks()
})

const button = (label: string) => screen.root.querySelector<HTMLElement>(`[aria-label="${label}"]`)
const edge = () => screen.root.querySelector<HTMLElement>('.frame') as HTMLElement
const mouse = (target: Element, type: string, detail = 1, which = 0) =>
  target.dispatchEvent(new MouseEvent(type, { bubbles: true, cancelable: true, detail, button: which }))

describe('the frame of a window', () => {
  it('has a button for each thing, and the middle one goes both ways', async () => {
    button(t('web_window_minimize'))?.click()
    button(t('web_window_maximize'))?.click()
    await act(async () => tell('maximized'))
    expect(button(t('web_window_maximize'))).toBeNull()
    button(t('web_window_restore'))?.click()
    button(t('web_window_close'))?.click()
    expect([frame.minimize, frame.toggleMaximized, frame.close].map((it) => it.mock.calls.length)).toEqual([1, 2, 1])
    expect(frame.drag).not.toHaveBeenCalled()
  })

  it('is taken by its edge, and not by a button or with another button of the mouse', () => {
    mouse(edge(), 'mousedown')
    expect(frame.drag).toHaveBeenCalledOnce()
    mouse(edge(), 'mousedown', 2)
    expect(frame.toggleMaximized).toHaveBeenCalledOnce()
    mouse(button(t('web_window_close')) as HTMLElement, 'mousedown')
    mouse(edge(), 'mousedown', 1, 2)
    expect(frame.drag).toHaveBeenCalledOnce()
  })

  it('is out of the reach of the arrows', async () => {
    document.querySelector<HTMLElement>('[data-f]')?.focus()
    await keys('up', 'right', 'down')
    expect(at()).toBe('Film')
  })

  it('goes away when the mouse lies still, and is not there in full screen', async () => {
    expect(edge().className).toContain('awake')
    await act(async () => { vi.advanceTimersByTime(3000) })
    expect(edge().className).not.toContain('awake')
    await act(async () => { mouse(document.body, 'mousemove') })
    expect(edge().className).toContain('awake')
    await act(async () => tell('full'))
    expect(edge()).toBeNull()
  })
})
