// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import type { Verdict } from '../../src/core/library'
import type { Episode, HistoryEntry } from '../../src/core/model'
import type { Engine, EngineState, Media, PlayRequest } from '../../src/platform/platform'
import { offersNext, PlayerScreen, steppedBy, zappedBy } from '../../src/ui/player'
import { focused } from '../../src/ui/remote'
import { t } from '../../src/ui/strings'
import type { Screen } from './fakes'
import { at, channel, choose, fakeLibrary, fakePlatform, keys, layOutInOrder, show } from './fakes'

const MINUTE = 60_000

const playing: EngineState = {
  status: 'ready', wantsToPlay: true, position: 10 * MINUTE, duration: 90 * MINUTE, audioTracks: [], audioTrack: null,
  textTracks: [], textTrack: null, fault: null, attempt: 0, video: null,
}

/** An engine that plays nothing and writes down what it was told. */
function fakeEngine() {
  const listeners = new Set<() => void>()
  const fake = {
    loaded: [] as Media[],
    seeks: [] as number[],
    engine: {
      state: { ...playing, status: 'idle' },
      cues: [],
      subscribe: (listener) => { listeners.add(listener); return () => { listeners.delete(listener) } },
      configure: vi.fn(),
      load: (media) => { fake.loaded.push(media) },
      play: () => fake.become({ wantsToPlay: true }),
      pause: () => fake.become({ wantsToPlay: false }),
      seek: (position) => { fake.seeks.push(position) },
      stop: vi.fn(), selectAudio: vi.fn(), selectText: vi.fn(), setAspect: vi.fn(), destroy: vi.fn(),
    } as { -readonly [K in keyof Engine]: Engine[K] },
    become(change: Partial<EngineState>) {
      fake.engine.state = { ...fake.engine.state, ...change }
      listeners.forEach((it) => it())
    },
  }
  return fake
}

const episode = (number: number): Episode => ({
  id: String(number), title: `Part ${number}`, season: 1, number, streamUrl: `episode:${number}`, imageUrl: null,
  durationSeconds: null,
})
const film: PlayRequest = { channel: channel(1, 'A film'), startAt: 0, origin: 'ROW' }
const episodes = [episode(1), episode(2)]
const series: PlayRequest = {
  channel: channel(2, 'A series', { kind: 'SERIES' }), episode: episodes[0] as Episode, episodes, startAt: 0, origin: 'ROW',
}
const channels = [1, 2, 3].map((it) => channel(it, `Channel ${it}`, { kind: 'LIVE' }))
const live: PlayRequest = { channel: channels[0]!, queue: channels, startAt: 0, origin: 'ROW' }

beforeAll(layOutInOrder)
let screen: Screen
afterEach(async () => {
  vi.useRealTimers()
  await screen?.close()
})

async function play(request: PlayRequest, verdict?: Verdict, ambientPlayer = false) {
  const fake = fakeEngine()
  const saved: HistoryEntry[] = []
  const library = fakeLibrary({
    playback: { addresses: async () => ['http://example.invalid/1.ts', 'http://example.invalid/1.m3u8'],
      ...(verdict && { diagnose: async () => verdict }) },
    history: { save: async (entry: HistoryEntry) => { saved.push(entry) }, watched: vi.fn() },
  }, { settings: { ambientPlayer } })
  screen = await show(<PlayerScreen request={request} />, { library, platform: fakePlatform({ createEngine: () => fake.engine }) })
  const become = async (change: Partial<EngineState>) => {
    await act(async () => fake.become(change))
    // What the change set going, such as asking whose fault it is, has its answer drawn too.
    await act(async () => {})
  }
  return { fake, saved, library, become }
}

describe('what comes after', () => {
  it('is the next episode, and nothing after the last', () => {
    expect(steppedBy({ ...series, startAt: 5 }, 1)).toMatchObject({ episode: { id: '2' }, startAt: 0 })
    expect(steppedBy({ ...series, episode: episodes[1] as Episode }, 1)).toBeNull()
    expect(steppedBy(film, 1)).toBeNull()
  })

  it('is the next channel, round and round', () => {
    expect(zappedBy(live, 1).channel.id).toBe(2)
    expect(zappedBy(live, -1).channel.id).toBe(3)
    expect(zappedBy(film, 1)).toBe(film)
  })

  it('is only offered for the episode that has ended', () => {
    const ended = { ...playing, status: 'ended' } as const
    expect(offersNext(series, series, ended, false)).toBe(true)
    expect(offersNext(series, null, ended, false)).toBe(false)
    expect(offersNext(series, series, ended, true)).toBe(false)
    expect(offersNext(series, series, playing, false)).toBe(false)
  })
})

