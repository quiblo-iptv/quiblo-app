/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useState } from 'preact/hooks'
import type { WindowFrame, WindowSize } from '../platform/platform'
import type { StringId } from './strings'
import { t } from './strings'

/** Over a film it goes away with the controls, as long after the mouse last moved. */
const AWAKE_MILLIS = 3000

const lines = {
  minimize: 'M1 5h8',
  maximize: 'M3 1h4a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2V3a2 2 0 0 1 2-2z',
  restore: 'M2.5 3.5h3a1 1 0 0 1 1 1v3a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-3a1 1 0 0 1 1-1zM4 1.5h2.5a2 2 0 0 1 2 2V6',
  close: 'M1.5 1.5l7 7M8.5 1.5l-7 7',
}

/**
 * The top of the window on a desk, drawn by the app so that it looks like the rest of it: three buttons that float in
 * the corner, and an edge to take the window by. The screens begin at the very top and go on under it.
 *
 * A mouse is all that reaches it. The arrows never do: a phone that is the remote has a television's screen in mind,
 * and a keyboard has its own ways to move a window.
 */
export function Frame({ frame }: { frame: WindowFrame }) {
  const [size, setSize] = useState<WindowSize>('normal')
  const [isAwake, setAwake] = useState(true)
  useEffect(() => frame.watch(setSize), [frame])
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>
    const wake = () => {
      setAwake(true)
      clearTimeout(timer)
      timer = setTimeout(() => setAwake(false), AWAKE_MILLIS)
    }
    wake()
    window.addEventListener('mousemove', wake)
    return () => {
      clearTimeout(timer)
      window.removeEventListener('mousemove', wake)
    }
  }, [])
  if (size === 'full') return null

  const onMouseDown = (event: MouseEvent) => {
    // The focus stays with whatever has it.
    event.preventDefault()
    if (event.button !== 0 || event.target !== event.currentTarget) return
    if (event.detail === 2) frame.toggleMaximized()
    else frame.drag()
  }
  return (
    <div class={`frame ${isAwake ? 'awake' : ''}`} onMouseDown={onMouseDown}>
      <div class="window-buttons">
        <Button name="minimize" label="web_window_minimize" onPress={frame.minimize} />
        {size === 'maximized'
          ? <Button name="restore" label="web_window_restore" onPress={frame.toggleMaximized} />
          : <Button name="maximize" label="web_window_maximize" onPress={frame.toggleMaximized} />}
        <Button name="close" label="web_window_close" onPress={frame.close} />
      </div>
    </div>
  )
}

function Button({ name, label, onPress }: { name: keyof typeof lines; label: StringId; onPress: () => void }) {
  return (
    <div class={`window-button ${name}`} role="button" title={t(label)} aria-label={t(label)} onClick={onPress}>
      <i>
        <svg viewBox="0 0 10 10" aria-hidden="true"><path d={lines[name]} /></svg>
      </i>
    </div>
  )
}
