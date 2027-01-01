/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RefObject } from 'preact'
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Channel, Episode, Season, SeriesDetails, WatchOrigin } from '../core/model'
import { useAmbientSink } from './artwork'
import { BackButton } from './back'
import {
  Actions, DetailButton, DetailHeader, FavouriteButton, OpinionButtons, ratingLabel, RefreshButton, RefreshOutcomeLine,
  runtimeLabel, SeenButton, useEnriched, useSeen, Versions,
} from './details'
import { useAsync, useLibrary, useRemote, useTopics } from './hooks'
import type { Section } from './lists'
import { Column } from './lists'
import { useNavigation } from './navigation'
import { Chip, Message, Spinner } from './parts'
import { currentLayer, focusFirst } from './remote'
import { plural, t } from './strings'
import { toDp } from './units'

const EPISODE = 58

/** A series' own page, down to its episodes: `TvSeriesScreen.kt`. */
export function SeriesScreen({ channel: opened, origin }: { channel: Channel; origin: WatchOrigin }) {
  const library = useLibrary()
  const navigation = useNavigation()
  const [channel, setChannel] = useState(opened)
  const { value: details, settled } = useAsync(() => library.playback.series(channel), [channel.key])
  const page = useRemote<HTMLDivElement>((key) => key === 'back' && (navigation.pop(), true))
  return (
    <div ref={page} class="page">
      <BackButton />
      {details
        ? <Loaded key={channel.key} channel={channel} details={details} origin={origin} onSelectVersion={setChannel} />
        : <div class="fill" data-f tabIndex={-1}>{settled ? <Message>{t('tv_series_unavailable')}</Message> : <Spinner />}</div>}
    </div>
  )
}

