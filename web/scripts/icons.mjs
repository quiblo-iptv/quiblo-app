/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
// Makes every icon there is from `icons/quiblo.svg`: `npm run icons` in `web/desktop`, which has the tools.
// What it writes is committed, so that nothing else needs them.
import { execFileSync } from 'node:child_process'
import { copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const web = join(import.meta.dirname, '..')
const tools = createRequire(join(web, 'desktop/package.json'))
const { Resvg } = tools('@resvg/resvg-js')

const TILE = 144
const source = readFileSync(join(web, 'icons/quiblo.svg'), 'utf8')
const defs = source.match(/<defs>[\s\S]*<\/defs>/)[0]
const mark = source.match(/<g id="mark"[\s\S]*?<\/g>\s*<\/g>/)[0].replace(/ transform="[^"]*"/, '')

/** The tile with room round it, as a share of its own size. */
const spaced = (room) =>
  source.replace(/viewBox="[^"]*"/, `viewBox="${-TILE * room} ${-TILE * room} ${TILE * (1 + 2 * room)} ${TILE * (1 + 2 * room)}"`)

/** Ink from edge to edge with the mark in the middle, `size` high: for a set that cuts its own corners. */
function filled(width, height, size, ink = 'url(#ink)') {
  const scale = size / 100
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}">${defs}
    <g transform="translate(${width / 2} ${height / 2}) scale(${Math.max(width, height) / TILE}) translate(-72 -72)">
      <rect width="${TILE}" height="${TILE}" fill="${ink}"/>
    </g>
    <g transform="translate(${(width - size) / 2} ${(height - size) / 2}) scale(${scale})">${mark}</g>
  </svg>`
}

function png(svg, width, path) {
  mkdirSync(join(web, path, '..'), { recursive: true })
  writeFileSync(join(web, path), new Resvg(svg, { fitTo: { mode: 'width', value: width } }).render().asPng())
}

const desktop = 'desktop/src-tauri/icons'
png(source, 32, `${desktop}/32x32.png`)
png(source, 128, `${desktop}/128x128.png`)
png(source, 256, `${desktop}/128x128@2x.png`)
png(source, 512, `${desktop}/icon.png`)

// The two formats with many sizes in them are Tauri's to make. Apple's grid leaves a tenth free round a tile.
const scratch = mkdtempSync(join(tmpdir(), 'quiblo-icons-'))
try {
  for (const [name, svg] of [['icon.ico', source], ['icon.icns', spaced(100 / 824)]]) {
    const drawing = join(scratch, `${name}.svg`)
    writeFileSync(drawing, svg)
    execFileSync(process.execPath, [tools.resolve('@tauri-apps/cli/tauri.js'), 'icon', drawing, '--output', join(scratch, name)], { stdio: 'ignore' })
    copyFileSync(join(scratch, name, name), join(web, desktop, name))
  }
} finally {
  rmSync(scratch, { recursive: true, force: true })
}

// LG: https://webostv.developer.lge.com/develop/references/appinfo-json
png(filled(80, 80, 60), 80, 'webos/icon.png')
png(filled(130, 130, 98), 130, 'webos/largeIcon.png')
// The page itself is this colour, and it is what follows.
png(filled(1920, 1080, 240, '#0B0C10'), 1920, 'webos/splash.png')

// Samsung: https://developer.samsung.com/smarttv/design/app-icons-and-screenshots.html
png(filled(512, 423, 280), 512, 'tizen/icon.png')
