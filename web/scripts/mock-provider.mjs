/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { createReadStream, readFileSync, statSync } from 'node:fs'
import { createServer } from 'node:http'
import { join } from 'node:path'
import { gzipSync } from 'node:zlib'
import { backdrop, logo, poster, still } from './mock/art.mjs'
import {
  buildCatalogue, dateOf, genreName, GENRES, hash, isArabic, NOT_CARRIED, personOf, plotOf, programmes,
} from './mock/catalogue.mjs'
import { LOOKS, moved, prepareMedia, SEGMENT_SECONDS, SEGMENTS, subtitles } from './mock/media.mjs'

/**
 * A provider that does not exist, to develop and test against: an Xtream panel, a playlist host and a stand-in for
 * The Movie Database. `npm run mock`, then:
 *
 *   Xtream       http://127.0.0.1:18100   demo / demo
 *   Playlist     http://127.0.0.1:18100/playlist.m3u
 *   TMDB         http://127.0.0.1:18100/tmdb/3   key: demo   (pictures under /tmdb/t/p)
 *
 * Other accounts, each with the password demo: `hls` and `ts` may use one live format only, `silent` is not told
 * which, `expired` and `disabled` are what they say, `empty` has nothing on its shelves. Any other is refused.
 * The shelf called "Tests and faults" has channels and films that go wrong, each in one way and by name.
 *
 * Switches: --port, --host, --films, --series, --channels, --slow=300 (milliseconds before each answer of the
 * panel), --no-media.
 */
const switches = Object.fromEntries(process.argv.slice(2).map((word) => {
  const [name, value] = word.replace(/^--/, '').split('=')
  return [name, value ?? 'true']
}))
const number = (name, otherwise) => (switches[name] === undefined ? otherwise : Number(switches[name]))
const PORT = number('port', 18100)
const HOST = switches.host ?? '127.0.0.1'
const SLOW = number('slow', 0)
const MEDIA = join(import.meta.dirname, '..', '.media')
const STARTED = Date.now()

const log = (words) => console.log(words)
const catalogue = buildCatalogue({
  films: number('films', 600), series: number('series', 60), channels: number('channels', 120), now: STARTED,
})
const filmsById = new Map(catalogue.filmList.map((film) => [film.id, film]))
const seriesById = new Map(catalogue.seriesList.map((series) => [series.id, series]))
const channelsById = new Map(catalogue.channelList.map((channel) => [channel.id, channel]))
const media = switches['no-media'] ? Promise.resolve(false) : prepareMedia(MEDIA, log)

// --- Answers -------------------------------------------------------------------------------------------------

const OPEN_TO_ALL = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Expose-Headers': 'Content-Length, Content-Range, Content-Type, Retry-After',
}

function send(request, response, status, type, body, more = {}) {
  const headers = { ...OPEN_TO_ALL, 'Content-Type': type, ...more }
  let bytes = typeof body === 'string' ? Buffer.from(body) : body
  if (bytes.length > 4096 && /\bgzip\b/.test(request.headers['accept-encoding'] ?? '') && !type.startsWith('video')) {
    bytes = gzipSync(bytes, { level: 1 })
    headers['Content-Encoding'] = 'gzip'
  }
  headers['Content-Length'] = bytes.length
  response.writeHead(status, headers)
  response.end(request.method === 'HEAD' ? undefined : bytes)
}

const json = (request, response, value, status = 200) =>
  send(request, response, status, 'application/json; charset=utf-8', typeof value === 'string' ? value : JSON.stringify(value))
const drawing = (request, response, svg) =>
  send(request, response, 200, 'image/svg+xml; charset=utf-8', svg, { 'Cache-Control': 'max-age=86400' })
const refuse = (request, response, status, words = '') => send(request, response, status, 'text/html; charset=utf-8', words)

