/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useLayoutEffect, useRef, useState } from 'preact/hooks'
import { useListener, usePlatform, useRemote } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import { focus, move, TEXT_EVENT, TYPED_EVENT } from './remote'
import { t } from './strings'

/** The controls every screen is made of. Each is the television app's composable of the same name, less its `Tv`. */

interface Pressable {
  readonly onPress: () => void
  /** Has the focus when its screen opens. */
  readonly first?: boolean
  /** Has it when the `data-group` it is in is walked into. What is selected has it anyway. */
  readonly current?: boolean
  readonly class?: string
}

const common = (first?: boolean) => ({ 'data-f': true, 'data-first': first || undefined, tabIndex: -1 })

export function Chip({ label, selected, onPress, first, current, class: name = '' }: Pressable & { label: string; selected: boolean }) {
  return (
    <div {...common(first)} class={`chip ${selected ? 'selected' : ''} ${name}`} role="button" data-current={selected || current || undefined}
      onClick={onPress} dir="auto">{label}</div>
  )
}

/** A whole row of a list that does one thing (`TvFocusRow.kt`). */
export function FocusRow({ children, onPress, first, current, class: name = '' }: Pressable & { children: ComponentChildren }) {
  return <div {...common(first)} data-current={current || undefined} class={`focus-row ${name}`} role="button" onClick={onPress}>{children}</div>
}

export function Toggle({ label, on, onToggle, first }: { label: string; on: boolean; onToggle: (on: boolean) => void; first?: boolean }) {
  return (
    <div {...common(first)} class={`toggle ${on ? 'on' : ''}`} role="switch" aria-checked={on} onClick={() => onToggle(!on)}>
      <span>{label}</span><i><b /></i>
    </div>
  )
}

/** The white button of a detail page and of Home's slider. */
export function ActionButton({ icon, label, onPress, first, class: name = '' }: Pressable & { icon?: IconName; label: string }) {
  return (
    <div {...common(first)} class={`action ${name}`} role="button" onClick={onPress}>
      {icon && <Icon name={icon} size={20} />}<span>{label}</span>
    </div>
  )
}

export function IconButton({ icon, label, onPress, first, class: name = '', size = 24 }: Pressable & { icon: IconName; label: string; size?: number }) {
  return (
    <div {...common(first)} class={`icon-button ${name}`} role="button" aria-label={label} onClick={onPress}>
      <Icon name={icon} size={size} />
    </div>
  )
}

/** A letter can be two of JavaScript's characters. */
const withoutLast = (text: string) => Array.from(text).slice(0, -1).join('')

export interface TextFieldProps {
  readonly value: string
  readonly onChange: (value: string) => void
  readonly label: string
  readonly type?: 'text' | 'url' | 'password'
  readonly first?: boolean
  /** Enter ends the typing, where it would otherwise go to the field below. */
  readonly last?: boolean
  readonly onEnter?: () => void
}

/**
 * A field that can be walked over without opening the keyboard (`TvTextField.kt`): OK begins, and an arrow up or
 * down, Back or Enter ends. A television puts its keyboard over half of the screen the moment a real field has the
 * focus, so there is none until somebody means to type.
 */
