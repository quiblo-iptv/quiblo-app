/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { createContext } from 'preact'
import { useCallback, useContext, useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks'
import type { Library, Storage, Topic } from '../core/library'
import type { Platform, RemoteKey } from '../platform/platform'
import type { Receiver } from './receiver'
import { LONG_PRESS_EVENT, REMOTE_EVENT } from './remote'

export interface App {
  readonly library: Library
  readonly platform: Platform
  /** For what belongs to this installation and to nobody's profile: that the terms were accepted. */
  readonly storage: Storage
  /** Quiblo Remote's way in, where there is one. */
  readonly receiver?: Receiver
}

export const AppContext = createContext<App>(null as unknown as App)
export const useLibrary = () => useContext(AppContext).library
export const usePlatform = () => useContext(AppContext).platform

/** Draws again when anything about [topics] changes. */
export function useTopics(...topics: Topic[]): number {
  const library = useLibrary()
  const [version, setVersion] = useState(0)
  useEffect(() => library.on(topics, () => setVersion((it) => it + 1)), [library, topics.join()])
  return version
}

/**
 * Hears the remote before the focus moves, for [ref] and everything in it. [handler] says whether it took the key.
 *
 * The handler is read when a key arrives, so it never has to be stable.
 */
export function useRemote<T extends HTMLElement>(handler: (key: RemoteKey) => boolean | void) {
  const latest = useRef(handler)
  latest.current = handler
  return useListener<T>(REMOTE_EVENT, useCallback((event) => {
    if (event.defaultPrevented) return
    if (latest.current((event as CustomEvent<RemoteKey>).detail)) event.preventDefault()
  }, []))
}

export function useLongPress<T extends HTMLElement>(handler: () => void) {
  const latest = useRef(handler)
  latest.current = handler
  return useListener<T>(LONG_PRESS_EVENT, useCallback(() => latest.current(), []))
}

/** A ref that listens for [name] for as long as its element is there. */
export function useListener<T extends HTMLElement>(name: string, listener: (event: Event) => void) {
  const ref = useRef<T>(null)
  useLayoutEffect(() => {
    const element = ref.current
    element?.addEventListener(name, listener)
    return () => element?.removeEventListener(name, listener)
  }, [name, listener])
  return ref
}

/** The answer to a question that takes time, and null until it comes. An answer to an old question is dropped. */
export function useAsync<T>(ask: () => Promise<T>, on: readonly unknown[]): { value: T | null; settled: boolean } {
  const [answer, setAnswer] = useState<{ value: T | null; settled: boolean }>({ value: null, settled: false })
  useEffect(() => {
    let isCurrent = true
    setAnswer({ value: null, settled: false })
    ask().then(
      (value) => isCurrent && setAnswer({ value, settled: true }),
      () => isCurrent && setAnswer({ value: null, settled: true }),
    )
    return () => { isCurrent = false }
  }, on)
  return answer
}

/** [value] once it has stopped changing for [millis]. */
export function useSettled<T>(value: T, millis: number): T {
  const [settled, setSettled] = useState(value)
  useEffect(() => {
    if (settled === value) return
    const timer = setTimeout(() => setSettled(value), millis)
    return () => clearTimeout(timer)
  }, [value, millis])
  return settled
}

/** The time, again every [millis]. */
export function useClock(millis: number): number {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), millis)
    return () => clearInterval(timer)
  }, [millis])
  return now
}