function sendFile(request, response, name, type, breaksAt) {
  const path = join(MEDIA, name)
  let size
  try {
    size = statSync(path).size
  } catch {
    return refuse(request, response, 503, 'No test films: ffmpeg was not found.')
  }
  const range = /^bytes=(\d*)-(\d*)$/.exec(request.headers.range ?? '')
  let start = 0
  let end = size - 1
  if (range && (range[1] || range[2])) {
    start = range[1] ? Number(range[1]) : Math.max(0, size - Number(range[2]))
    end = range[1] && range[2] ? Math.min(Number(range[2]), end) : end
    if (start > end) {
      response.writeHead(416, { ...OPEN_TO_ALL, 'Content-Range': `bytes */${size}` })
      return response.end()
    }
  }
  response.writeHead(range ? 206 : 200, {
    ...OPEN_TO_ALL, 'Content-Type': type, 'Accept-Ranges': 'bytes', 'Content-Length': end - start + 1,
    ...(range ? { 'Content-Range': `bytes ${start}-${end}/${size}` } : {}),
  })
  if (request.method === 'HEAD') return response.end()
  const cut = breaksAt ? Math.floor(size * breaksAt) : size
  if (start >= cut) return response.destroy()
  const file = createReadStream(path, { start, end: Math.min(end, cut - 1) })
  file.pipe(response, { end: cut > end })
  if (cut <= end) file.on('end', () => setTimeout(() => response.destroy(), 200))
  response.on('close', () => file.destroy())
}

// --- The panel -----------------------------------------------------------------------------------------------

const ACCOUNTS = {
  demo: { formats: ['m3u8', 'ts', 'rtmp'] },
  hls: { formats: ['m3u8'] },
  ts: { formats: ['ts'] },
  silent: { formats: null },
  expired: { formats: ['m3u8', 'ts'], status: 'Expired', expires: -86400 * 12 },
  disabled: { formats: ['m3u8', 'ts'], status: 'Disabled' },
  empty: { formats: ['m3u8', 'ts'], nothing: true },
}
const account = (name, password) => (password === 'demo' && Object.hasOwn(ACCOUNTS, name) ? ACCOUNTS[name] : null)

const base = (request) => `http://${request.headers.host ?? `${HOST}:${PORT}`}`
const encoded = (text) => Buffer.from(text).toString('base64')
const shelf = ({ id, name }) => ({ category_id: id, category_name: name, parent_id: 0 })

/** Whole lists, made once for each address the app might call this by. A hundred thousand films take a second. */
const lists = new Map()
function list(request, name, make) {
  const key = `${base(request)}:${name}`
  if (!lists.has(key)) lists.set(key, JSON.stringify(make(base(request))))
  return lists.get(key)
}

function login(name, found) {
  const now = Math.floor(Date.now() / 1000)
  return {
    user_info: {
      username: name, password: 'demo', message: '', auth: 1, status: found.status ?? 'Active',
      exp_date: String(now + (found.expires ?? 86400 * 200)), is_trial: '0', active_cons: '0', created_at: '1700000000',
      max_connections: '1', ...(found.formats ? { allowed_output_formats: found.formats } : {}),
    },
    server_info: {
      url: HOST, port: String(PORT), https_port: '', server_protocol: 'http', timezone: 'UTC', timestamp_now: now,
    },
  }
}

