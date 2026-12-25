/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Profiles } from './library'
import type { Profile } from './model'
import { type Context, NOBODY, type ProfileStore } from './profileData'

/**
 * Who is watching. Ported from `ProfileRepository.kt`.
 *
 * Asked at every launch: a television belongs to a room, and the last person to use it is not the next one. A guest
 * leaves nothing behind, whether they sign out or the set is switched off (AC-PROF-02).
 */
interface Held {
  readonly list: readonly Profile[]
  readonly nextId: number
}

const RECORD = 'profiles'

export function createProfiles({ storage, events }: Context, store: ProfileStore) {
  let held: Held = { list: [], nextId: 1 }
  let active: Profile | null = null

  const save = (list: readonly Profile[], nextId = held.nextId) => {
    held = { list, nextId }
    events.emit('profiles')
    return storage.set(RECORD, held)
  }

  /** Everything that is one person's changes hands at once. */
  async function turnTo(profile: Profile | null) {
    await store.open(profile?.id ?? NOBODY)
    active = profile
    events.emit('profiles', 'settings', 'categories', 'favourites', 'history', 'feeds', 'titles', 'catalogue')
  }

  async function endGuests() {
    const guests = held.list.filter((profile) => profile.isGuest)
    if (!guests.length) return
    await save(held.list.filter((profile) => !profile.isGuest))
    await Promise.all(guests.map((guest) => store.forget(guest.id)))
  }

  async function insert(name: string, isGuest: boolean, avatar: string | null): Promise<Profile> {
    const profile = { id: held.nextId, name, isGuest, avatar }
    // A guest is listed after everyone, and there is only ever one.
    const guests = held.list.filter((it) => it.isGuest)
    const others = held.list.filter((it) => !it.isGuest)
    await save(isGuest ? [...others, ...guests, profile] : [...others, profile, ...guests], held.nextId + 1)
    return profile
  }

  const isTaken = (name: string, except?: number) => held.list.some(
    (profile) => profile.id !== except && !profile.isGuest && profile.name.toLowerCase() === name.toLowerCase(),
  )

  const change = (id: number, how: (profile: Profile) => Profile) => {
    if (active?.id === id) active = how(active)
    return save(held.list.map((profile) => (profile.id === id ? how(profile) : profile)))
  }

  const profiles: Profiles = {
    all: () => held.list,
    active: () => active,
    async select(id) {
      const profile = held.list.find((it) => it.id === id)
      if (profile) await turnTo(profile)
    },
    async signOut() {
      const wasGuest = active?.isGuest
      await turnTo(null)
      if (wasGuest) await endGuests()
    },
    async add(name, avatar) {
      const cleaned = name.trim()
      return cleaned && !isTaken(cleaned) ? insert(cleaned, false, avatar) : null
    },
    async rename(id, name) {
      const cleaned = name.trim()
      const profile = held.list.find((it) => it.id === id)
      if (!cleaned || !profile || profile.isGuest || isTaken(cleaned, id)) return false
      await change(id, (it) => ({ ...it, name: cleaned }))
      return true
    },
    setAvatar: (id, avatar) => change(id, (it) => ({ ...it, avatar })),
    async remove(id) {
      if (active?.id === id) await turnTo(null)
      await save(held.list.filter((profile) => profile.id !== id))
      await store.forget(id)
    },
    async startGuest(name) {
      await endGuests()
      const guest = await insert(name, true, null)
      await turnTo(guest)
      return guest
    },
  }

  return {
    profiles,
    async open() {
      held = await storage.get<Held>(RECORD) ?? held
      await endGuests()
      await store.keepOnly(new Set(held.list.map((profile) => profile.id)))
    },
  }
}
