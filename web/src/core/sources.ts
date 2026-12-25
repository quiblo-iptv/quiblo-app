/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { CatalogueStore } from './catalogue'
import { type Answer, failed, type Fetch, ok, sourceError } from './failure'
import type { GuideStore } from './guide'
import type { NewSource, RefreshOutcome, Secrets, Sources } from './library'
import { loadPlaylist } from './m3u'
import type { Credentials, Source } from './model'
import type { Context } from './profileData'
import type { Panel, PanelCatalogue } from './xtream/client'
import { normalizePanel } from './xtream/url'

/**
 * Where the channels come from. Ported from `SourceRepository.kt`, `SourcesViewModel.kt` and `LaunchSync.kt`.
 */
interface Held {
  readonly list: readonly Source[]
  readonly nextId: number
}

const RECORD = 'sources'
/** Going to the home screen and back is not a launch. */
const RETURN_FLOOR = 15 * 60_000

const BROKEN: RefreshOutcome = { ok: false, error: 'unknown' }

/** A panel and the account on it. */
export interface Account {
  readonly source: Source
  readonly base: string
  readonly credentials: Credentials
}

interface Parts {
  readonly fetch: Fetch
  readonly secrets: Secrets
  readonly panel: Panel
  readonly catalogue: CatalogueStore
  readonly guide: GuideStore
  /** Forgets what everybody has of a source that is gone. */
  readonly forgetForAll: (sourceId: number) => Promise<void>
}

export interface SourceStore {
  readonly sources: Sources
  open(): Promise<void>
  /** Null for a playlist, for a source that is gone and for one whose password is not known. */
  account(sourceId: number): Promise<Account | null>
}