function panel(request, response, query) {
  const name = query.get('username') ?? ''
  const found = account(name, query.get('password'))
  // A wrong password is a success that says no, on nearly every panel there is.
  if (!found) return json(request, response, { user_info: { auth: 0 } })
  const action = query.get('action')
  if (!action) return json(request, response, login(name, found))
  if (found.nothing) return json(request, response, [])
  switch (action) {
    case 'get_live_categories': return json(request, response, catalogue.channelShelves.map(shelf))
    case 'get_vod_categories': return json(request, response, catalogue.filmShelves.map(shelf))
    case 'get_series_categories': return json(request, response, catalogue.seriesShelves.map(shelf))
    case 'get_live_streams':
      return json(request, response, list(request, action, (at) => catalogue.channelList.map((channel, index) => ({
        num: index + 1, name: channel.name, stream_type: 'live', stream_id: channel.id,
        stream_icon: `${at}/art/logo/${channel.id}.svg`, epg_channel_id: channel.id % 3 ? `mock.${channel.id}` : null,
        added: '1700000000', category_id: channel.shelf, custom_sid: '', tv_archive: 0, direct_source: '',
        tv_archive_duration: 0,
      }))))
    case 'get_vod_streams':
      return json(request, response, list(request, action, (at) => catalogue.filmList.map((film, index) => ({
        num: index + 1, name: film.name, stream_type: 'movie', stream_id: film.id,
        // One film in eleven has no picture, and one in thirteen an address that has none behind it.
        stream_icon: film.id % 11 === 0 ? '' : film.id % 13 === 0 ? `${at}/art/gone.svg` : `${at}/art/poster/film/${film.id}.svg`,
        rating: String(film.title.rating), rating_5based: film.title.rating / 2,
        ...(film.added ? { added: String(film.added) } : {}),
        category_id: film.shelf, container_extension: film.extension, custom_sid: '', direct_source: '',
      }))))
    case 'get_series':
      return json(request, response, list(request, action, (at) => catalogue.seriesList.map((series, index) => ({
        num: index + 1, name: series.name, series_id: series.id, cover: `${at}/art/poster/series/${series.id}.svg`,
        plot: plotOf(series.title), genre: series.title.genres.map(genreName).join(', '), releaseDate: dateOf(series.title),
        ...(series.added ? { last_modified: String(series.added) } : {}),
        rating: String(series.title.rating), category_id: series.shelf,
      }))))
    case 'get_vod_info': return json(request, response, filmInfo(request, filmsById.get(Number(query.get('vod_id')))))
    case 'get_series_info':
      return json(request, response, seriesInfo(request, seriesById.get(Number(query.get('series_id')))))
    case 'get_short_epg':
    case 'get_simple_data_table': return json(request, response, guide(query, action === 'get_short_epg'))
    default: return json(request, response, [])
  }
}

function filmInfo(request, film) {
  // An unknown film is an empty list and not an object, as panels written in PHP have it.
  if (!film) return { info: [], movie_data: [] }
  const at = base(request)
  const { title } = film
  const seconds = lengthOf(film)
  const files = film.id % 2 ? [] : [
    { url: `${at}/subtitles/english.srt`, language: 'en', label: 'English' },
    { url: `${at}/subtitles/arabic.srt`, language: 'ar', label: 'العربية' },
    { url: `${at}/subtitles/missing.srt`, language: 'fr', label: 'Français (missing)' },
  ]
  return {
    info: {
      name: film.name, o_name: title.title, plot: plotOf(title), movie_image: `${at}/art/poster/film/${film.id}.svg`,
      cover_big: `${at}/art/poster/film/${film.id}.svg`, backdrop_path: [`${at}/art/backdrop/film/${film.id}.svg`],
      genre: title.genres.map(genreName).join(' / '), releasedate: dateOf(title), rating: title.rating.toFixed(1),
      cast: [0, 1, 2, 3].map((place) => personOf(title.seed, place)).join(', '), director: personOf(title.seed, 7),
      duration_secs: seconds, duration: new Date(seconds * 1000).toISOString().slice(11, 19), subtitles: files,
    },
    movie_data: {
      stream_id: film.id, name: film.name, added: film.added ? String(film.added) : '', category_id: film.shelf,
      container_extension: film.extension,
    },
  }
}

const episodeId = (series, season, number) => (series.id - 50000) * 1000 + season * 100 + number + 1000000

function seriesInfo(request, series) {
  if (!series) return { seasons: [], info: [], episodes: [] }
  const at = base(request)
  const { title } = series
  const seasons = []
  const episodes = {}
  for (let season = 1; season <= series.seasons; season++) {
    seasons.push({
      season_number: season, name: `Season ${season}`, episode_count: series.episodes, overview: '',
      cover: `${at}/art/poster/series/${series.id}.svg`,
    })
    episodes[season] = Array.from({ length: series.episodes }, (_, index) => ({
      id: String(episodeId(series, season, index + 1)), episode_num: index + 1, season,
      title: index % 3 === 2 ? '' : `${title.title} - S${String(season).padStart(2, '0')}E${String(index + 1).padStart(2, '0')}`,
      container_extension: 'mp4', added: String(series.added ?? ''),
      info: { duration_secs: 45, duration: '00:00:45', movie_image: `${at}/art/still/${series.id}/${season}/${index + 1}.svg` },
    }))
  }
  return {
    seasons,
    info: {
      name: series.name, cover: `${at}/art/poster/series/${series.id}.svg`, plot: plotOf(title), releaseDate: dateOf(title),
      cast: [0, 1, 2].map((place) => personOf(title.seed, place)).join(', '), director: '', genre: title.genres.map(genreName).join(', '),
      rating: title.rating.toFixed(1), category_id: series.shelf,
    },
    episodes,
  }
}

