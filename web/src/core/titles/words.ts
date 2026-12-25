/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * What counts as a letter, for text a provider wrote.
 *
 * Android's `\b` knows every alphabet and JavaScript's knows only ASCII: with it, "Forêts" ends in the word "ts"
 * and loses it. Safari of macOS 12 has no lookbehind either, so a rule that needs a boundary in front takes the
 * character before it along and puts it back.
 */
const LETTER = '[\\p{L}\\p{M}\\p{N}_]'
const WORD_CHARACTER = /[\p{L}\p{M}\p{N}_]/u
const LETTER_OR_DIGIT = /[\p{L}\p{Nd}]/u

export function isAscii(text: string): boolean {
  for (let i = 0; i < text.length; i++) if (text.charCodeAt(i) > 0x7f) return false
  return true
}

/** Whether the character at [index] is part of a word. Out of range is not. */
export function isWordAt(text: string, index: number): boolean {
  const code = text.charCodeAt(index)
  if (Number.isNaN(code)) return false
  if (code < 0x80) {
    return (code >= 48 && code <= 57) || (code >= 65 && code <= 90) || (code >= 97 && code <= 122) || code === 95
  }
  return WORD_CHARACTER.test(text.charAt(index))
}

export function isLetterOrDigit(character: string): boolean {
  return LETTER_OR_DIGIT.test(character)
}

/** Replaces whole words that match [words] with a space, and [anywhere] wherever it stands. */
export function wordReplacer(words: string, anywhere: string, flags: 'g' | 'gi'): (text: string) => string {
  const ascii = new RegExp(`\\b(?:${words})\\b`, flags)
  const other = new RegExp(`(^|[^\\p{L}\\p{M}\\p{N}_])(?:${words})(?!${LETTER})${anywhere && `|${anywhere}`}`, `${flags}u`)
  return (text) => isAscii(text)
    ? text.replace(ascii, ' ')
    : text.replace(other, (_, before: string | undefined) => `${before ?? ''} `)
}
