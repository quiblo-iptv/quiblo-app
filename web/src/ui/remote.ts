/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RemoteKey } from '../platform/platform'

/**
 * The remote: where the focus goes, and who hears a key first.
 *
 * Each engine has its own idea of what is to the right of something, and Chromium 68 has none, so this is ours.
 * A press goes to the element with the focus and up through whatever holds it, as a `remote` event. Whoever
 * answers it calls `preventDefault()`. What nobody answers is an arrow that moves the focus, an OK that clicks, or
 * a Back that the app takes.
 *
 * What can have the focus carries `data-f`. The real focus of the page is used, so that a screen reader and the
 * `:focus` style agree with it.
 */
type Direction = 'up' | 'down' | 'left' | 'right'

const FOCUSABLE = '[data-f]'
const LAYER = '[data-layer]'
/** How long OK is held before it means something else. Android's own. */
const LONG_PRESS_MILLIS = 500

export const REMOTE_EVENT = 'remote'
export const LONG_PRESS_EVENT = 'longpress'
/** Text from a phone, for the field that has the focus. */
export const TEXT_EVENT = 'remotetext'
/** The next letters for that field, or null for the last one to go. */
export const TYPED_EVENT = 'remotetyped'

let backHandler: () => void = () => {}
/** Where the focus last was, and on which layer. */
let lastRect: Rect | null = null
let lastLayer: Element | null = null
/** Set while a pointer moves the focus, when nothing should slide away under it. */
let isPointing = false
/** Set while a press is one more of a key that is held, or of a wheel that is still turning. */
let isRepeating = false

export interface Rect { left: number; top: number; right: number; bottom: number }

export const wasPointed = () => isPointing
export const wasHeld = () => isRepeating

/** The screen in front. Layers are drawn in order, and a hidden one has no size. */
export function currentLayer(): HTMLElement {
  const layers = document.querySelectorAll<HTMLElement>(LAYER)
  for (let i = layers.length - 1; i >= 0; i--) {
    const layer = layers[i] as HTMLElement
    if (layer.offsetParent !== null || layer.getClientRects().length > 0) return layer
  }
  return document.body
}

export function focused(): HTMLElement | null {
  const element = document.activeElement
  return element instanceof HTMLElement && element !== document.body ? element : null
}

export function focus(element: HTMLElement): void {
  element.focus({ preventScroll: true })
}

/** The one a screen asks for, or its first. */
export function focusFirst(within: HTMLElement = currentLayer()): boolean {
  const wanted = within.querySelector<HTMLElement>('[data-f][data-first]')
  const target = wanted && isShown(wanted) ? wanted : Array.from(within.querySelectorAll<HTMLElement>(FOCUSABLE)).find(isShown)
  if (target) focus(target)
  return Boolean(target)
}

/** Sends [key] as if it had been pressed. A phone's presses come in here too. */
export function press(key: RemoteKey): void {
  const layer = currentLayer()
  const at = focused()
  const target = at && layer.contains(at) ? at : layer
  if (!send(target, REMOTE_EVENT, key)) return
  if (key === 'up' || key === 'down' || key === 'left' || key === 'right') move(key)
  else if (key === 'ok') (target === at ? target : null)?.click()
  else if (key === 'back') backHandler()
}

function repeat(key: RemoteKey, isHeld: boolean): void {
  isRepeating = isHeld
  press(key)
  isRepeating = false
}

/**
 * Back from [button] on a screen, which is a click and not a key. Somebody who is filling in a field means the
 * screen the field is on, so there it begins at the button and not at the field.
 */
export function backFrom(button: HTMLElement): void {
  const at = focused()
  const target = at && !isTyping() && currentLayer().contains(at) ? at : button
  if (send(target, REMOTE_EVENT, 'back')) backHandler()
}

function send(target: HTMLElement, name: string, detail: unknown): boolean {
  return target.dispatchEvent(new CustomEvent(name, { bubbles: true, cancelable: true, detail }))
}

