/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { h, render } from 'preact'
import { act } from 'preact/test-utils'
import { vi } from 'vitest'
import type { Library, RefreshOutcome, Storage, Topic } from '../../src/core/library'
import type { Category, Channel, MediaKind, Profile, Settings, Source } from '../../src/core/model'
import type {
  KnownPhone, PhoneHandlers, PhoneLink, Platform, RemoteHandlers, RemoteKey, RemoteLink,
} from '../../src/platform/platform'
import { AppContext } from '../../src/ui/hooks'
import type { Navigation } from '../../src/ui/navigation'
import { NavigationContext } from '../../src/ui/navigation'
import type { Receiver } from '../../src/ui/receiver'
import { focused, press } from '../../src/ui/remote'

/** What the screens are tested on: a library in memory, a machine that does nothing, and a remote. */

type Deep<T> = { [K in keyof T]?: T[K] extends (...args: never[]) => unknown ? T[K] : Partial<T[K]> }

export function memoryStorage(): Storage {
  const records = new Map<string, unknown>()
  return {
    get: async <T>(key: string) => records.get(key) as T | undefined,
    set: async (key, value) => { records.set(key, value) },
    remove: async (key) => { records.delete(key) },
    keys: async (prefix) => [...records.keys()].filter((it) => it.startsWith(prefix)),
  }
}

export const settings: Settings = {
  seekSeconds: 10, bufferMode: 'BALANCED', maxBitrate: null, autoNextSeconds: 5,
  subtitleStyle: { textSize: 'MEDIUM', textColor: 'WHITE', background: 'BLACK', backgroundOpacity: 'SOLID' },
  hiddenTabs: [], hiddenScripts: [], showLiveInSearch: false, mergeDuplicateTitles: false, mergeCategories: false,
  ambientPlayer: true, checkUpdates: true,
}

export const profile = (id: number, name: string): Profile => ({ id, name, isGuest: false, avatar: null })

export const source = (id: number, name: string, change: Partial<Source> = {}): Source => ({
  id, name, kind: 'XTREAM', url: 'http://example.invalid:8080', createdAt: 0, lastRefreshedAt: null, liveFormat: 'AUTO',
  allowedLiveFormats: null, ...change,
})

export const channel = (id: number, name: string, change: Partial<Channel> = {}): Channel => ({
  id, sourceId: 1, key: `key-${id}`, name, kind: 'VOD', streamUrl: `http://example.invalid/${id}`, tvgId: null, logoUrl: null,
  group: 'All', providerStreamId: null, addedAt: null, order: id, searchTitle: name.toLowerCase(), identityYear: null,
  scriptMask: 0, ...change,
})

export const category = (title: string, change: Partial<Category> = {}): Category =>
  ({ kind: 'LIVE', title, displayTitle: title, itemCount: 1, isHidden: false, ...change })

export const added: RefreshOutcome = { ok: true, sourceId: 1, count: 3, skipped: 0 }

/** What the fake library starts with. */
export interface Held {
  readonly profiles?: readonly Profile[]
  readonly active?: Profile | null
  readonly sources?: readonly Source[]
  readonly settings?: Partial<Settings>
  readonly categories?: Partial<Record<MediaKind, readonly Category[]>>
  readonly hasKey?: boolean
}

