/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
/**
 * Copies the television's words out of the Android resources, so that the two apps cannot come to say different
 * things: `npm run strings`. A test fails when the copy is out of date.
 */
import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'

const root = join(import.meta.dirname, '..', '..')
const sources = ['app-tv', 'feature/player', 'feature/browse'].map((module) => `${module}/src/main/res/values/strings.xml`)
export const target = join(import.meta.dirname, '..', 'src', 'ui', 'strings.android.ts')

const entities = { lt: '<', gt: '>', quot: '"', apos: "'", amp: '&' }

/** What Android shows for the text of one `<string>`. */
function shown(text) {
  return text
    .replace(/<[^>]+>/g, '')
    .replace(/&#(\d+);/g, (_, code) => String.fromCodePoint(Number(code)))
    .replace(/&(lt|gt|quot|apos|amp);/g, (_, name) => entities[name])
    .replace(/\s+/g, ' ').trim()
    .replace(/\\u([0-9a-fA-F]{4})/g, (_, code) => String.fromCharCode(parseInt(code, 16)))
    .replace(/\\n ?/g, '\n')
    .replace(/\\(.)/g, '$1')
}

export function generate() {
  const words = {}
  const plurals = {}
  for (const path of sources) {
    const xml = readFileSync(join(root, path), 'utf8').replace(/<!--[\s\S]*?-->/g, '')
    for (const [, name, text] of xml.matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)) words[name] = shown(text)
    for (const [, name, body] of xml.matchAll(/<plurals name="([^"]+)"[^>]*>([\s\S]*?)<\/plurals>/g)) {
      const item = (quantity) => shown(body.match(new RegExp(`quantity="${quantity}"[^>]*>([\\s\\S]*?)</item>`))?.[1] ?? '')
      plurals[name] = [item('one'), item('other')]
    }
  }
  const line = ([name, value]) => `  ${name}: ${JSON.stringify(value)},`
  return `${header()}
// Made by \`npm run strings\` from ${sources.join(' and ')}. Do not edit.
export const words = {
${Object.entries(words).map(line).join('\n')}
} as const

export const plurals = {
${Object.entries(plurals).map(line).join('\n')}
} as const
`
}

function header() {
  const own = readFileSync(import.meta.filename, 'utf8')
  return own.slice(0, own.indexOf('*/') + 3)
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) writeFileSync(target, generate())