function guide(query, short) {
  const channel = channelsById.get(Number(query.get('stream_id')))
  if (!channel) return { epg_listings: [] }
  const now = Math.floor(Date.now() / 1000)
  const all = short ? programmes(channel, now, now + 86400).slice(0, Number(query.get('limit')) || 4)
    : programmes(channel, now - 86400, now + 86400 * 2)
  const written = (seconds) => new Date(seconds * 1000).toISOString().replace('T', ' ').slice(0, 19)
  return {
    epg_listings: all.map((item) => ({
      id: item.id, epg_id: String(channel.id), title: encoded(item.title), lang: '', start: written(item.start),
      end: written(item.stop), description: encoded(item.description), channel_id: `mock.${channel.id}`,
      start_timestamp: String(item.start), stop_timestamp: String(item.stop),
    })),
  }
}

// --- The playlist --------------------------------------------------------------------------------------------

/** No account in it: a playlist's addresses are open. Every fourth channel is written in one of the odder ways. */
function playlist(request) {
  const at = base(request)
  const odd = [(id) => `/open/${id}`, (id) => `/open/play.php?file=index.m3u8&channel=${id}`, (id) => `/open/${id}.m3u8`]
  const rows = ['#EXTM3U']
  catalogue.channelList.forEach((channel, index) => {
    const group = catalogue.channelShelves.find(({ id }) => id === channel.shelf)?.name ?? ''
    const path = index % 4 === 3 && !channel.fault ? odd[(index >> 2) % odd.length](channel.id) : `/open/${channel.id}.ts`
    rows.push(
      `#EXTINF:-1 tvg-id="mock.${channel.id}" tvg-name="${channel.name}" tvg-logo="${at}/art/logo/${channel.id}.svg" group-title="${group}",${channel.name}`,
      `${at}${path}`,
    )
  })
  rows.push('#EXTINF:-1 group-title="", No group at all', `${at}/open/100.ts`, '#EXTINF:broken entry without a comma', `${at}/open/101.ts`)
  return `${rows.join('\n')}\n`
}

// --- Streams -------------------------------------------------------------------------------------------------

const refusals = new Map()

/** The part of a fault that is the same for a channel and a film. True when it has answered. */
function misbehaves(request, response, id, fault) {
  if (!fault) return false
  if (fault.status) {
    refuse(request, response, fault.status, '')
    return true
  }
  if (fault.hang) return true
  if (fault.page) {
    refuse(request, response, 200, '<!doctype html><title>Welcome</title><p>This is not a stream.</p>')
    return true
  }
  if (fault.empty) {
    send(request, response, 200, 'video/mp2t', Buffer.alloc(0))
    return true
  }
  if (fault.refusals) {
    // Let in for a minute after that: a player reads a film in many requests, and each of them is let in or none is.
    const now = Date.now()
    const before = refusals.get(id)
    const { count, since } = before && now - before.since < 60_000 ? before : { count: 0, since: now }
    refusals.set(id, { count: count + 1, since })
    if (count < fault.refusals) {
      refuse(request, response, 403, '')
      return true
    }
  }
  return false
}

const segments = new Map()
function segment(look, index) {
  const name = `live-${look}-${index}.ts`
  if (!segments.has(name)) segments.set(name, readFileSync(join(MEDIA, name)))
  return segments.get(name)
}
const lookOf = (channel) => channel.fault?.look ?? LOOKS[channel.seed % 3]