export function move(direction: Direction): boolean {
  const layer = currentLayer()
  const from = focused()
  if (!from || !layer.contains(from)) return focusFirst(layer)
  const candidates = Array.from(layer.querySelectorAll<HTMLElement>(FOCUSABLE)).filter((it) => it !== from && isShown(it))
  const best = nearest(rectOf(from), candidates.map(rectOf), direction)
  if (best < 0) return false
  const target = candidates[best] as HTMLElement
  // A group that is walked into gives the focus to the one it marks: the tab that is selected, not the nearest.
  const group = target.closest<HTMLElement>('[data-group]')
  const marked = group && !group.contains(from) ? group.querySelector<HTMLElement>('[data-f][data-current]') : null
  focus(marked && isShown(marked) ? marked : target)
  return true
}

/**
 * Which of [rects] is next from [from]: Android's `FocusFinder`, whose idea of *next* the television app has.
 *
 * What lies straight ahead beats what does not. Among those, the closest wins, and distance ahead counts for far
 * more than distance to the side.
 */
export function nearest(from: Rect, rects: readonly Rect[], direction: Direction): number {
  const vertical = direction === 'up' || direction === 'down'
  const sign = direction === 'down' || direction === 'right' ? 1 : -1
  let best = -1
  let bestScore = Infinity
  for (let i = 0; i < rects.length; i++) {
    const to = rects[i] as Rect
    const [fromNear, fromFar, toNear, toFar] = vertical
      ? [from.top, from.bottom, to.top, to.bottom]
      : [from.left, from.right, to.left, to.right]
    const ahead = sign > 0 ? toNear - fromFar : fromNear - toFar
    // A focused poster is drawn larger than its place, so it overlaps its neighbours a little.
    const slack = Math.min(fromFar - fromNear, toFar - toNear) * 0.4
    if (ahead < -slack) continue
    const [aNear, aFar, bNear, bFar] = vertical
      ? [from.left, from.right, to.left, to.right]
      : [from.top, from.bottom, to.top, to.bottom]
    const gap = Math.max(0, bNear - aFar, aNear - bFar)
    if (!vertical && gap > 0) continue
    const sideways = Math.abs((aNear + aFar) / 2 - (bNear + bFar) / 2)
    const major = Math.max(0, ahead)
    const score = 13 * major * major + gap * gap * 4 + sideways * sideways * 0.05
    if (score < bestScore) {
      bestScore = score
      best = i
    }
  }
  return best
}

function rectOf(element: Element): Rect {
  return element.getBoundingClientRect()
}

function isShown(element: HTMLElement): boolean {
  return element.offsetWidth > 0 && element.offsetHeight > 0
}

