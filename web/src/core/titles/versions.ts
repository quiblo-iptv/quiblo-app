/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { Channel, TitleVersion } from '../model'

/** What tells the copies of one title apart. Ported from `TitleVersionsRepository.kt`. */
const TRIMMED = ' -–|:.[]()_'

export function labelVersions(channels: readonly Channel[]): TitleVersion[] {
  const shared = commonPrefix(channels.map((channel) => channel.name)).length
  return channels.map((channel) => ({
    channel,
    label: withoutUnmatchedBrackets(trimmed(channel.name.slice(shared))) || channel.name,
  }))
}

function commonPrefix(names: readonly string[]): string {
  return names.reduce((prefix, name) => {
    let length = 0
    while (length < prefix.length && length < name.length && prefix[length] === name[length]) length++
    return prefix.slice(0, length)
  }, names[0] ?? '')
}

function trimmed(text: string): string {
  let start = 0
  let end = text.length
  while (start < end && (TRIMMED.includes(text.charAt(start)) || !text.charAt(start).trim())) start++
  while (end > start && (TRIMMED.includes(text.charAt(end - 1)) || !text.charAt(end - 1).trim())) end--
  return text.slice(start, end)
}

/** Half a bracket is what is left when the names differ inside one. */
function withoutUnmatchedBrackets(text: string): string {
  const unmatched = new Set<number>()
  const open: number[] = []
  for (let index = 0; index < text.length; index++) {
    const character = text.charAt(index)
    if ('([{'.includes(character)) open.push(index)
    else if (')]}'.includes(character) && open.pop() === undefined) unmatched.add(index)
  }
  for (const index of open) unmatched.add(index)
  if (!unmatched.size) return text
  return trimmed(text.split('').filter((_, index) => !unmatched.has(index)).join('').replace(/ {2,}/g, ' '))
}
