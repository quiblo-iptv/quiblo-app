/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
// Makes `web/out/quiblo-tizen-<version>.wgt` from the built app and `web/tizen`. It is not signed: a set takes only
// what was signed for it with its owner's own certificate, and `web/tizen/README.md` says how that is done.
import { readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join, relative, sep } from 'node:path'
import { change, dist, licence, outputFolder, plainVersion, version, web } from './packaging.mjs'
import { zip } from './zip.mjs'

const APP = '<script defer src="./quiblo.js"></script>'
/** The set puts its own file at this address. It has to be there before the app is, which asks what set this is. */
const SAMSUNG = '<script src="$WEBAPIS/webapis/webapis.js"></script>'

const out = outputFolder()
const files = new Map()
for (const entry of readdirSync(dist, { recursive: true, withFileTypes: true })) {
  if (!entry.isFile()) continue
  const path = join(entry.parentPath, entry.name)
  files.set(relative(dist, path).split(sep).join('/'), readFileSync(path))
}
files.set('index.html', Buffer.from(change(files.get('index.html').toString(), APP, `${SAMSUNG}\n    ${APP}`)))
files.set('config.xml', Buffer.from(
  change(readFileSync(join(web, 'tizen/config.xml'), 'utf8'), ' version="0.0.0"', ` version="${plainVersion}"`)))
files.set('icon.png', readFileSync(join(web, 'tizen/icon.png')))
files.set('LICENSE', readFileSync(licence))

const target = join(out, `quiblo-tizen-${version}.wgt`)
writeFileSync(target, zip(files))
console.log(target)