/** Each request to a live stream is a viewer that joins now, a little behind, as a panel's buffer has it. */
function liveTransport(request, response, channel) {
  const fault = channel.fault ?? {}
  response.writeHead(200, { ...OPEN_TO_ALL, 'Content-Type': 'video/mp2t', 'Cache-Control': 'no-store' })
  if (request.method === 'HEAD') return response.end()
  const look = lookOf(channel)
  const counters = new Map()
  const began = Date.now()
  const first = Math.floor((began - STARTED) / 1000 / SEGMENT_SECONDS) + SEGMENTS
  const HEAD_START = 3
  let number = first
  let bytes = Buffer.alloc(0)
  let sent = 0
  let ofSegment = 0
  const timer = setInterval(() => {
    const age = (Date.now() - began) / 1000
    if (fault.closeAfter && age > fault.closeAfter) {
      clearInterval(timer)
      return response.end()
    }
    if (fault.quietAfter && age > fault.quietAfter) return undefined
    if (response.writableLength > 4e6) return undefined
    const due = (fault.closeAfter && fault.closeAfter < HEAD_START ? 0 : HEAD_START) + age
    while (sent < due) {
      if (ofSegment >= bytes.length) {
        const turn = Math.floor(number / SEGMENTS)
        bytes = moved(segment(look, number % SEGMENTS), turn * SEGMENTS * SEGMENT_SECONDS, counters)
        ofSegment = 0
        number++
      }
      const step = 188 * Math.ceil(bytes.length / 188 / (SEGMENT_SECONDS * 10))
      response.write(bytes.subarray(ofSegment, ofSegment + step))
      ofSegment += step
      sent += 0.1
    }
    return undefined
  }, 100)
  response.on('close', () => clearInterval(timer))
  return undefined
}

const M3U8 = 'application/vnd.apple.mpegurl'

function livePlaylist(request, response, channel, at) {
  const master = channel.fault?.master && !at.searchParams.has('look')
  if (master) {
    const own = `${at.pathname}?look=`
    return send(request, response, 200, M3U8, ['#EXTM3U', '#EXT-X-VERSION:3',
      '#EXT-X-STREAM-INF:BANDWIDTH=320000,AVERAGE-BANDWIDTH=300000,RESOLUTION=320x180,FRAME-RATE=25,CODECS="avc1.4d400d,mp4a.40.2"', `${own}low`,
      '#EXT-X-STREAM-INF:BANDWIDTH=1100000,AVERAGE-BANDWIDTH=1000000,RESOLUTION=640x360,FRAME-RATE=25,CODECS="avc1.4d401e,mp4a.40.2"', `${own}card`,
      ''].join('\n'))
  }
  const look = at.searchParams.get('look') ?? lookOf(channel)
  const newest = Math.floor((Date.now() - STARTED) / 1000 / SEGMENT_SECONDS) + SEGMENTS - 1
  const rows = ['#EXTM3U', '#EXT-X-VERSION:3', `#EXT-X-TARGETDURATION:${SEGMENT_SECONDS}`, `#EXT-X-MEDIA-SEQUENCE:${newest - 5}`]
  // Written from here, so that an address is right only for somebody who knows where the playlist came from.
  for (let number = newest - 5; number <= newest; number++) rows.push(`#EXTINF:${SEGMENT_SECONDS}.000,`, `../pieces/${look}/${number}.ts`)
  return send(request, response, 200, M3U8, `${rows.join('\n')}\n`, { 'Cache-Control': 'no-store' })
}

function live(request, response, channel, extension, at) {
  if (!channel) return refuse(request, response, 404)
  const fault = channel.fault ?? {}
  if (fault.only && extension !== fault.only) return refuse(request, response, 404)
  if (misbehaves(request, response, channel.id, fault)) return undefined
  const asPlaylist = extension === 'm3u8' && !fault.swapped
  return asPlaylist ? livePlaylist(request, response, channel, at) : liveTransport(request, response, channel)
}