/** Starts listening. One caller, once: `app.tsx`. Returns the way to stop. */
export function listen(toKey: (event: KeyboardEvent) => RemoteKey | null, onBack: () => void): () => void {
  backHandler = onBack
  let held: ReturnType<typeof setTimeout> | null = null
  let lastRepeat = 0

  const down = (event: KeyboardEvent) => {
    const key = toKey(event)
    if (!key) {
      // A desk has letters under its fingers. Typing on a field that is only selected begins to fill it in.
      if (event.key.length === 1 && !event.ctrlKey && !event.metaKey && !isTyping()) typeText(event.key, event)
      return
    }
    if (isTyping() && (key === 'left' || key === 'right' || /^\d$/.test(key))) return
    event.preventDefault()
    if (event.repeat) {
      if (key === 'ok') return
      // One move for each frame drawn. A remote held down can be faster than the television.
      if (event.timeStamp - lastRepeat < 60) return
      lastRepeat = event.timeStamp
    }
    const at = focused()
    if (key === 'ok' && at?.hasAttribute('data-long')) {
      held = setTimeout(() => {
        held = null
        send(at, LONG_PRESS_EVENT, null)
      }, LONG_PRESS_MILLIS)
      return
    }
    repeat(key, event.repeat)
  }
  const up = (event: KeyboardEvent) => {
    if (!held || toKey(event) !== 'ok') return
    clearTimeout(held)
    held = null
    press('ok')
  }

  // LG's remote is a pointer as often as it is four arrows, and a desk has a mouse.
  let pointer = { x: -1, y: -1 }
  const over = (event: MouseEvent) => {
    // Something sliding under a pointer that lies still is not the pointer moving.
    if (event.clientX === pointer.x && event.clientY === pointer.y) return
    pointer = { x: event.clientX, y: event.clientY }
    const target = (event.target as Element).closest?.<HTMLElement>(FOCUSABLE)
    if (!target || target === document.activeElement || isTyping()) return
    isPointing = true
    focus(target)
    isPointing = false
  }
  let wheeled = 0
  let turned = 0
  const wheel = (event: WheelEvent) => {
    const isSameTurn = event.timeStamp - turned < 200
    turned = event.timeStamp
    if (event.timeStamp - wheeled < 110) return
    wheeled = event.timeStamp
    const sideways = Math.abs(event.deltaX) > Math.abs(event.deltaY) || event.shiftKey
    const forward = (sideways ? event.deltaX || event.deltaY : event.deltaY) > 0
    repeat(sideways ? (forward ? 'right' : 'left') : (forward ? 'down' : 'up'), isSameTurn)
  }
  const mouseDown = (event: MouseEvent) => {
    // The browser would move the focus to nothing when a click lands between two things.
    if (!(event.target as Element).closest?.('[data-f], input')) event.preventDefault()
    if (event.button === 3) {
      event.preventDefault()
      press('back')
    }
  }
  // An address is pasted far more often than it is typed, and the field may only be selected yet.
  const paste = (event: ClipboardEvent) => {
    const text = event.clipboardData?.getData('text/plain').trim()
    if (text && !isTyping()) typeText(text, event)
  }
  const focusIn = (event: FocusEvent) => {
    const target = event.target as HTMLElement
    lastRect = toPlain(target.getBoundingClientRect())
    lastLayer = target.closest(LAYER)
  }

  // Whatever had the focus can be taken off the page under it: a row whose last film was removed. The focus must
  // land somewhere, and the closest thing to where it was is the least surprising.
  let isChecking = false
  const watch = new MutationObserver(() => {
    if (isChecking || (focused() && currentLayer().contains(focused()))) return
    isChecking = true
    requestAnimationFrame(() => {
      isChecking = false
      rescue()
    })
  })

  document.addEventListener('keydown', down)
  document.addEventListener('keyup', up)
  document.addEventListener('mousemove', over)
  document.addEventListener('wheel', wheel, { passive: true })
  document.addEventListener('mousedown', mouseDown)
  document.addEventListener('focusin', focusIn)
  document.addEventListener('paste', paste)
  watch.observe(document.body, { childList: true, subtree: true })
  return () => {
    document.removeEventListener('keydown', down)
    document.removeEventListener('keyup', up)
    document.removeEventListener('mousemove', over)
    document.removeEventListener('wheel', wheel)
    document.removeEventListener('mousedown', mouseDown)
    document.removeEventListener('focusin', focusIn)
    document.removeEventListener('paste', paste)
    watch.disconnect()
  }
}

/** Puts a lost focus back, as near as possible to where it was. */
export function rescue(): void {
  const layer = currentLayer()
  const at = focused()
  if (at && layer.contains(at)) return
  if (!lastRect || lastLayer !== layer) {
    focusFirst(layer)
    return
  }
  const middle = lastRect
  let best: HTMLElement | null = null
  let distance = Infinity
  layer.querySelectorAll<HTMLElement>(FOCUSABLE).forEach((element) => {
    if (!isShown(element)) return
    const rect = rectOf(element)
    const away = Math.abs(rect.left - middle.left) + Math.abs(rect.top - middle.top) * 2
    if (away < distance) {
      distance = away
      best = element
    }
  })
  if (best) focus(best)
}

function toPlain(rect: DOMRect): Rect {
  return { left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom }
}

export function isTyping(): boolean {
  return document.activeElement instanceof HTMLInputElement
}

/** Gives [text] to the field with the focus, whether or not it is being filled in yet. */
export function typeText(text: string, cause?: Event): void {
  const at = focused()
  if (at && !send(at, TEXT_EVENT, text)) cause?.preventDefault()
}

/** Puts [text] where the next letter goes in the field with the focus, and opens it if it was only selected. */
export function addText(text: string): void {
  sendTyped(text)
}

export function eraseText(): void {
  sendTyped(null)
}

function sendTyped(text: string | null) {
  const at = focused()
  if (at) send(at, TYPED_EVENT, text)
}
