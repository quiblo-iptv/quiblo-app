/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join, relative, sep } from 'node:path'
import { describe, expect, it } from 'vitest'

/** What `AC-NFR-06` is to the Kotlin modules: a layer that reaches across is found by a test and not by a reader. */
const root = join(import.meta.dirname, '..')

function sources(folder: string): string[] {
  return readdirSync(join(root, folder)).flatMap((name) => {
    const path = join(folder, name)
    if (statSync(join(root, path)).isDirectory()) return sources(path)
    return /\.tsx?$/.test(name) ? [path] : []
  })
}

function imports(path: string): string[] {
  const text = readFileSync(join(root, path), 'utf8')
  return [...text.matchAll(/^(?:import|export)[^'"]*?from\s+['"]([^'"]+)['"]/gms)]
    .map((match) => match[1] as string)
    .filter((target) => target.startsWith('.'))
    .map((target) => relative(root, join(root, path, '..', target)).split(sep).join('/'))
}

describe('the layers of the web app', () => {
  it('the core knows nothing of screens, players or the page', () => {
    const wrong = sources('src/core').flatMap((path) =>
      imports(path).filter((target) => !target.startsWith('src/core/') && target !== 'src/platform/platform')
        .map((target) => `${path} imports ${target}`))
    expect(wrong).toEqual([])

    const page = sources('src/core').filter((path) =>
      /\b(document|window|HTMLElement|localStorage)\b/.test(withoutComments(readFileSync(join(root, path), 'utf8'))))
    expect(page).toEqual([])
  })

  it('screens reach the machine only through its interface', () => {
    const wrong = sources('src/ui').flatMap((path) =>
      imports(path)
        .filter((target) => /^src\/(platform|player)\//.test(target) && target !== 'src/platform/platform')
        .map((target) => `${path} imports ${target}`))
    expect(wrong).toEqual([])
  })

  it('every file carries the licence', () => {
    const missing = [...sources('src'), ...sources('test')]
      .filter((path) => !readFileSync(join(root, path), 'utf8').slice(0, 600).includes('GNU General Public License'))
    expect(missing).toEqual([])
  })
})

function withoutComments(text: string): string {
  return text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '')
}
