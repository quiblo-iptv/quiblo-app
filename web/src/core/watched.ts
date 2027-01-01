/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { CatalogueStore } from './catalogue'
import type { SeenTitles } from './library'
import type { Channel, MediaKind } from './model'
import type { Context, ProfileStore, WatchedMark } from './profileData'
import { SEPARATOR } from './shelf'
import { isSameTitle, keyOf, type TitleKey, titleKeyOf } from './titles/key'
import { inStableOrder, remembered } from './work'

/**
 * What each viewer has seen (FEAT-054). Ported from `WatchedRepository.kt`.
 *
 * Seen is not the same as favourite, and not the same as history. The heart says "I want this near", the history says
 * "I was in the middle of this", and this says "I know how it ends". So nothing here touches the other two. What it
 * changes is what is offered: a seen title leaves *Continue watching*, and is never suggested.
 */
export interface SeenTitle extends WatchedMark {
  readonly title: string
  readonly is: TitleKey
}

export interface WatchedStore {
  readonly seen: SeenTitles
  /** Everything, last seen first, on every account. */
  all(): readonly SeenTitle[]
  /** By the listing first and by the name after it: a film marked on its 4K listing has been seen on the plain one too. */
  find(sourceId: number, key: string, kind: MediaKind, title: string): SeenTitle | null
  add(title: Omit<WatchedMark, 'at'>): Promise<void>
}

export function createWatched(
  { events, now }: Context, profile: ProfileStore, catalogue: CatalogueStore, activeSource: () => number | null,
): WatchedStore {
  const index = remembered((marks: readonly WatchedMark[]) => {
    const all = marks.map((mark): SeenTitle => ({ ...mark, is: titleKeyOf(mark.kind, mark.title) }))
    const byListing = new Map<string, SeenTitle>()
    const byTitle = new Map<string, SeenTitle>()
    // Backwards, so that of two the last one seen is the one that stays.
    for (const it of all.slice().reverse()) {
      byListing.set(listingOf(it), it)
      byTitle.set(textOf(it.is), it)
    }
    return { all, byListing, byTitle }
  })
  const marks = () => index(profile.get('watched'))
  const seenAs = (channel: Channel): SeenTitle | null => {
    const held = marks().byListing.get(listingOf(channel))
    return (held?.kind === channel.kind ? held : marks().byTitle.get(textOf(keyOf(channel)))) ?? null
  }

  function put(next: readonly WatchedMark[]) {
    // What is carried on with and what is suggested are made from this too.
    events.emit('watched', 'history', 'feeds')
    return profile.put('watched', inStableOrder(next, (a, b) => b.at - a.at))
  }
  const withOut = (from: readonly WatchedMark[], gone: readonly WatchedMark[]) =>
    from.filter((it) => !gone.some((other) => listingOf(other) === listingOf(it)))

  function add({ sourceId, key, kind, title }: Omit<WatchedMark, 'at'>, at = now()): Promise<void> {
    // A channel is not something anybody finishes, and a title with no name cannot be listed.
    if (kind === 'LIVE' || !title.trim()) return Promise.resolve()
    const mark = { sourceId, key, kind, title, at }
    return put([mark, ...withOut(profile.get('watched'), [mark])])
  }

  /** Every listing of the title: the eye was lit because one of them was marked, and it has to go out. */
  async function remove(channel: Channel): Promise<readonly WatchedMark[]> {
    const title = keyOf(channel)
    const gone = marks().all.filter((it) => listingOf(it) === listingOf(channel) || isSameTitle(it.is, title))
      .map(({ is: _, ...mark }) => mark)
    if (gone.length) await put(withOut(profile.get('watched'), gone))
    return gone
  }

  const list = remembered((all: readonly SeenTitle[], source: number | null, _shelves: unknown) => {
    const shown = new Set<string>()
    return all.flatMap((it) => {
      // Seen on another account, it is here when this one has it under the same name and year.
      const channel = it.sourceId === source ? catalogue.catalogue.find(it.sourceId, it.key) : catalogue.titled(it.is)
      if (!channel) return []
      const title = textOf(keyOf(channel))
      return shown.has(title) ? [] : (shown.add(title), [{ channel, at: it.at }])
    })
  })

  return {
    all: () => marks().all,
    find: (sourceId, key, kind, title) => {
      const held = marks().byListing.get(listingOf({ sourceId, key }))
      return (held?.kind === kind ? held : marks().byTitle.get(textOf(titleKeyOf(kind, title)))) ?? null
    },
    add,
    seen: {
      list: () => list(marks().all, activeSource(), catalogue.shelves()),
      at: (channel) => seenAs(channel)?.at ?? null,
      async toggle(channel) {
        const removed = await remove(channel)
        if (!removed.length) await add({ ...channel, title: channel.name })
        return { channel, removed }
      },
      async undo({ channel, removed }) {
        if (!removed.length) await remove(channel)
        else await put([...removed, ...withOut(profile.get('watched'), removed)])
      },
    },
  }
}

/**
 * Whether there is nothing left to carry on with in something last played at [playedAt].
 *
 * Played again since is carried on with again, and so is a series that has an episode it did not have. A film that
 * the provider touched is the same film.
 *
 * @param changedAt when the provider last added to it.
 */
export function settles({ kind, at }: WatchedMark, playedAt: number, changedAt: number | null): boolean {
  const hasMoreNow = kind === 'SERIES' && (changedAt ?? 0) > at
  return at >= playedAt && !hasMoreNow
}

function listingOf({ sourceId, key }: { readonly sourceId: number; readonly key: string }): string {
  return sourceId + SEPARATOR + key
}

function textOf({ kind, name, year }: TitleKey): string {
  return [kind, name, year].join(SEPARATOR)
}