const FILMS = {
  dolby: ['film-dolby.mp4', 'video/mp4', 60], hevc: ['film-hevc.mp4', 'video/mp4', 60],
  matroska: ['film-matroska.mkv', 'video/x-matroska', 120], transport: ['film-transport.ts', 'video/mp2t', 120],
}
const fileOf = (film) => FILMS[film.fault?.look] ??
  (film.extension === 'mkv' ? FILMS.matroska : film.id % 2 && !film.fault?.breaksAt ? ['film-short.mp4', 'video/mp4', 150] : ['film-long.mp4', 'video/mp4', 600])
const lengthOf = (film) => (film.fault?.look === 'hls' ? 120 : fileOf(film)[2])

function movie(request, response, film) {
  if (!film) return refuse(request, response, 404)
  if (misbehaves(request, response, film.id, film.fault)) return undefined
  if (film.fault?.look === 'hls') return send(request, response, 200, M3U8, filmMaster())
  const [name, type] = fileOf(film)
  const answer = () => sendFile(request, response, name, type, film.fault?.breaksAt)
  return film.fault?.delay ? setTimeout(answer, film.fault.delay * 1000) : answer()
}

const filmMaster = () => ['#EXTM3U', '#EXT-X-VERSION:3',
  '#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="sound",NAME="English",LANGUAGE="en",DEFAULT=YES,AUTOSELECT=YES,URI="/hls/hls-english.m3u8"',
  '#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="sound",NAME="العربية",LANGUAGE="ar",AUTOSELECT=YES,URI="/hls/hls-arabic.m3u8"',
  '#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="words",NAME="English",LANGUAGE="en",AUTOSELECT=YES,URI="/hls/words-english.m3u8"',
  '#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="words",NAME="العربية",LANGUAGE="ar",AUTOSELECT=YES,URI="/hls/words-arabic.m3u8"',
  '#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,FRAME-RATE=25,CODECS="avc1.4d400d,mp4a.40.2",AUDIO="sound",SUBTITLES="words"', '/hls/hls-small.m3u8',
  '#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360,FRAME-RATE=25,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="sound",SUBTITLES="words"', '/hls/hls-video.m3u8',
  ''].join('\n')

function piece(request, response, name) {
  const words = /^words-(english|arabic)\.m3u8$/.exec(name)
  if (words) {
    return send(request, response, 200, M3U8,
      `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:120\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:120.0,\n/subtitles/${words[1]}.vtt\n#EXT-X-ENDLIST\n`)
  }
  if (!/^hls-[a-z]+(-\d+\.ts|\.m3u8)$/.test(name)) return refuse(request, response, 404)
  return sendFile(request, response, name, name.endsWith('.ts') ? 'video/mp2t' : M3U8)
}

// --- The Movie Database --------------------------------------------------------------------------------------

const popularOnly = NOT_CARRIED.map(([title, year], at) => {
  const seed = hash(title)
  return { index: 900000 + at, title, year, kind: at % 2 ? 'tv' : 'movie', seed, genres: [GENRES[seed % GENRES.length][0]], rating: 7.5, minutes: 101 }
})
const described = [...catalogue.titles.filter(({ title }) => !title.startsWith('TEST')), ...popularOnly]
const describedByIndex = new Map(described.map((title) => [title.index, title]))
const plain = (text) => text.toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim()
const byName = new Map()
for (const title of described) {
  const key = `${title.kind}:${plain(title.title)}`
  byName.set(key, [...(byName.get(key) ?? []), title])
}

function found(title) {
  const names = title.kind === 'tv'
    ? { name: title.title, original_name: title.title, first_air_date: dateOf(title) }
    : { title: title.title, original_title: title.title, release_date: dateOf(title) }
  return {
    id: title.index, ...names, overview: plotOf(title), vote_average: title.rating, vote_count: 100 + (title.seed % 9000),
    poster_path: `/poster-${title.index}.jpg`, backdrop_path: title.seed % 7 ? `/backdrop-${title.index}.jpg` : null,
    genre_ids: title.genres, original_language: isArabic(title.title) ? 'ar' : 'en', popularity: 10 + (title.seed % 900) / 10,
    adult: false,
  }
}

