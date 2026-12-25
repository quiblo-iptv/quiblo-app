/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
// Makes `web/out/quiblo-webos-<version>.ipk` from the built app and `web/webos`, with LG's own packager.
import { execFileSync } from 'node:child_process'
import { copyFileSync, cpSync, existsSync, mkdirSync, mkdtempSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { change, dist, licence, outputFolder, plainVersion, stop, version, web } from './packaging.mjs'

const packager = join(web, 'webos/node_modules/@webos-tools/cli/bin/ares-package.js')
if (!existsSync(packager)) stop('LG’s packager is missing. Run `npm ci --ignore-scripts` in web/webos first.')

const out = outputFolder()
const work = mkdtempSync(join(out, 'webos-'))
try {
  const app = join(work, 'app')
  mkdirSync(app)
  cpSync(dist, app, { recursive: true })
  const info = readFileSync(join(web, 'webos/appinfo.json'), 'utf8')
  writeFileSync(join(app, 'appinfo.json'), change(info, '"version": "0.0.0"', `"version": "${plainVersion}"`))
  for (const name of ['icon.png', 'largeIcon.png', 'splash.png']) copyFileSync(join(web, 'webos', name), join(app, name))
  copyFileSync(licence, join(app, 'LICENSE'))

  const service = join(work, 'service')
  mkdirSync(service)
  for (const name of ['home.js', 'link.js', 'services.json']) copyFileSync(join(web, 'webos/service', name), join(service, name))
  const about = readFileSync(join(web, 'webos/service/package.json'), 'utf8')
  writeFileSync(join(service, 'package.json'), change(about, '"version": "0.0.0"', `"version": "${plainVersion}"`))

  // It would run the script through a minifier of its own, and what was tested is this one.
  execFileSync(process.execPath, [packager, '--no-minify', '--outdir', work, app, service], { stdio: 'inherit' })
  const target = join(out, `quiblo-webos-${version}.ipk`)
  rmSync(target, { force: true })
  renameSync(join(work, `${JSON.parse(info).id}_${plainVersion}_all.ipk`), target)
  console.log(target)
} finally {
  rmSync(work, { recursive: true, force: true })
}
