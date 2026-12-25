/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readFileSync } from 'node:fs'
import { expect, it } from 'vitest'
import { LICENCES } from '../../src/ui/licences'

const read = (path: string) => JSON.parse(readFileSync(new URL(path, import.meta.url), 'utf8')) as {
  dependencies?: Record<string, string>
  license?: string
}

it('names everything that is shipped, with its licence (AC-LEGAL-03)', () => {
  for (const name of Object.keys(read('../../package.json').dependencies ?? {})) {
    const listed = LICENCES.find((it) => it.coordinates === `npm: ${name}`)
    const licence = read(`../../node_modules/${name}/package.json`).license
    expect(listed?.licence, name).toBe(licence === 'Apache-2.0' ? 'Apache License 2.0' : `${licence} License`)
  }
})

it('has the version of the Android apps, which are released with it', () => {
  const gradle = readFileSync(new URL('../../../app/build.gradle.kts', import.meta.url), 'utf8')
  const { version } = JSON.parse(readFileSync(new URL('../../package.json', import.meta.url), 'utf8')) as { version: string }
  expect(version).toBe(/versionName = "([^"]+)"/.exec(gradle)?.[1])
})
