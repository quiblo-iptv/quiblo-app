/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Channel, MediaKind } from '../model'
import { suggestionKey, titleIdentity } from './identity'

/**
 * Which film or series a listing is, whatever the provider called it and wherever it is filed. Ported from
 * `TitleKey.kt`.
 *
 * The cleaned name, the year and the kind. A name that cleans away to nothing goes by itself, as an opinion does
 * (BUG-081), so that one Arabic film is not every Arabic film.
 */
export interface TitleKey {
  readonly kind: MediaKind
  readonly name: string
  readonly year: number | null
}

/** The key of a title as a provider wrote it. */
export function titleKeyOf(kind: MediaKind, title: string): TitleKey {
  return { kind, name: suggestionKey(title), year: titleIdentity(title).year }
}

/** The same for something out of the catalogue, whose name was cleaned when it came. */
export function keyOf({ kind, name, searchTitle, identityYear }: Channel): TitleKey {
  return searchTitle ? { kind, name: searchTitle, year: identityYear } : titleKeyOf(kind, name)
}

export function isSameTitle(one: TitleKey, other: TitleKey): boolean {
  return one.kind === other.kind && one.name === other.name && one.year === other.year
}

/**
 * Whether the two may be one work: a year that nobody wrote matches any.
 *
 * That is the safe direction for the one thing this is asked for, which is what *not* to suggest. `Dune` with no year
 * may be the film somebody saw in 1984, and offering it again is the mistake. Two years that differ are two films.
 */
export function mayBe(one: TitleKey, other: TitleKey): boolean {
  return one.kind === other.kind && one.name === other.name &&
    (one.year === other.year || one.year === null || other.year === null)
}

/** Titles that have been answered for, to ask "is it one of these?" of sixty thousand others. */
export function anyOf(keys: readonly TitleKey[]): (key: TitleKey) => boolean {
  const byName = new Map<string, TitleKey[]>()
  for (const key of keys) {
    const held = byName.get(key.kind + key.name)
    if (held) held.push(key)
    else byName.set(key.kind + key.name, [key])
  }
  return (key) => byName.get(key.kind + key.name)?.some((it) => mayBe(it, key)) ?? false
}
