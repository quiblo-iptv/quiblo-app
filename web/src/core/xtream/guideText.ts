/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { isLetterOrDigit } from '../titles/words'

/**
 * A programme's title or description, out of base64 when the panel put it there. Ported from `GuideText.kt`.
 *
 * Panels should and some do not, and nothing says which. "Football" is valid base64 too, so what comes out has to
 * look like words before it is believed (BUG-084).
 */
export function decodedGuideText(source: string): string {
  const decoded = decodedAsText(source)
  if (decoded === null) return source
  if (source.endsWith('=')) return decoded
  let ordinary = 0
  for (let i = 0; i < decoded.length; i++) {
    const character = decoded.charAt(i)
    if (character === ' ' || isLetterOrDigit(character)) ordinary++
  }
  return source.length >= 4 && ordinary * 3 >= decoded.length * 2 ? decoded : source
}

const CONTROL = /[\0-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/

function decodedAsText(source: string): string | null {
  if (!/^[A-Za-z0-9+/]+={0,2}$/.test(source)) return null
  try {
    const bytes = Uint8Array.from(atob(source), (character) => character.charCodeAt(0))
    const decoded = new TextDecoder('utf-8', { fatal: true }).decode(bytes)
    return CONTROL.test(decoded) ? null : decoded
  } catch {
    return null
  }
}