function details(title) {
  const people = [0, 1, 2, 3, 4, 5].map((place) => ({ name: personOf(title.seed, place), order: place }))
  const certificate = ['PG', 'PG-13', 'R', 'G'][title.seed % 4]
  return {
    ...found(title), genres: title.genres.map((id) => ({ id, name: genreName(id) })),
    credits: { cast: people, crew: [{ name: personOf(title.seed, 7), job: 'Director' }, { name: personOf(title.seed, 8), job: 'Editor' }] },
    ...(title.kind === 'tv'
      ? { created_by: [{ name: personOf(title.seed, 7) }], content_ratings: { results: [{ iso_3166_1: 'US', rating: 'TV-14' }] } }
      : { runtime: title.minutes, release_dates: { results: [{ iso_3166_1: 'US', release_dates: [{ certification: certificate }] }] } }),
  }
}

function movieDatabase(request, response, path, query) {
  const image = /^\/t\/p\/[^/]+\/(poster|backdrop)-(\d+)\.jpg$/.exec(path)
  if (image) {
    const title = describedByIndex.get(Number(image[2]))
    if (!title) return refuse(request, response, 404)
    return drawing(request, response, image[1] === 'poster' ? poster(title.title) : backdrop(title.title))
  }
  const key = query.get('api_key') ?? /^Bearer (.+)$/.exec(request.headers.authorization ?? '')?.[1]
  // A newer key is a token with two dots in it, and goes in a header.
  if (key !== 'demo' && key !== 'demo.demo.demo') {
    return json(request, response, { status_code: 7, status_message: 'Invalid API key: You must be granted a valid key.', success: false }, 401)
  }
  const page = (results) => json(request, response, { page: 1, results: results.map(found), total_pages: 1, total_results: results.length })
  const wanted = path.replace(/^\/3/, '')
  if (wanted === '/configuration') return json(request, response, { images: { base_url: `${base(request)}/tmdb/t/p/` } })
  if (/^\/genre\/(movie|tv)\/list$/.test(wanted)) return json(request, response, { genres: GENRES.map(([id, name]) => ({ id, name })) })
  const popular = /^\/(movie|tv)\/popular$/.exec(wanted)
  if (popular) {
    // The newest first, with the ones nobody carries here and there among them.
    const list = described.filter(({ kind, index }) => kind === popular[1] && index < 900000)
      .sort((a, b) => b.year - a.year || a.index - b.index).slice(0, 18)
    popularOnly.filter(({ kind }) => kind === popular[1]).forEach((title, at) => list.splice(2 + at * 5, 0, title))
    return page(list)
  }
  const search = /^\/search\/(movie|tv)$/.exec(wanted)
  if (search) {
    const query2 = plain(query.get('query') ?? '')
    const year = Number(query.get('year') ?? query.get('first_air_date_year')) || null
    const matches = query2 ? byName.get(`${search[1]}:${query2}`) ?? [] : []
    return page(matches.filter((title) => !year || title.year === year))
  }
  const one = /^\/(movie|tv)\/(\d+)$/.exec(wanted)
  const title = one && describedByIndex.get(Number(one[2]))
  if (title && title.kind === one[1]) return json(request, response, details(title))
  return json(request, response, { status_code: 34, status_message: 'The resource you requested could not be found.', success: false }, 404)
}

// --- Who asked for what --------------------------------------------------------------------------------------

function art(request, response, path) {
  const [kind, ...rest] = path.replace(/\.svg$/, '').split('/')
  const id = Number(rest[rest.length - 1])
  if (kind === 'logo' && channelsById.has(id)) return drawing(request, response, logo(channelsById.get(id).name))
  if (kind === 'still') {
    const series = seriesById.get(Number(rest[0]))
    if (series) return drawing(request, response, still(series.title.title, `S${rest[1]} E${rest[2]}`))
  }
  const owner = (rest[0] === 'film' ? filmsById : seriesById).get(id)
  if (owner && kind === 'poster') return drawing(request, response, poster(owner.title.title))
  if (owner && kind === 'backdrop') return drawing(request, response, backdrop(owner.title.title))
  return refuse(request, response, 404)
}

