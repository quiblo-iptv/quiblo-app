/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { hash, isArabic } from './catalogue.mjs'

const escaped = (text) => text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')

/** Three colours of a title's own, so that a poster can be told from its neighbour across a room. */
function palette(seed) {
  const hue = seed % 360
  return [
    `hsl(${hue},58%,${26 + (seed >>> 9) % 14}%)`,
    `hsl(${(hue + 40 + (seed >>> 4) % 90) % 360},64%,${40 + (seed >>> 12) % 16}%)`,
    `hsl(${(hue + 180) % 360},70%,74%)`,
  ]
}

function shapes(seed, width, height, colour) {
  let drawn = ''
  for (let at = 0; at < 5; at++) {
    const value = hash(`${seed}:${at}`)
    const x = value % width
    const y = (value >>> 8) % height
    const size = width * (0.12 + ((value >>> 16) % 30) / 100)
    drawn += (seed + at) % 3 === 0
      ? `<rect x="${x}" y="${y}" width="${size}" height="${size * 1.6}" transform="rotate(${value % 90} ${x} ${y})" fill="${colour}" opacity=".16"/>`
      : `<circle cx="${x}" cy="${y}" r="${size}" fill="${colour}" opacity=".14"/>`
  }
  return drawn
}

function lines(text, longest) {
  const result = ['']
  for (const word of text.split(' ')) {
    const last = result[result.length - 1]
    if (last && last.length + word.length + 1 > longest) result.push(word)
    else result[result.length - 1] = last ? `${last} ${word}` : word
  }
  return result
}

function picture(seed, width, height, text, size, at) {
  const [dark, light, accent] = palette(seed)
  const words = lines(text, Math.floor((width * 0.84) / (size * 0.52)))
  const top = height * at - (words.length - 1) * size * 1.15
  const spans = words
    .map((line, index) => `<text x="${width / 2}" y="${top + index * size * 1.15}">${escaped(line)}</text>`)
    .join('')
  const direction = isArabic(text) ? ' direction="rtl"' : ''
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="${width}" height="${height}">` +
    `<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop stop-color="${dark}"/><stop offset="1" stop-color="${light}"/></linearGradient></defs>` +
    `<rect width="${width}" height="${height}" fill="url(#g)"/>${shapes(seed, width, height, accent)}` +
    `<g${direction} fill="#fff" font-family="Segoe UI,Noto Sans,Arial,sans-serif" font-weight="700" font-size="${size}" text-anchor="middle">${spans}</g></svg>`
}

export const poster = (title) => picture(hash(title), 400, 600, title, 44, 0.88)
export const still = (title, words) => picture(hash(title + words), 640, 360, words, 40, 0.88)

/** No words: a backdrop has the title written over it by the app. */
export const backdrop = (title) => picture(hash(title), 1280, 720, '', 10, 0.5)

export function logo(name) {
  const letters = name.replace(/^\S+ \| /, '').split(' ').map((word) => word[0]).join('').slice(0, 3)
  const [dark, light] = palette(hash(name))
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" width="240" height="240">` +
    `<rect x="12" y="52" width="216" height="136" rx="28" fill="${dark}"/><rect x="12" y="170" width="216" height="18" fill="${light}"/>` +
    `<text x="120" y="140" fill="#fff" font-family="Segoe UI,Noto Sans,Arial,sans-serif" font-weight="800" font-size="72" text-anchor="middle">${escaped(letters)}</text></svg>`
}
