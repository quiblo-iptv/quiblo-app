// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Platform } from '../../src/platform/platform'
import { RequestError } from '../../src/platform/platform'
import { t } from '../../src/ui/strings'
import { forgetUpdate, isNewer, parseVersion, RELEASES_PAGE, UpdatePrompt } from '../../src/ui/update'
import type { Screen } from './fakes'
import { at, fakeLibrary, fakePlatform, keys, layOutInOrder, show } from './fakes'

beforeAll(layOutInOrder)
beforeEach(forgetUpdate)
let screen: Screen
afterEach(() => screen.close())

const answer = (body: string, status = 200): Platform['request'] => vi.fn(async () => ({ status, url: '', text: async () => body }))
const release = (tag: string, ...names: string[]) =>
  JSON.stringify({ tag_name: tag, assets: [`quiblo-tv-${tag}.apk`, ...names].map((name) => ({ name })) })
const withInstaller = (tag: string) => release(tag, `quiblo-desktop-${tag}-windows-setup.exe`)
const isShown = () => screen.root.textContent?.includes(t('tv_update_available_title')) ?? false

describe('the update prompt', () => {
  it('asks once for the life of the app, and opens the releases (AC-UPD-01, AC-UPD-04)', async () => {
    const request = answer(withInstaller('v0.39.0'))
    const openOutside = vi.fn()
    const platform = fakePlatform({ request, openOutside })
    screen = await show(<UpdatePrompt />, { platform })
    expect(screen.root.textContent).toContain('0.38.0')
    expect(at()).toBe(t('tv_update_now'))
    await keys('ok')
    expect(openOutside).toHaveBeenCalledWith(RELEASES_PAGE)
    expect(isShown()).toBe(false)
    await screen.close()
    screen = await show(<UpdatePrompt />, { platform })
    expect(isShown()).toBe(false)
    expect(request).toHaveBeenCalledOnce()
  })

  it('goes away with Back', async () => {
    screen = await show(<UpdatePrompt />, { platform: fakePlatform({ request: answer(withInstaller('v1.0.0')), openOutside: vi.fn() }) })
    await keys('back')
    expect(isShown()).toBe(false)
  })

  it('is still there on the next screen when it was not answered', async () => {
    const platform = fakePlatform({ request: answer(withInstaller('v1.0.0')), openOutside: vi.fn() })
    screen = await show(<UpdatePrompt />, { platform })
    await screen.close()
    screen = await show(<UpdatePrompt />, { platform })
    expect(isShown()).toBe(true)
  })

  it('asks nobody when it is switched off or nothing can be opened (AC-UPD-02)', async () => {
    const request = answer(withInstaller('v1.0.0'))
    const library = fakeLibrary({}, { settings: { checkUpdates: false } })
    screen = await show(<UpdatePrompt />, { library, platform: fakePlatform({ request, openOutside: vi.fn() }) })
    await screen.close()
    forgetUpdate()
    screen = await show(<UpdatePrompt />, { platform: fakePlatform({ request }) })
    expect(request).not.toHaveBeenCalled()
  })

  it.each([
    ['the same version', answer(withInstaller('v0.38.0'))],
    ['an older one', answer(withInstaller('v0.9.9'))],
    ['a newer one with nothing for a computer in it', answer(release('v1.0.0'))],
    ['no network', vi.fn(async () => { throw new RequestError('offline') })],
    ['a refusal', answer('rate limited', 403)],
    ['something that is not a manifest', answer('<html>')],
    ['a manifest without a version', answer('null')],
  ])('says nothing about %s (AC-UPD-03)', async (_, request) => {
    screen = await show(<UpdatePrompt />, { platform: fakePlatform({ request, openOutside: vi.fn() }) })
    expect(screen.root.textContent).toBe('')
  })

  it('says nothing about who asks (AC-UPD-05)', async () => {
    const request = answer(release('v0.38.0'))
    screen = await show(<UpdatePrompt />, { platform: fakePlatform({ request, openOutside: vi.fn() }) })
    const asked = vi.mocked(request).mock.calls[0]?.[0]
    expect(asked?.headers).toBeUndefined()
    expect(asked?.url).not.toContain('?')
  })

  it('compares versions as numbers, and a pre-release as less than its release', async () => {
    screen = await show(null)
    const newer = (one: string, other: string) => isNewer(parseVersion(one) as never, parseVersion(other) as never)
    expect(newer('v0.10.0', '0.9.9')).toBe(true)
    expect(newer('1.0.0', '1.0.0-beta1')).toBe(true)
    expect(newer('1.0.0-beta1', '1.0.0')).toBe(false)
    expect(newer('1.0.0', '1.0.0')).toBe(false)
    expect(parseVersion('1.0')).toBeNull()
  })
})
