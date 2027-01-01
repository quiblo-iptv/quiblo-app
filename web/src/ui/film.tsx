/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useEffect, useState } from 'preact/hooks'
import type { Channel, WatchOrigin } from '../core/model'
import { releaseYearIn } from '../core/titles'
import { useAmbientSink } from './artwork'
import { BackButton } from './back'
import {
  Actions, DetailButton, DetailHeader, FavouriteButton, OpinionButtons, ratingLabel, RefreshButton, RefreshOutcomeLine,
  runtimeLabel, SeenButton, useEnriched, useSeen, Versions,
} from './details'
import { useAsync, useLibrary, useRemote, useTopics } from './hooks'
import { useNavigation } from './navigation'
import { t } from './strings'

/** A film's own page: `TvMovieScreen.kt`. */
export function FilmScreen({ channel: opened, origin }: { channel: Channel; origin: WatchOrigin }) {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  useTopics('history', 'favourites', 'watched', 'titles', 'catalogue')
  const [channel, setChannel] = useState(opened)
  const { value: details, settled } = useAsync(() => library.playback.film(channel), [channel.key])
  const enriched = useEnriched(channel)
  const seen = useSeen(channel)
  const { metadata } = enriched
  const artwork = metadata?.posterUrl ?? details?.coverUrl ?? channel.logoUrl
  useEffect(() => ambient({ kind: 'artwork', url: artwork }), [artwork])
  const page = useRemote<HTMLDivElement>((key) => key === 'back' && (navigation.pop(), true))

  const resumeAt = library.history.resumePosition(channel.sourceId, channel.key)
  const entry = library.history.entry(channel.sourceId, channel.key)
  const play = (startAt: number) => navigation.push({ kind: 'playing', request: { channel, startAt, origin } })
  const genres = metadata?.genres.length ? metadata.genres.join(', ') : details?.genre
  return (
    <div ref={page} class="page centred">
      <BackButton />
      <DetailHeader
        urls={[channel.logoUrl, details?.coverUrl, metadata?.posterUrl]}
        title={details?.title || channel.name}
        facts={[
          ratingLabel(metadata?.rating),
          (releaseYearIn(details?.releaseDate) ?? metadata?.releaseYear)?.toString(),
          runtimeLabel(details?.durationSeconds) ?? runtimeLabel((metadata?.runtimeMinutes ?? 0) * 60),
          metadata?.ageRating,
          genres,
        ]}
        overview={details?.overview || metadata?.overview || null}
        isWaiting={!settled || enriched.isAsking} metadata={metadata}
      >
        <Actions seen={seen}>
          {/* Keyed apart from "Play", so that a film stopped halfway comes back to its own button. */}
          {resumeAt > 0
            ? <DetailButton icon="play" label={t('tv_detail_resume')} primary first onPress={() => play(resumeAt)} />
            : (
              <DetailButton
                icon="play" label={t(seen.at === null ? 'tv_detail_play' : 'tv_detail_watch_again')} primary first
                onPress={() => play(0)}
              />
            )}
          {resumeAt > 0 && <DetailButton icon="previous" name={t('tv_detail_from_start')} onPress={() => play(0)} />}
          <FavouriteButton channel={channel} />
          <SeenButton seen={seen} />
          <OpinionButtons channel={channel} />
          {resumeAt > 0 && entry && (
            <DetailButton icon="trash" name={t('tv_detail_remove_history')} onPress={() => void library.history.remove(entry)} />
          )}
          <RefreshButton enriched={enriched} />
        </Actions>
        <Versions versions={library.catalogue.versions(channel)} shownKey={channel.key} onSelect={setChannel} />
        <RefreshOutcomeLine outcome={enriched.outcome} />
      </DetailHeader>
    </div>
  )
}
