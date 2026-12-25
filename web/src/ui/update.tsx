/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useState } from 'preact/hooks'
import type { Library } from '../core/library'
import type { Platform } from '../platform/platform'
import { useLibrary, usePlatform, useRemote } from './hooks'
import './screens.css'
import { Chip, useKeptFocus } from './parts'
import { t } from './strings'

/** The public release manifest of this project (`ReleaseChecker.kt`), and the page a person is sent to. */
const MANIFEST = 'https://api.github.com/repos/quiblo-iptv/quiblo-app/releases/latest'
export const RELEASES_PAGE = 'https://github.com/quiblo-iptv/quiblo-app/releases/latest'
/** What `desktop.yml` calls the installers. They come some minutes after the release, and most older ones have none. */
const INSTALLER = 'quiblo-desktop-'
const TIMEOUT_MILLIS = 15_000

export type UpdateCheck =
  | { readonly kind: 'current' }
  | { readonly kind: 'available'; readonly version: string }
  | { readonly kind: 'failed'; readonly reason: 'unreachable' | 'malformed' }

/**
 * Asks which release is the newest, and compares here (AC-UPD-05): what is sent says nothing about who asks.
 *
 * This app cannot install anything and only says that there is something, so a release with nothing for a computer in it
 * is no news.
 */
export async function checkForUpdate(platform: Platform): Promise<UpdateCheck> {
  let body: string
  try {
    const response = await platform.request({ url: MANIFEST, timeoutMs: TIMEOUT_MILLIS })
    if (response.status < 200 || response.status > 299) return { kind: 'failed', reason: 'unreachable' }
    body = await response.text()
  } catch {
    return { kind: 'failed', reason: 'unreachable' }
  }
  let tag: unknown
  let hasInstaller = false
  try {
    const release = JSON.parse(body) as { tag_name?: unknown; assets?: readonly { name?: unknown }[] } | null
    tag = release?.tag_name
    hasInstaller = Boolean(release?.assets?.some((it) => typeof it.name === 'string' && it.name.startsWith(INSTALLER)))
  } catch {
    return { kind: 'failed', reason: 'malformed' }
  }
  const latest = typeof tag === 'string' ? parseVersion(tag) : null
  const running = parseVersion(versionNumber(platform.version))
  if (!latest || !running) return { kind: 'failed', reason: 'malformed' }
  return hasInstaller && isNewer(latest, running) ? { kind: 'available', version: tag as string } : { kind: 'current' }
}

type Version = readonly [major: number, minor: number, patch: number, isRelease: number]

/** `AppVersion.kt`: three numbers, and a pre-release comes before the release of the same numbers. */
export function parseVersion(raw: string): Version | null {
  const match = /^v?(\d+)\.(\d+)\.(\d+)([-+].*)?$/i.exec(raw.trim())
  return match && [Number(match[1]), Number(match[2]), Number(match[3]), match[4] ? 0 : 1]
}

export function isNewer(one: Version, other: Version): boolean {
  for (let i = 0; i < one.length; i++) {
    if (one[i] !== other[i]) return (one[i] as number) > (other[i] as number)
  }
  return false
}

/** The number in what a platform calls itself, e.g. `Quiblo/0.38.0 (webOS)`. */
export const versionNumber = (text: string): string => /\d+\.\d+\.\d+[^\s)]*/.exec(text)?.[0] ?? text

// --- On launch -------------------------------------------------------------------------------------------------

/** Once for the life of the app (AC-UPD-04), so it is kept by nobody's screen: there are two that show it. */
let hasAsked = false
let offered: string | null = null
const watchers = new Set<() => void>()

function offer(version: string | null) {
  offered = version
  watchers.forEach((it) => it())
}

/** Says nothing unless there is a newer one (AC-UPD-03), and asks nobody when it is switched off (AC-UPD-02). */
async function checkOnLaunch(library: Library, platform: Platform) {
  if (hasAsked || !platform.openOutside) return
  hasAsked = true
  if (!library.settings.current().checkUpdates) return
  const answer = await checkForUpdate(platform)
  if (answer.kind === 'available') offer(answer.version)
}

/** "New version available", over whatever the app opened on: `TvUpdatePrompt.kt`. */
export function UpdatePrompt() {
  const library = useLibrary()
  const platform = usePlatform()
  const [, redraw] = useState(0)
  useEffect(() => {
    const watcher = () => redraw((it) => it + 1)
    watchers.add(watcher)
    void checkOnLaunch(library, platform)
    return () => { watchers.delete(watcher) }
  }, [])
  return offered && platform.openOutside ? <Offer version={offered} /> : null
}

function Offer({ version }: { version: string }) {
  const platform = usePlatform()
  // Back is *Later*, as Back over a panel has always been.
  const ref = useRemote<HTMLDivElement>((key) => key === 'back' && (offer(null), true))
  useKeptFocus(ref)
  return (
    <div ref={ref} class="dialog update-prompt" data-layer role="dialog" aria-label={t('tv_update_available_title')}>
      <div>
        <h2>{t('tv_update_available_title')}</h2>
        <p>{t('tv_update_available_body', version, versionNumber(platform.version))}</p>
        <div class="chips">
          <Chip
            first selected label={t('tv_update_now')}
            onPress={() => {
              offer(null)
              platform.openOutside?.(RELEASES_PAGE)
            }}
          />
          <Chip selected={false} label={t('tv_update_later')} onPress={() => offer(null)} />
        </div>
      </div>
    </div>
  )
}

/** For tests: as when the app has just been opened. */
export function forgetUpdate(): void {
  hasAsked = false
  offered = null
}
