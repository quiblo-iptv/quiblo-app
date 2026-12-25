/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { DESKTOP_LICENCES } from '../../src/ui/licences'

it('names every crate the desktop program asks for (AC-LEGAL-03)', () => {
  const listed = DESKTOP_LICENCES.flatMap((it) => it.coordinates.replace('crate: ', '').split(', '))
  const asked = ['Cargo.toml', 'bridge/Cargo.toml'].flatMap((file) => {
    const text = readFileSync(new URL(`../../desktop/src-tauri/${file}`, import.meta.url), 'utf8').replace(/\r\n/g, '\n')
    // Those for one system only are in a table of their own.
    const tables = [...text.matchAll(/^\[(?:target\..*\.)?dependencies\]\n((?:[^[\n].*\n|\n)*)/gm)]
    return tables.flatMap(([, table]) => [...table!.matchAll(/^([\w-]+) *=/gm)].map((it) => it[1]!))
  }).filter((it) => it !== 'quiblo-bridge')
  expect(asked.filter((it) => !listed.includes(it))).toEqual([])
})
