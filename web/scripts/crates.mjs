/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
/**
 * Lists every crate inside the desktop program, with its licence: `npm run crates`. With `--check` it writes
 * nothing and fails when the list is out of date, as `./gradlew licenceCheck` does for the Android apps.
 */
import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

const program = join(import.meta.dirname, '..', 'desktop', 'src-tauri')
const target = join(import.meta.dirname, '..', '..', 'docs', 'LICENSES-DESKTOP.md')

const { packages, resolve } = JSON.parse(execFileSync(
  'cargo', ['metadata', '--format-version', '1', '--locked', '--manifest-path', join(program, 'Cargo.toml')],
  { encoding: 'utf8', maxBuffer: 2 ** 28, stdio: ['ignore', 'pipe', 'inherit'] },
))
const byId = new Map(packages.map((it) => [it.id, it]))
const nodes = new Map(resolve.nodes.map((it) => [it.id, it]))

// What the program is built out of on any of the three systems. What only builds or tests it does not ship.
const shipped = new Set()
const visit = (id) => {
  if (shipped.has(id)) return
  shipped.add(id)
  for (const { pkg, dep_kinds: kinds } of nodes.get(id).deps) if (kinds.some((it) => it.kind === null)) visit(pkg)
}
visit(packages.find((it) => it.name === 'quiblo-desktop').id)

const rows = [...shipped].map((id) => byId.get(id)).filter((it) => !it.name.startsWith('quiblo-'))
  .map((it) => `| \`${it.name}\` | ${it.license ?? `see ${it.license_file}`} |`)
const words = `<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->

# Third-party inventory of the desktop program

**Generated. Do not edit — run \`npm run crates\` in \`web/\`.**

Every crate inside the program on Windows, macOS or Linux, with the licence its author names. Not every one of them
is in every build. The list for readers, with a note on what each does, is in the program's own settings and in
\`web/src/ui/licences.ts\`. Versions are left out for the reason [\`LICENSES.md\`](LICENSES.md) gives.

| Crate | Licence |
|---|---|
${[...new Set(rows)].sort().join('\n')}
`

if (!process.argv.includes('--check')) writeFileSync(target, words)
else if (!existsSync(target) || readFileSync(target, 'utf8').replaceAll('\r\n', '\n') !== words) {
  console.error('docs/LICENSES-DESKTOP.md is out of date. Run `npm run crates` in web/.')
  process.exit(1)
}