/** Keeps profiles, sources, settings and categories as the real one does. Everything else answers with nothing. */
export function fakeLibrary(overrides: Deep<Library> = {}, held: Held = {}): Library {
  const listeners = new Set<{ readonly topics: readonly Topic[]; readonly listener: () => void }>()
  const emit = (topic: Topic) => [...listeners].forEach((it) => it.topics.includes(topic) && it.listener())
  let people = [...held.profiles ?? []]
  let active = held.active ?? null
  let sources = [...held.sources ?? []]
  let current: Settings = { ...settings, ...held.settings }
  let hasKey = held.hasKey ?? false
  const categories: Record<MediaKind, readonly Category[]> = { LIVE: [], VOD: [], SERIES: [], ...held.categories }
  const none = async () => null
  const nothing = async () => {}
  const changeCategories = (kind: MediaKind, change: (all: Category[]) => Category[]) => {
    categories[kind] = change([...categories[kind]])
    emit('categories')
  }

  const library: Library = {
    open: nothing,
    on(topics, listener) {
      const it = { topics, listener }
      listeners.add(it)
      return () => { listeners.delete(it) }
    },
    profiles: {
      all: () => people,
      active: () => active,
      select: async (id) => { active = people.find((it) => it.id === id) ?? null; emit('profiles') },
      signOut: async () => { active = null; emit('profiles') },
      add: async (name, avatar) => {
        if (!name.trim() || people.some((it) => it.name === name.trim())) return null
        const it: Profile = { id: people.length + 1, name: name.trim(), isGuest: false, avatar }
        people = [...people, it]
        emit('profiles')
        return it
      },
      rename: async (id, name) => {
        if (!name.trim() || people.some((it) => it.name === name.trim() && it.id !== id)) return false
        people = people.map((it) => (it.id === id ? { ...it, name: name.trim() } : it))
        emit('profiles')
        return true
      },
      setAvatar: async (id, avatar) => { people = people.map((it) => (it.id === id ? { ...it, avatar } : it)); emit('profiles') },
      remove: async (id) => { people = people.filter((it) => it.id !== id); emit('profiles') },
      startGuest: async (name) => {
        active = { id: 99, name, isGuest: true, avatar: null }
        emit('profiles')
        return active
      },
      ...overrides.profiles,
    },
    sources: {
      all: () => sources,
      active: () => sources[0] ?? null,
      add: (form) => {
        sources = [...sources, source(sources.length + 1, form.name, { url: form.url, kind: form.username ? 'XTREAM' : 'M3U' })]
        emit('sources')
        return Promise.resolve(added)
      },
      edit: () => Promise.resolve(added),
      refresh: async () => added,
      refreshStale: nothing,
      remove: async (id) => { sources = sources.filter((it) => it.id !== id); emit('sources') },
      username: async () => '',
      ...overrides.sources,
    },
    settings: {
      current: () => current,
      set: async (key, value) => { current = { ...current, [key]: value }; emit('settings') },
      setTabHidden: async (tab, hidden) => {
        current = { ...current, hiddenTabs: current.hiddenTabs.filter((it) => it !== tab).concat(hidden ? tab : []) }
        emit('settings')
      },
      ...overrides.settings,
    },
    catalogue: {
      isEmpty: () => true,
      categories: (kind, includeHidden) => categories[kind].filter((it) => includeHidden || !it.isHidden),
      browse: () => [],
      rows: () => [],
      search: () => ({ live: [], films: [], series: [] }),
      filters: () => ({ genres: [], years: [] }),
      recentlyAdded: () => ({ items: [], orderedByDate: false }),
      favourites: () => [],
      isFavourite: () => false,
      toggleFavourite: nothing,
      versions: () => [],
      find: () => null,
      hideCategory: async (kind, title, isHidden) =>
        changeCategories(kind, (all) => all.map((it) => (it.title === title ? { ...it, isHidden } : it))),
      renameCategory: async (kind, title, name) =>
        changeCategories(kind, (all) => all.map((it) => (it.title === title ? { ...it, displayTitle: name ?? title } : it))),
      moveCategory: async (kind, title, by) => changeCategories(kind, (all) => {
        const from = all.findIndex((it) => it.title === title)
        all.splice(from + by, 0, ...all.splice(from, 1))
        return all
      }),
      ...overrides.catalogue,
    },
    guide: { nowNext: () => [], schedule: () => [], refresh: async () => false, ...overrides.guide },
    history: {
      continueWatching: () => [], resumePosition: () => 0, entry: () => null, lastEpisode: () => null, save: nothing,
      remove: nothing, watched: nothing, ...overrides.history,
    },
    seen: {
      list: () => [], at: () => null, toggle: async (channel) => ({ channel, removed: [] }), undo: nothing, ...overrides.seen,
    },
    picks: {
      genres: () => [], cachedDeck: () => null, rememberDeck: () => {},
      deal: async () => [], answers: () => [], wanted: () => [], answer: () => {}, takeBack: () => null, forgetRefusals: () => {},
      startOver: () => {}, open: (cards) => cards, ...overrides.picks,
    },
    titles: {
      get hasKey() { return hasKey },
      saveKey: async () => { hasKey = true; emit('titles'); return 'accepted' as const },
      clearKey: async () => { hasKey = false; emit('titles') },
      cached: () => null, metadata: none, refreshMetadata: async () => 'unavailable' as const, feed: () => [], refreshFeeds: nothing,
      featured: async () => [], opinion: () => 'NONE' as never, setOpinion: nothing,
    },
    playback: {
      addresses: async () => [], series: none, film: none, subtitles: async () => [],
      seriesPreference: () => ({ isMerged: false, isDescending: false }), setSeriesPreference: nothing, arrange: (it) => it,
      diagnose: async () => ({ side: 'unknown', message: '', values: [], advice: '', details: '' }),
      ...overrides.playback,
    },
  }
  // Assigned and not spread, which would read `hasKey` once and for all.
  Object.assign(library.titles, overrides.titles)
  return library
}

export function fakePlatform(overrides: Partial<Platform> = {}): Platform {
  return {
    kind: 'browser',
    version: 'Quiblo/0.38.0 (test)',
    request: async () => { throw new Error('nothing in this test may ask the network') },
    createEngine: () => { throw new Error('nothing in this test plays') },
    remoteKey: () => null,
    ...overrides,
  }
}

/** A phone's side of the link: what was started, and a way to be the phone. */
export function fakePhone(url = 'http://example.invalid:49152/#0123') {
  const phone = {
    handlers: null as PhoneHandlers | null,
    purposes: [] as string[],
    stops: 0,
    link: {
      start: async (purpose, handlers) => {
        phone.purposes.push(purpose)
        phone.handlers = handlers
        return url
      },
      stop: () => {
        phone.handlers = null
        phone.stops++
      },
    } satisfies PhoneLink as PhoneLink,
  }
  return phone
}

