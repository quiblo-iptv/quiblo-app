/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { BY_SEASON, arrangeSeasons, seriesPreferenceKey } from './arrangement'
import { type AccountEvidence, streamEvidence, verdictOf } from './diagnosis'
import type { Answer, Fetch } from './failure'
import type { Playback } from './library'
import type { Channel, FilmDetails, SeriesDetails, SubtitleFile } from './model'
import { type Context, NOBODY, type ProfileStore } from './profileData'
import { SEPARATOR } from './shelf'
import type { Account, SourceStore } from './sources'
import { sniffSubtitleFormat } from './subtitles'
import type { Panel } from './xtream/client'
import { type LiveExtension, liveExtension, resolveLocator } from './xtream/url'

/**
 * What a player needs to be told. Ported from `ChannelRepository.kt`, `XtreamSource.kt`, `SeriesPreferenceRepository.kt`,
 * `SubtitleRepository.kt` and `PlaybackDiagnoser.kt`.
 */
const DETAILS_LIFETIME = 30 * 60_000
const HEALTH_LIFETIME = 60_000
const SUBTITLE_TIMEOUT = 5_000
const SUBTITLE_LENGTH = 8 * 1024 * 1024
const SNIFFED = 4_096

export function createPlayback(
  { events, now }: Context, profile: ProfileStore, { sources, account }: SourceStore, panel: Panel, fetch: Fetch,
): Playback {
  /** What the panel said about one title, for as long as somebody may be going in and out of its page. A failure is asked again. */
  function detailsOf<T>(ask: (account: Account, id: string) => Promise<Answer<T>>) {
    const held = new Map<string, { readonly at: number; readonly details: T }>()
    return async (channel: Channel): Promise<T | null> => {
      const id = channel.sourceId + SEPARATOR + channel.key
      const known = held.get(id)
      const age = known ? now() - known.at : -1
      if (known && age >= 0 && age < DETAILS_LIFETIME) return known.details
      const access = channel.providerStreamId === null ? null : await account(channel.sourceId)
      if (!access || channel.providerStreamId === null) return null
      const answer = await ask(access, channel.providerStreamId)
      if (!answer.ok) return null
      held.set(id, { at: now(), details: answer.value })
      return answer.value
    }
  }
  const series = detailsOf<SeriesDetails>(({ base, credentials }, id) => panel.series(base, credentials, id))
  const film = detailsOf<FilmDetails>(({ base, credentials }, id) => panel.film(base, credentials, id))

  /**
   * Whether there are subtitles at an address, before a player is given it: a panel that has none answers with a
   * page or with nothing at all, and a player then gives up on the film (BUG-045).
   */
  async function hasSubtitles(file: SubtitleFile): Promise<boolean> {
    try {
      const response = await fetch({ url: file.url, timeoutMs: SUBTITLE_TIMEOUT })
      if (response.status < 200 || response.status > 299) return false
      const text = await response.text()
      const head = text.slice(0, SNIFFED)
      return text.length <= SUBTITLE_LENGTH && !/<html/i.test(head) && sniffSubtitleFormat(head) !== null
    } catch {
      return false
    }
  }

  /** Whose address was given out last: the one that is not playing. */
  let playing: number | null = null
  const health = new Map<number, { readonly at: number; readonly answer: Promise<AccountEvidence> }>()

  function accountHealth(sourceId: number | null): Promise<AccountEvidence> {
    const source = sources.all().find((it) => it.id === sourceId)
    if (source?.kind !== 'XTREAM') return Promise.resolve({ state: source ? 'none' : 'unavailable' })
    const held = health.get(source.id)
    if (held && now() - held.at >= 0 && now() - held.at < HEALTH_LIFETIME) return held.answer
    const answer = account(source.id)
      .then((access) => access && panel.health(access.base, access.credentials))
      .then((it): AccountEvidence => it ?? { state: 'unavailable' })
    health.set(source.id, { at: now(), answer })
    return answer
  }

  return {
    async addresses(channel, episode) {
      playing = channel.sourceId
      const locator = episode?.streamUrl ?? channel.streamUrl
      const source = sources.all().find((it) => it.id === channel.sourceId)
      if (source?.kind !== 'XTREAM') return [locator]
      const access = await account(channel.sourceId)
      if (!access) return []
      const first = liveExtension(source.liveFormat, source.allowedLiveFormats)
      // A panel that serves only one of the two says so with a failure, and then the other is worth a try.
      const extensions: readonly LiveExtension[] = channel.kind === 'LIVE' ? [first, first === 'ts' ? 'm3u8' : 'ts'] : [first]
      const addresses = extensions.map((extension) =>
        resolveLocator(access.base, access.credentials, locator, extension) ?? locator)
      return addresses.filter((address, index) => addresses.indexOf(address) === index)
    },
    series,
    film,
    async subtitles(channel) {
      const files = channel.kind === 'VOD' ? (await film(channel))?.subtitles ?? [] : []
      const checked = await Promise.all(files.map(hasSubtitles))
      return files.filter((_, index) => checked[index])
    },
    seriesPreference: (channel) => profile.get('series').get(seriesPreferenceKey(channel)) ?? BY_SEASON,
    async setSeriesPreference(channel, preference) {
      if (profile.id === NOBODY) return
      events.emit('settings')
      await profile.put('series', new Map(profile.get('series')).set(seriesPreferenceKey(channel), preference))
    },
    arrange: arrangeSeasons,
    async diagnose(fault, url, hadPlayed) {
      // `onLine` is wrong when it says yes and right when it says no.
      const isOnline = typeof navigator === 'undefined' || navigator.onLine !== false
      const evidence = isOnline
        ? await accountHealth(playing ?? sources.active()?.id ?? null)
        : { state: 'offline' } as const
      return verdictOf(isOnline, evidence, streamEvidence(fault, hadPlayed), url)
    },
  }
}
