/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
/**
 * One dp of the television app is a 960th of the screen's width, and ten of them are one `rem`.
 *
 * So a size in Kotlin and a size here are the same number, whatever the screen: a television draws this at 1280,
 * 1920 or 3840 across, and a window on a desk at anything. A window that is not as wide as a television goes by its
 * height, or its foot would be cut off.
 */
let pixels = 2

export function fitToScreen(): () => void {
  const fit = () => {
    pixels = Math.min(window.innerWidth / 960, window.innerHeight / 540)
    document.documentElement.style.fontSize = `${pixels * 10}px`
  }
  fit()
  window.addEventListener('resize', fit)
  return () => window.removeEventListener('resize', fit)
}

export const rem = (dp: number) => `${dp / 10}rem`
export const toDp = (px: number) => px / pixels