describe('the player', () => {
  it('gives the engine the address, and the other one to fall back on', async () => {
    const { fake } = await play({ ...film, startAt: 5 * MINUTE })
    expect(fake.loaded).toHaveLength(1)
    expect(fake.loaded[0]).toMatchObject({
      url: 'http://example.invalid/1.ts', alternatives: ['http://example.invalid/1.m3u8'], startAt: 5 * MINUTE, isLive: false,
    })
  })

  it('pauses and shows its buttons with OK, and hides them with Back before it leaves', async () => {
    const { fake, become } = await play(film)
    await become(playing)
    await keys('ok')
    expect(fake.engine.state.wantsToPlay).toBe(false)
    expect(at()).toBe(t('tv_a11y_play'))
    await keys('back')
    expect(screen.root.querySelector('.controls')).toBeNull()
    expect(screen.navigation.pop).not.toHaveBeenCalled()
    await keys('back')
    expect(screen.navigation.pop).toHaveBeenCalledOnce()
  })

  it('goes back and forward with the arrows while nothing is over the picture', async () => {
    const { fake, become } = await play(film)
    await become(playing)
    await keys('right')
    expect(fake.seeks).toEqual([10 * MINUTE + 10_000])
  })

  it('goes from the buttons to the timeline to the options, and moves the film once', async () => {
    const { fake, become } = await play(film)
    await become(playing)
    await keys('down')
    await keys('down')
    expect(focused()?.getAttribute('role')).toBe('slider')
    await keys('right', 'right', 'right')
    expect(fake.seeks).toEqual([])
    await keys('down')
    expect(fake.seeks).toEqual([10 * MINUTE + 30_000])
    expect(focused()?.closest('.options')).not.toBeNull()
  })

  it('changes the channel with up and with channel down', async () => {
    const { become } = await play(live)
    await become({ ...playing, duration: 0 })
    await keys('channelDown')
    expect(screen.navigation.replaceTop).toHaveBeenLastCalledWith({ kind: 'playing', request: { ...live, channel: channels[1] } })
    await keys('up')
    expect(screen.navigation.replaceTop).toHaveBeenLastCalledWith({ kind: 'playing', request: { ...live, channel: channels[2] } })
  })

  it('keeps the place, and not one of a film that never played', async () => {
    const { saved, become } = await play(film)
    await become({ status: 'opening', position: 3000 })
    expect(saved).toEqual([])
    await become(playing)
    await become({ position: 10 * MINUTE + 200 })
    expect(saved).toHaveLength(1)
    expect(saved[0]).toMatchObject({ key: 'key-1', position: 10 * MINUTE, duration: 90 * MINUTE })
    await become({ position: 10 * MINUTE + 11_000 })
    expect(saved).toHaveLength(2)
  })

  it('keeps an episode under its own address and names its series', async () => {
    const { saved, become } = await play(series)
    await become(playing)
    expect(saved[0]).toMatchObject({ key: 'episode:1', seriesKey: 'key-2', season: 1, episode: 1 })
  })

  it('never keeps a place in a channel', async () => {
    const { saved, become } = await play(live)
    await become({ ...playing, duration: 0 })
    expect(saved).toEqual([])
  })

  it('offers the next episode, and does not go on when it is told to stop', async () => {
    const { become } = await play(series)
    await become({ ...playing, status: 'ended' })
    expect(at()).toBe(t('tv_player_next_episode_play'))
    await choose(t('tv_player_next_episode_stop'))
    expect(screen.root.querySelector('.next-episode')).toBeNull()
    expect(screen.navigation.replaceTop).not.toHaveBeenCalled()
  })

  it('goes on to the next episode by itself', async () => {
    const { become } = await play(series)
    vi.useFakeTimers()
    await become({ ...playing, status: 'ended' })
    for (let second = 0; second < 5; second++) await act(async () => { vi.advanceTimersByTime(1000) })
    expect(screen.navigation.replaceTop).toHaveBeenCalledWith(
      { kind: 'playing', request: { ...series, episode: episodes[1], startAt: 0 } },
    )
  })

  it('says whose fault it is, and tries again from where it was', async () => {
    const verdict: Verdict = {
      side: 'provider', message: 'player_error_gone', values: [], advice: 'player_error_gone', details: 'HTTP 404',
    }
    const { fake, become } = await play(film, verdict)
    await become(playing)
    await become({ status: 'error', fault: { kind: 'http', httpStatus: 404, code: null } })
    expect(screen.root.textContent).toContain(t('player_side_provider'))
    expect(screen.root.textContent).toContain('HTTP 404')
    expect(at()).toBe(t('player_retry'))
    await keys('ok')
    expect(fake.loaded).toHaveLength(2)
    expect(fake.loaded[1]?.startAt).toBe(10 * MINUTE)
  })

  it('offers a choice of audio only where there is one', async () => {
    const { fake, become } = await play(film)
    const track = (id: string) => ({ id, label: `Track ${id}`, language: null })
    await become({ ...playing, audioTracks: [track('1')], audioTrack: '1' })
    await keys('down')
    expect(screen.root.querySelector(`[aria-label="${t('tv_player_audio')}"]`)).toBeNull()
    await become({ audioTracks: [track('1'), track('2')] })
    await choose(t('tv_player_audio'))
    await choose('Track 2')
    expect(fake.engine.selectAudio).toHaveBeenCalledWith('2')
  })

  it('lights the bars while there is a picture that leaves some, and only when it is asked to (BUG-148)', async () => {
    const isLit = () => screen.root.querySelector('.picture-light') !== null
    const { become } = await play(film, undefined, true)
    await become({ status: 'opening' })
    expect(isLit()).toBe(false)
    await become(playing)
    expect(isLit()).toBe(true)
    // The last picture is still up while the next piece is on its way.
    await become({ status: 'buffering' })
    expect(isLit()).toBe(true)
    // Any other way of fitting a picture fills the screen with it.
    await become(playing)
    await keys('up')
    expect(isLit()).toBe(false)
    await screen.close()

    const { become: becomeUnlit } = await play(film)
    await becomeUnlit(playing)
    expect(isLit()).toBe(false)
  })
})
