/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
/**
 * Moving along the timeline without asking the provider for every place on the way: `TvScrubState.kt`.
 *
 * The longer an arrow is pressed the further each press goes, and the film only follows once the viewer has
 * stopped. Until it has arrived the bar stays where it was asked to go.
 */
export class Scrub {
  target: number | null = null
  isPending = false
  private presses = 0

  constructor(private readonly step: number) {}

  nudge(direction: 1 | -1, position: number, duration: number): void {
    this.presses++
    const factor = this.presses <= 4 ? 1 : this.presses <= 9 ? 4 : 12
    this.target = Math.max(0, Math.min(duration, (this.target ?? position) + direction * this.step * factor))
    this.isPending = true
  }

  /** Where to go, or null when nothing was asked for. */
  commit(): number | null {
    if (!this.isPending) return null
    this.isPending = false
    this.presses = 0
    return this.target
  }

  settle(position: number): void {
    if (this.target === null || this.isPending) return
    if (Math.abs(position - this.target) <= 3000) this.target = null
  }
}

export function asClock(millis: number): string {
  const total = Math.floor(millis / 1000)
  const two = (value: number) => String(value).padStart(2, '0')
  const hours = Math.floor(total / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  return hours > 0 ? `${hours}:${two(minutes)}:${two(total % 60)}` : `${minutes}:${two(total % 60)}`
}