export function createSources(
  { storage, events, now }: Context, { fetch, secrets, panel, catalogue, guide, forgetForAll }: Parts,
): SourceStore {
  let held: Held = { list: [], nextId: 1 }
  const find = (id: number) => held.list.find((source) => source.id === id)
  /** The first that has ever loaded, when one has: a mistyped one is kept, and has nothing in it (BUG-138). */
  const active = () => held.list.find((source) => source.lastRefreshedAt !== null) ?? held.list[0] ?? null

  const save = (list: readonly Source[], nextId = held.nextId) => {
    held = { list, nextId }
    events.emit('sources')
    return storage.set(RECORD, held)
  }

  /** Whatever the active source is now is the one on the screens. */
  async function show() {
    const id = active()?.id ?? null
    await Promise.all([catalogue.open(id), guide.open(id)])
  }

  async function load(source: Source, credentials: Credentials | null): Promise<Answer<PanelCatalogue>> {
    if (source.kind === 'M3U') {
      const playlist = await loadPlaylist(fetch, source.url)
      if (!playlist.ok) return playlist
      const { listings, skipped } = playlist.value
      return ok({ listings, skipped, liveFormats: null, unread: [] })
    }
    const base = normalizePanel(source.url)
    if (!base) return failed('bad-address')
    return credentials ? panel.load(base, credentials) : failed('unauthorised')
  }

  /** One at a time for each source: two at once would each store half of what the other had. */
  const running = new Map<number, Promise<unknown>>()
  function inTurn(id: number, task: () => Promise<RefreshOutcome>): Promise<RefreshOutcome> {
    const turn = (running.get(id) ?? Promise.resolve()).then(task).catch(() => BROKEN)
    running.set(id, turn)
    return turn
  }

  /** [change] is what the viewer edited. It is kept only when the provider answers to it (BUG-042). */
  function refresh(id: number, isMerge: boolean, change?: { readonly source: Source; readonly credentials: Credentials | null }) {
    return inTurn(id, async () => {
      const source = change?.source ?? find(id)
      if (!source) return BROKEN
      const credentials = change ? change.credentials : await secrets.credentials(id)
      const answer = await load(source, credentials)
      if (!answer.ok) return { ok: false, error: sourceError(answer.failure) }
      // Removed while it was being read.
      if (!find(id)) return BROKEN
      const { listings, skipped, liveFormats, unread } = answer.value
      await catalogue.store(id, listings, unread, isMerge)
      if (!find(id)) return BROKEN
      if (change) await secrets.setCredentials(id, change.credentials)
      const before = active()?.id
      await save(held.list.map((it) => {
        if (it.id !== id) return it
        const kept = change ? { ...it, name: source.name, url: source.url, liveFormat: source.liveFormat } : it
        return { ...kept, lastRefreshedAt: now(), allowedLiveFormats: liveFormats ?? it.allowedLiveFormats }
      }))
      if (active()?.id !== before) await show()
      return { ok: true, sourceId: id, count: listings.length, skipped }
    })
  }

  let syncing: Promise<void> | null = null
  let syncedAt: number | null = null
  async function sync() {
    for (const { id } of held.list) await refresh(id, true)
    syncedAt = now()
    syncing = null
  }

  async function insert(form: NewSource, isPlaylist: boolean): Promise<RefreshOutcome> {
    const source: Source = {
      id: held.nextId,
      name: form.name.trim() || nameFrom(form.url),
      kind: isPlaylist ? 'M3U' : 'XTREAM',
      url: form.url.trim(),
      createdAt: now(),
      lastRefreshedAt: null,
      liveFormat: 'AUTO',
      allowedLiveFormats: null,
    }
    if (!isPlaylist) {
      await secrets.setCredentials(source.id, { username: form.username.trim(), password: form.password })
    }
    await save([...held.list, source], held.nextId + 1)
    if (active()?.id === source.id) await show()
    // It stays even when it cannot be read now. A provider that is down is not a source that is wrong.
    return refresh(source.id, false)
  }

  return {
    async open() {
      held = await storage.get<Held>(RECORD) ?? held
      await show()
    },

    async account(sourceId) {
      const source = find(sourceId)
      const base = source?.kind === 'XTREAM' ? normalizePanel(source.url) : null
      const credentials = base && await secrets.credentials(sourceId)
      return source && base && credentials ? { source, base, credentials } : null
    },

    sources: {
      all: () => held.list,
      active,
      add(form) {
        const isPlaylist = !form.username.trim() && !form.password.trim()
        const isComplete = form.url.trim() && (isPlaylist || (form.username.trim() && form.password.trim()))
        return isComplete ? insert(form, isPlaylist).catch(() => BROKEN) : null
      },
      edit(id, form, liveFormat) {
        const before = find(id)
        if (!before || !form.url.trim() || (before.kind === 'XTREAM' && !form.username.trim())) return null
        const source = { ...before, name: form.name.trim() || before.name, url: form.url.trim(), liveFormat }
        if (before.kind === 'M3U') return refresh(id, false, { source, credentials: null })
        return secrets.credentials(id).then((stored): RefreshOutcome | Promise<RefreshOutcome> => {
          const password = form.password || stored?.password
          if (!password) return { ok: false, error: 'refused' }
          return refresh(id, false, { source, credentials: { username: form.username.trim(), password } })
        })
      },
      refresh: (id) => refresh(id, false),
      refreshStale() {
        const sinceLast = syncedAt === null ? Infinity : now() - syncedAt
        if (!syncing && sinceLast >= 0 && sinceLast < RETURN_FLOOR) return Promise.resolve()
        return syncing ??= sync()
      },
      async remove(id) {
        const wasActive = active()?.id === id
        await secrets.setCredentials(id, null)
        await save(held.list.filter((source) => source.id !== id))
        if (wasActive) await show()
        // After whatever is still storing it.
        await running.get(id)
        await Promise.all([catalogue.forget(id), guide.forget(id), forgetForAll(id)])
        events.emit('favourites', 'history', 'feeds')
      },
      async username(id) {
        return (await secrets.credentials(id))?.username ?? ''
      },
    },
  }
}

/** The file's name, or a word for it. Not the query: that is where a playlist's address has its password. */
export function nameFrom(url: string): string {
  const path = url.trim().split(/[?#]/)[0] ?? ''
  return path.slice(path.lastIndexOf('/') + 1).replace(/\.m3u8?$/, '') || 'Playlist'
}
