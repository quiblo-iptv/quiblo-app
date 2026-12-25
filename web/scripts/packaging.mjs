/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
// What packaging for either television starts from.
import { existsSync, mkdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'

export const web = join(import.meta.dirname, '..')
export const licence = join(web, '..', 'LICENSE')
export const { version } = JSON.parse(readFileSync(join(web, 'package.json'), 'utf8'))
/** What a manifest may say: neither television knows of a `-beta.1`. */
export const plainVersion = version.replace(/-.*/, '')

/** Where the built app is. `--dist=<folder>` packages another build of it. */
export const dist = process.argv.find((word) => word.startsWith('--dist='))?.slice('--dist='.length) ?? join(web, 'dist')

/** Where a package goes, once there is something to put in one. */
export function outputFolder() {
  if (!existsSync(join(dist, 'index.html'))) stop(`There is no built app in ${dist}. Run \`npm run build\` first.`)
  const out = join(web, 'out')
  mkdirSync(out, { recursive: true })
  return out
}

export function stop(words) {
  console.error(words)
  process.exit(1)
}

/** `replace` that does not pass over a file that has changed since this was written. */
export function change(text, from, to) {
  if (!text.includes(from)) stop(`Nothing to replace: ${from}`)
  return text.replace(from, () => to)
}