/** The radio's side of Quiblo Remote: what was asked of it, and a way to be a phone. */
export function fakeRemote(radio: 'on' | 'off' | 'none' = 'on', way: RemoteLink['way'] = 'bluetooth') {
  const paired: KnownPhone = { name: 'Pixel', key: [1] }
  const remote = {
    radio: radio as Awaited<ReturnType<RemoteLink['open']>>,
    asked: [] as string[],
    id: null as readonly number[] | null,
    handlers: null as RemoteHandlers | null,
    /** What answering yes gives. */
    paired,
  }
  const link: RemoteLink = {
    way,
    open: async (id, phones, handlers) => {
      remote.asked.push(`open ${phones.length}`)
      remote.id = id
      remote.handlers = handlers
      return remote.radio
    },
    close: async () => { remote.asked.push('close') },
    wait: async (isWaiting) => { remote.asked.push(`wait ${isWaiting}`) },
    answer: async (isYes) => {
      remote.asked.push(`answer ${isYes}`)
      remote.handlers?.onState({ question: null, connected: isYes ? [paired.name] : [] })
      return isYes ? paired : null
    },
    forget: async (phone) => { remote.asked.push(`forget ${phone.name}`) },
  }
  return Object.assign(remote, { link })
}

// --- The screen ------------------------------------------------------------------------------------------------

/**
 * jsdom draws nothing, so everything has no size. Here all there is to press is one below the other, in order, and
 * what holds it is large enough for a list to draw the whole of itself.
 */
export function layOutInOrder(): void {
  const size = { configurable: true, get(this: HTMLElement) { return this.hasAttribute('data-f') ? 10 : 2000 } }
  Object.defineProperty(HTMLElement.prototype, 'offsetWidth', size)
  Object.defineProperty(HTMLElement.prototype, 'offsetHeight', size)
  Element.prototype.getClientRects = () => [{}] as unknown as DOMRectList
  Element.prototype.getBoundingClientRect = function () {
    const top = Array.from(document.querySelectorAll('[data-f]')).indexOf(this) * 20
    return { left: 0, right: 10, top, bottom: top + 10, x: 0, y: top, width: 10, height: 10 } as DOMRect
  }
}

export interface Screen {
  readonly library: Library
  readonly platform: Platform
  readonly storage: Storage
  readonly navigation: Navigation
  readonly root: HTMLElement
  close(): Promise<void>
}

/** Draws [children] as the only layer there is, with the parts of the app around them. */
export async function show(
  children: ComponentChildren,
  { library = fakeLibrary(), platform = fakePlatform(), storage = memoryStorage(), receiver }:
    Partial<Pick<Screen, 'library' | 'platform' | 'storage'>> & { receiver?: Receiver } = {},
): Promise<Screen> {
  const root = document.createElement('div')
  root.setAttribute('data-layer', '')
  document.body.append(root)
  const navigation: Navigation = { push: vi.fn(), pop: vi.fn(), replaceTop: vi.fn(), open: vi.fn(), returned: { current: null } }
  const tree = h(AppContext.Provider, {
    value: { library, platform, storage, ...(receiver && { receiver }) },
    children: h(NavigationContext.Provider, { value: navigation, children }),
  })
  await act(async () => { render(tree, root) })
  await settled()
  return {
    library, platform, storage, navigation, root,
    close: () => act(async () => { render(null, root); root.remove() }) as Promise<void>,
  }
}

/** Lets every promise that waits for nothing but another promise come to its end. */
const settled = () => act(async () => { for (let i = 0; i < 20; i++) await Promise.resolve() })

/** Presses keys one after the other, and lets the screen answer each. */
export async function keys(...pressed: RemoteKey[]): Promise<void> {
  for (const key of pressed) {
    await act(async () => { press(key) })
    if (key === 'ok') await settled()
  }
}

export const at = (): string => focused()?.textContent || focused()?.getAttribute('aria-label') || ''

/** Goes to what says [label], with the arrows alone, and fails if they do not lead there. */
export async function walkTo(label: string): Promise<void> {
  for (const direction of ['down', 'up'] as const) {
    for (let last: Element | null = null; document.activeElement !== last;) {
      if (at() === label || focused()?.getAttribute('aria-label') === label) return
      last = document.activeElement
      await keys(direction)
    }
  }
  throw new Error(`the remote does not reach "${label}" and stopped at "${at()}"`)
}

/** Walks to [label] and presses OK. */
export async function choose(label: string): Promise<void> {
  await walkTo(label)
  await keys('ok')
}

/** Fills in the field called [label], as a keyboard or a phone does. */
export async function type(label: string, text: string): Promise<void> {
  await walkTo(label)
  await act(async () => {
    focused()?.dispatchEvent(new CustomEvent('remotetext', { bubbles: true, cancelable: true, detail: text }))
  })
}