function Loaded({ channel, details, origin, onSelectVersion }: {
  channel: Channel
  details: SeriesDetails
  origin: WatchOrigin
  onSelectVersion: (channel: Channel) => void
}) {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  useTopics('history', 'favourites', 'watched', 'titles', 'catalogue')
  const enriched = useEnriched(channel)
  const seen = useSeen(channel)
  const { metadata } = enriched
  const artwork = metadata?.posterUrl ?? details.coverUrl ?? channel.logoUrl
  useEffect(() => ambient({ kind: 'artwork', url: artwork }), [artwork])
  const header = useRef<HTMLDivElement>(null)
  useLayoutEffect(() => {
    if (header.current && currentLayer().contains(header.current)) focusFirst(currentLayer())
  }, [])

  const [preference, setPreference] = useState(() => library.playback.seriesPreference(channel))
  const seasons = useMemo(() => library.playback.arrange(details.seasons, preference), [details, preference])
  const [chosen, setChosen] = useState(0)
  const [landOn, setLandOn] = useState<string | null>(null)
  // Back from an episode the page is on that one, which after a few in a row is not the one that was pressed.
  const returned = navigation.returned.current?.episode?.id
  useLayoutEffect(() => {
    const season = seasons.findIndex((it) => it.episodes.some((episode) => episode.id === returned))
    if (!returned || season < 0) return
    navigation.returned.current = null
    setChosen(season)
    setLandOn(returned)
  }, [returned])

  const run = useMemo(() => episodeRun(details.seasons), [details])
  const last = library.history.lastEpisode(channel.sourceId, channel.key)
  const resume = last && run.find((it) => it.streamUrl === last.key)
  const first = run[0]
  const savedPlace = (episode: Episode) => library.history.resumePosition(channel.sourceId, episode.streamUrl)
  const play = (episode: Episode, startAt = savedPlace(episode)) => {
    setLandOn(null)
    navigation.push({ kind: 'playing', request: { channel, episode, episodes: run, startAt, origin } })
  }
  const arrange = (change: Partial<typeof preference>) => {
    const next = { ...preference, ...change }
    setPreference(next)
    setChosen(0)
    void library.playback.setSeriesPreference(channel, next)
  }

  const [top, topHeight] = useMeasured(header, 300)
  const [choices, choicesHeight] = useMeasured(useRef<HTMLDivElement>(null), 100)
  const sections: Section[] = [
    {
      key: 'header', height: topHeight, fromTop: true, render: () => (
        <div ref={top}>
          <DetailHeader
            urls={[channel.logoUrl, details.coverUrl, metadata?.posterUrl]} title={details.title || channel.name}
            facts={[
              ratingLabel(metadata?.rating),
              (details.releaseYear ?? metadata?.releaseYear)?.toString(),
              seasons.length > 0 ? plural('tv_series_seasons', seasons.length) : null,
              metadata?.ageRating,
              metadata?.genres.join(', '),
            ]}
            overview={details.overview || metadata?.overview || null} isWaiting={false} metadata={metadata}
          >
            <Actions seen={seen}>
              {resume && (
                <DetailButton
                  icon="play" primary first label={t('tv_series_resume', resume.season, resume.number)}
                  onPress={() => play(resume)}
                />
              )}
              {first && (resume
                ? <DetailButton icon="previous" name={t('tv_detail_from_start')} onPress={() => play(first, 0)} />
                : (
                  <DetailButton
                    icon="play" primary first label={t(seen.at === null ? 'tv_detail_play' : 'tv_detail_watch_again')}
                    onPress={() => play(first, 0)}
                  />
                ))}
              <FavouriteButton channel={channel} />
              <SeenButton seen={seen} />
              <OpinionButtons channel={channel} />
              {resume && last && (
                <DetailButton icon="trash" name={t('tv_detail_remove_history')} onPress={() => void library.history.remove(last)} />
              )}
              <RefreshButton enriched={enriched} />
            </Actions>
            <RefreshOutcomeLine outcome={enriched.outcome} />
          </DetailHeader>
        </div>
      ),
    },
    {
      key: 'choices', height: choicesHeight, render: () => (
        <div ref={choices} class="series-choices">
          {run.length === 0 && <p class="no-episodes">{t('tv_series_no_episodes')}</p>}
          <Versions versions={library.catalogue.versions(channel)} shownKey={channel.key} onSelect={onSelectVersion} />
          {run.length > 0 && (
            <div class="chips" data-group>
              <Chip
                label={t('tv_series_merge_seasons')} selected={preference.isMerged}
                onPress={() => arrange({ isMerged: !preference.isMerged })}
              />
              <Chip
                label={t('tv_series_newest_first')} selected={preference.isDescending}
                onPress={() => arrange({ isDescending: !preference.isDescending })}
              />
            </div>
          )}
          {seasons.length > 1 && (
            <div class="chips" data-group>
              {seasons.map((it, i) => (
                <Chip key={it.number} label={seasonName(it)} selected={i === chosen} onPress={() => setChosen(i)} />
              ))}
            </div>
          )}
        </div>
      ),
    },
    ...(seasons[Math.min(chosen, seasons.length - 1)]?.episodes ?? []).map((episode): Section => ({
      key: episode.id, height: EPISODE, render: () => <EpisodeRow episode={episode} onPress={() => play(episode)} />,
    })),
  ]
  return <Column class="series" sections={sections} landOn={landOn} />
}

/** The height [ref] turned out to have, which only the page can say of a paragraph. */
function useMeasured(ref: RefObject<HTMLDivElement | null>, guess: number): [RefObject<HTMLDivElement | null>, number] {
  const [height, setHeight] = useState(guess)
  useLayoutEffect(() => {
    const found = Math.ceil(toDp(ref.current?.offsetHeight ?? 0))
    if (found > 0 && found !== height) setHeight(found)
  })
  return [ref, height]
}

function EpisodeRow({ episode, onPress }: { episode: Episode; onPress: () => void }) {
  const length = runtimeLabel(episode.durationSeconds)
  return (
    <div data-f tabIndex={-1} role="button" class="episode" onClick={onPress}>
      <b>{t('tv_series_episode_number', episode.season, episode.number)}</b>
      <span class="name" dir="auto">{episode.title}</span>
      {length && <i>{length}</i>}
    </div>
  )
}

function seasonName(season: Season): string {
  // Zero is all of them in one, and also what a provider calls its specials, which come with a name.
  if (season.number === 0 && !season.name) return t('tv_series_all_episodes')
  return season.name.trim() || t('tv_series_season', season.number)
}

/** The episodes in the order they are watched, whatever order the page shows them in. */
export function episodeRun(seasons: readonly Season[]): readonly Episode[] {
  return seasons.reduce<Episode[]>((all, it) => all.concat(it.episodes), [])
    .sort((a, b) => a.season - b.season || a.number - b.number)
}