async function answer(request, response) {
  const at = new URL(request.url, `http://${HOST}`)
  const path = at.pathname
  if (request.method === 'OPTIONS') {
    response.writeHead(204, { ...OPEN_TO_ALL, 'Access-Control-Allow-Headers': '*, Authorization, Range', 'Access-Control-Allow-Methods': 'GET, HEAD' })
    return response.end()
  }
  if (path === '/player_api.php') {
    if (SLOW) await new Promise((done) => setTimeout(done, SLOW))
    return panel(request, response, at.searchParams)
  }
  if (path === '/playlist.m3u') return send(request, response, 200, 'audio/x-mpegurl; charset=utf-8', playlist(request))
  if (path === '/get.php') {
    return account(at.searchParams.get('username'), at.searchParams.get('password'))
      ? send(request, response, 200, 'audio/x-mpegurl; charset=utf-8', playlist(request)) : refuse(request, response, 401)
  }
  if (path.startsWith('/tmdb/')) return movieDatabase(request, response, path.slice(5), at.searchParams)
  if (path.startsWith('/art/')) return art(request, response, path.slice(5))
  const words = /^\/subtitles\/([a-z]+\.(srt|vtt))$/.exec(path)
  if (words) {
    return Object.hasOwn(subtitles, words[1])
      ? send(request, response, 200, words[2] === 'vtt' ? 'text/vtt' : 'application/x-subrip', subtitles[words[1]]())
      : refuse(request, response, 404)
  }

  const stream = /^\/(live|movie|series)\/([^/]+)\/([^/]+)\/(\d+)(?:\.(\w+))?$/.exec(path)
  const open = /^\/open\/(?:(\d+)(?:\.(\w+))?|play\.php)$/.exec(path)
  const cut = /\/pieces\/([a-z]+)\/(\d+)\.ts$/.exec(path)
  if (!stream && !open && !cut && !path.startsWith('/hls/')) return refuse(request, response, 404)
  if (!(await media)) return refuse(request, response, 503, 'No test films: ffmpeg was not found.')

  if (cut && LOOKS.includes(cut[1])) {
    const number = Number(cut[2])
    return send(request, response, 200, 'video/mp2t', moved(segment(cut[1], number % SEGMENTS), Math.floor(number / SEGMENTS) * SEGMENTS * SEGMENT_SECONDS, null))
  }
  if (path.startsWith('/hls/')) return piece(request, response, path.slice(5))
  if (open) {
    const id = Number(open[1] ?? at.searchParams.get('channel'))
    return live(request, response, channelsById.get(id), open[2] ?? (open[1] ? 'ts' : 'm3u8'), at)
  }
  const [, kind, name, password, id, extension] = stream
  if (!account(decodeURIComponent(name), decodeURIComponent(password))) return refuse(request, response, 401)
  if (kind === 'live') return live(request, response, channelsById.get(Number(id)), extension ?? 'ts', at)
  if (kind === 'movie') return movie(request, response, filmsById.get(Number(id)))
  return sendFile(request, response, 'episode.mp4', 'video/mp4')
}

const server = createServer((request, response) => {
  answer(request, response).catch((error) => {
    // The path has the account in it, made up or not, and stays out of here as it does out of the app's own log.
    log(`Went wrong: ${error.message}`)
    if (!response.headersSent) refuse(request, response, 500)
    else response.destroy()
  })
})
server.on('error', (error) => {
  log(error.code === 'EADDRINUSE' ? `Port ${PORT} is taken. Try --port=${PORT + 1}` : error.message)
  process.exit(1)
})
server.listen(PORT, HOST, () => {
  log(`The made-up provider: http://${HOST}:${PORT}  demo / demo`)
  log(`Its playlist:         http://${HOST}:${PORT}/playlist.m3u`)
  log(`Its film database:    http://${HOST}:${PORT}/tmdb/3  key: demo`)
  log(`${catalogue.channelList.length} channels, ${catalogue.filmList.length} films, ${catalogue.seriesList.length} series.`)
})
