/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { createCatalogue } from './catalogue'
import { createEvents } from './events'
import { createFeeds } from './feeds'
import { failed } from './failure'
import { createGuide } from './guide'
import { createHistory } from './history'
import type { Library, LibraryDependencies, Secrets, Storage, Titles } from './library'
import { createMetadata } from './metadata'
import { createPicks } from './pick'
import { createPlayback } from './playback'
import { type Context, createProfileStore } from './profileData'
import { createProfiles } from './profiles'
import { createSettings } from './settings'
import { createSources } from './sources'
import { forgiving } from './storage'
import { createSuggestions, wordOf } from './suggestions'
import { suggestionKey } from './titles/identity'
import { createTmdb } from './tmdb'
import { createWatched } from './watched'
import { type Blocks, createPanel } from './xtream/client'

/** Puts the library together. Each part is in a file of its own and knows only the ones it is given here. */
export function createLibrary({ request, storage, secrets, now = Date.now }: LibraryDependencies): Library {
  const context: Context = { storage: forgiving(storage), events: createEvents(), now }
  const safe = forgivingSecrets(secrets)
  const blocks = createBlocks(context.storage, now)
  const panel = createPanel(request, blocks, now)
  const tmdb = createTmdb(request)

  const profile = createProfileStore(context.storage)
  const { profiles, open: openProfiles } = createProfiles(context, profile)
  const { settings, open: openSettings } = createSettings(context, profile)
  const metadata = createMetadata(context, safe, tmdb)
  const catalogue = createCatalogue(context, profile, settings, metadata)
  const guide = createGuide(context, async (channel, full) => {
    const account = await sources.account(channel.sourceId)
    if (!account || channel.providerStreamId === null) return account ? failed('not-found') : null
    return panel.guide(account.base, account.credentials, channel.providerStreamId, full)
  })
  const sources = createSources(context, {
    fetch: request, secrets: safe, panel, catalogue, guide,
    forgetForAll: (sourceId) => profile.forgetSource(sourceId, profiles.all().map((it) => it.id)),
  })
  const activeSource = () => sources.sources.active()?.id ?? null
  const watched = createWatched(context, profile, catalogue, activeSource)
  const changedAt = (sourceId: number, key: string) => catalogue.catalogue.find(sourceId, key)?.addedAt ?? null
  const history = createHistory(context, profile, watched, changedAt, activeSource)
  const suggestions = createSuggestions(now, { profile, catalogue, history, watched, metadata, activeSource })
  const feeds = createFeeds(context, { profile, settings, catalogue, suggestions, metadata, tmdb, activeSource })

  const titles: Titles = {
    get hasKey() {
      return metadata.hasKey
    },
    saveKey: metadata.saveKey,
    clearKey: metadata.clearKey,
    cached: metadata.cached,
    metadata: metadata.metadata,
    refreshMetadata: metadata.refreshMetadata,
    feed: feeds.feed,
    refreshFeeds: feeds.refreshFeeds,
    featured: feeds.featured,
    opinion: (title) => wordOf(profile.get('opinions').get(suggestionKey(title))),
    async setOpinion(title, kind, opinion) {
      const opinions = new Map(profile.get('opinions'))
      if (opinion === 'NONE') opinions.delete(suggestionKey(title))
      else opinions.set(suggestionKey(title), { opinion, kind, at: now() })
      // What nobody wants leaves the row it was suggested on.
      context.events.emit('titles', 'feeds')
      await profile.put('opinions', opinions)
    },
  }

  return {
    async open() {
      await Promise.all([openProfiles(), openSettings(), metadata.open(), blocks.open(), sources.open()])
    },
    on: context.events.on,
    profiles,
    sources: sources.sources,
    settings,
    catalogue: catalogue.catalogue,
    guide: guide.guide,
    history: history.history,
    seen: watched.seen,
    titles,
    picks: createPicks(context, { profile, catalogue, suggestions, feeds, metadata, activeSource }),
    playback: createPlayback(context, profile, sources, panel, request),
  }
}

/** A keystore that fails is a password that has to be typed again, and not an app that does not start. */
function forgivingSecrets(secrets: Secrets): Secrets {
  return {
    credentials: (sourceId) => secrets.credentials(sourceId).catch(() => null),
    setCredentials: (sourceId, credentials) => secrets.setCredentials(sourceId, credentials).catch(() => undefined),
    tmdbKey: () => secrets.tmdbKey().catch(() => null),
    setTmdbKey: (key) => secrets.setTmdbKey(key).catch(() => undefined),
  }
}

function createBlocks(storage: Storage, now: () => number): Blocks & { open(): Promise<void> } {
  const record = 'panels/blocked'
  let until: ReadonlyMap<string, number> = new Map()
  return {
    async open() {
      until = await storage.get<ReadonlyMap<string, number>>(record) ?? until
    },
    isBlocked: (base) => (until.get(base) ?? 0) > now(),
    block(base, instant) {
      until = new Map([...until, [base, instant] as const].filter(([, it]) => it > now()))
      void storage.set(record, until)
    },
  }
}