export function TextField({ value, onChange, label, type = 'text', first, last, onEnter }: TextFieldProps) {
  const [isEditing, setEditing] = useState(false)
  const { hasScreenKeyboard } = usePlatform()
  const box = useRemote<HTMLDivElement>((key) => {
    if (!isEditing) return false
    if (key === 'up' || key === 'down') {
      stop()
      move(key)
      return true
    }
    if (key === 'back') {
      stop()
      return true
    }
    if (key === 'ok') {
      stop()
      if (onEnter) onEnter()
      else if (!last) move('down')
      return true
    }
    return false
  })
  const latest = useRef(value)
  latest.current = value
  const input = useRef<HTMLInputElement>(null)
  const rest = useListener<HTMLDivElement>(TEXT_EVENT, (event) => {
    event.preventDefault()
    const text = (event as CustomEvent<string>).detail
    // To a field that is only selected, a phone sends all of it. A letter from a keyboard goes on the end.
    if (text.length > 1) onChange(text)
    else {
      onChange(latest.current + text)
      setEditing(true)
    }
  })
  // Quiblo Remote types here as a keyboard would: what it sends goes in where the next letter does.
  useLayoutEffect(() => {
    const whole = box.current
    const typed = (event: Event) => {
      event.preventDefault()
      const text = (event as CustomEvent<string | null>).detail
      const field = input.current
      if (field) {
        const to = field.selectionEnd ?? field.value.length
        const from = field.selectionStart ?? to
        const start = text === null && from === to ? withoutLast(field.value.slice(0, to)).length : from
        field.setRangeText(text ?? '', start, to, 'end')
        field.dispatchEvent(new Event('input', { bubbles: true }))
      } else {
        latest.current = text === null ? withoutLast(latest.current) : latest.current + text
        onChange(latest.current)
        // The phone is the keyboard. The television's own would come up over what is being found.
        if (!hasScreenKeyboard) setEditing(true)
      }
    }
    whole?.addEventListener(TYPED_EVENT, typed)
    return () => whole?.removeEventListener(TYPED_EVENT, typed)
  })
  const stop = () => {
    setEditing(false)
    if (rest.current) focus(rest.current)
  }
  useLayoutEffect(() => {
    const field = input.current
    if (!isEditing || !field) return
    field.focus({ preventScroll: true })
    field.setSelectionRange(field.value.length, field.value.length)
    // A phone's text goes in where the next letter would.
    const insert = (event: Event) => {
      event.preventDefault()
      const end = field.value.length
      field.setRangeText((event as CustomEvent<string>).detail, field.selectionStart ?? end, field.selectionEnd ?? end, 'end')
      field.dispatchEvent(new Event('input', { bubbles: true }))
    }
    field.addEventListener(TEXT_EVENT, insert)
    return () => field.removeEventListener(TEXT_EVENT, insert)
  }, [isEditing])

  const typed = {
    ref: input, class: 'field', value, placeholder: label, autocomplete: 'off', autocapitalize: 'off', spellcheck: false, dir: 'auto',
    inputMode: type === 'url' ? 'url' : 'text',
    onInput: (event: Event) => onChange((event.currentTarget as HTMLInputElement).value),
    onBlur: () => setEditing(false),
  } as const
  return (
    <div ref={box} class="field-box">
      <div ref={rest} {...common(first)} class={`field ${value ? '' : 'empty'}`} role="textbox" aria-label={label}
        onClick={() => setEditing(true)} dir="auto" style={isEditing ? { visibility: 'hidden' } : {}}>
        {value ? (type === 'password' ? '•'.repeat(value.length) : value) : label}
      </div>
      {isEditing && (type === 'password' ? <input type="password" {...typed} /> : <input type="text" {...typed} />)}
    </div>
  )
}

export function Message({ children }: { children: ComponentChildren }) {
  return <div class="message">{children}</div>
}

/** Appears only when the wait is long enough to be noticed. */
export function Spinner() {
  return <div class="spinner" role="status" aria-label={t('web_loading')}><i /></div>
}

export function RatingBadge({ rating }: { rating: number }) {
  return <span class="badge">★ {rating.toFixed(1)}</span>
}

/** A question in front of everything else. It is a layer: the focus cannot leave it. */
export function Dialog({ title, children, onBack }: { title: string; children: ComponentChildren; onBack: () => void }) {
  const ref = useRemote<HTMLDivElement>((key) => key === 'back' && (onBack(), true))
  useKeptFocus(ref)
  return (
    <div ref={ref} class="dialog" data-layer role="dialog" aria-label={title}>
      <div><h2 dir="auto">{title}</h2>{children}</div>
    </div>
  )
}

/** Gives the focus to a layer while it is there, and back to what had it afterwards. */
export function useKeptFocus(ref: { current: HTMLElement | null }): void {
  // Before the next frame: `rescue` moves the focus into a new layer then, and what had it would not be known.
  useLayoutEffect(() => {
    const before = document.activeElement
    const within = ref.current
    if (within && !within.contains(before)) {
      const target = within.querySelector<HTMLElement>('[data-f][data-first]') ?? within.querySelector<HTMLElement>('[data-f]')
      if (target) focus(target)
    }
    return () => {
      if (before instanceof HTMLElement && document.body.contains(before)) requestAnimationFrame(() => focus(before))
    }
  }, [])
}
