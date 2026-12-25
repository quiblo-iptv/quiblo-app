/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * The made-up provider's shelves. Every title here was invented for it (AC-LEGAL-04).
 *
 * The same switches give the same catalogue each time, so a test and a screenshot can name a title.
 */
const FILMS = [
  ['The Lantern Keeper of Osk', 2021], ['Salt Harbour Road', 2019], ['Nine Quiet Rivers', 2023],
  ['A Clock for Maribel', 2016], ['The Paper Aviator', 2024], ['Beneath the Tin Orchard', 2011],
  ['Copper Moon Diner', 2008], ['The Last Ferry to Ulm Island', 2022], ['Velvet Static', 2020],
  ['Oranges for the General', 1998], ['The Glass Cartographer', 2025], ['Hollow Pine Summer', 2014],
  ['Forty Doors North', 2017], ['The Beekeeper Next Door But One', 2018], ['Midnight at Pump Nine', 2003],
  ['Small Gods of the Motorway', 2026], ['The Umbrella Thieves of Tarn', 2015], ['Kitchen of Echoes', 2012],
  ['An Almanac of Rain', 2010], ['Driftwood Parliament', 2024], ['The Unreliable Compass', 2025],
  ['Low Tide Lullaby', 2006], ['Seven Spoons', 1987], ['The Weather Forger', 2026],
]
const ARABIC_FILMS = [
  ['حارس فنار الملح', 2022], ['مقهى آخر الليل البعيد', 2019], ['سبع نوافذ على البحر', 2024],
  ['بائع الساعات القديمة', 2015], ['طريق الزيتون الطويل', 2025], ['مدينة بلا مرايا', 2020],
  ['رسائل ساعي البريد التائه', 2011], ['قطار الضباب الأخير', 2023],
]
const SERIES = [
  ['The Harbour Clerks', 2021], ['Tallow Street', 2018], ['Signals from Brack Moor', 2024],
  ['The Understudy Detectives', 2020], ['Greenhouse Nine', 2025], ['Marrow & Finch', 2016],
  ['Department of Lost Umbrellas', 2023], ['The Slow Train Mysteries', 2013], ['Quarry Lane', 2009],
  ['Orbit of the Pelican', 2026], ['The Night Bakers', 2022], ['Cold Ink', 2019],
]
const ARABIC_SERIES = [
  ['حكايات حارة النعناع', 2022], ['محققو منتصف الشتاء', 2024], ['بيت العم مرجان', 2017], ['أبناء المطبعة', 2025],
]
const CHANNELS = [
  'Osk One', 'Osk Two', 'Harbour News', 'Tarn Sport 1', 'Tarn Sport 2', 'Lantern Kids', 'Brack Moor Weather',
  'Pelican Music', 'Ulm Island Local', 'Velvet Cinema', 'Copper Classics', 'Orchard Garden', 'Compass Travel',
  'Almanac History', 'Tin Drum Comedy', 'Motorway Radio TV', 'Nine Rivers Nature', 'Spoon Kitchen',
]
const ARABIC_CHANNELS = ['قناة الفنار', 'أخبار المرفأ', 'رياضة التلال', 'أطفال النعناع', 'سينما الضباب', 'وثائقي النهر']

const FIRST = [
  'Amber', 'Ashen', 'Borrowed', 'Brass', 'Broken', 'Careful', 'Cedar', 'Cinder', 'Clockwork', 'Cobalt', 'Crooked',
  'Dusty', 'Echoing', 'Electric', 'Ember', 'Faded', 'Feathered', 'Folded', 'Forgotten', 'Frosted', 'Gilded', 'Granite',
  'Hidden', 'Hollow', 'Honeyed', 'Idle', 'Inland', 'Ivory', 'Juniper', 'Kindly', 'Lacquered', 'Lesser', 'Lonely',
  'Marble', 'Midwinter', 'Mossy', 'Narrow', 'Northern', 'Orphaned', 'Painted', 'Patient', 'Pewter', 'Quilted',
  'Restless', 'Ruined', 'Saffron', 'Secondhand', 'Silver', 'Sleepless', 'Smoky', 'Tangled', 'Threadbare', 'Unfinished',
  'Velvet', 'Wandering', 'Waxen', 'Whispering', 'Woollen', 'Yellow', 'Zinc',
]
const SECOND = [
  'Accordion', 'Alphabet', 'Anchor', 'Archive', 'Attic', 'Balcony', 'Barometer', 'Bicycle', 'Boathouse', 'Bridge',
  'Button', 'Canal', 'Carousel', 'Cathedral', 'Chandelier', 'Chimney', 'Corridor', 'Courtyard', 'Dictionary',
  'Dovecote', 'Elevator', 'Envelope', 'Fountain', 'Garden', 'Gramophone', 'Greenhouse', 'Harvest', 'Kettle',
  'Labyrinth', 'Ladder', 'Lighthouse', 'Locksmith', 'Magnolia', 'Mailbox', 'Meridian', 'Mirror', 'Museum', 'Notebook',
  'Observatory', 'Orchard', 'Parachute', 'Pavilion', 'Pendulum', 'Piano', 'Quarry', 'Railway', 'Reservoir', 'Scaffold',
  'Semaphore', 'Staircase', 'Suitcase', 'Telescope', 'Theatre', 'Typewriter', 'Umbrella', 'Viaduct', 'Violin',
  'Waterwheel', 'Windmill', 'Workshop',
]
const PLACES = [
  'Osk', 'Tarn', 'Ulm Island', 'Brack Moor', 'Pelham Reach', 'Low Quay', 'Sorrel Hill', 'Vennet', 'Old Karst',
  'Marrow Bay', 'Dunmere', 'Pump Nine', 'Isk', 'Halden Row', 'Cape Lorne', 'Firth End', 'Two Bridges', 'Nettle Town',
]

const QUALITIES = ['4K', 'FHD', 'HD', '1080p', '720p', 'SD', 'HEVC', '']
const FILM_SHELVES = ['EN | New Releases', 'EN | Drama', 'EN | Comedy', 'EN | Thriller', 'EN | Family', 'AR | أفلام عربية',
  'AR | مدبلج', 'FR | Cinéma', '4K UHD', 'Documentaries']
const SERIES_SHELVES = ['EN | Series', 'EN | Crime Series', 'AR | مسلسلات', 'FR | Séries']
const CHANNEL_SHELVES = ['UK | General', 'UK | Sport', 'AR | عام', 'AR | رياضة', 'Kids', 'Music', '24/7']
export const FAULTS = 'Tests and faults'

export const GENRES = [
  [18, 'Drama'], [35, 'Comedy'], [53, 'Thriller'], [10751, 'Family'], [99, 'Documentary'], [80, 'Crime'],
  [12, 'Adventure'], [9648, 'Mystery'], [36, 'History'], [10402, 'Music'],
]

/** Live channels that misbehave, each in one way a real one does. `core/media/PlaybackDecisions.kt` has the list. */
const FAULTY_CHANNELS = [
  ['TEST Answers 404', { status: 404 }],
  ['TEST Never answers', { hang: true }],
  ['TEST Refuses twice, then plays', { refusals: 2 }],
  ['TEST Always refuses (458)', { status: 458 }],
  ['TEST Closes after ten seconds', { closeAfter: 10 }],
  ['TEST Closes at once', { closeAfter: 1 }],
  ['TEST Goes quiet after ten seconds', { quietAfter: 10 }],
  ['TEST Answers with nothing', { empty: true }],
  ['TEST Answers with a web page', { page: true }],
  ['TEST Only as HLS', { only: 'm3u8' }],
  ['TEST Only as TS', { only: 'ts' }],
  ['TEST TS at the HLS address', { swapped: true }],
  ['TEST Dolby sound', { look: 'dolby' }],
  ['TEST Two qualities', { master: true }],
]
const FAULTY_FILMS = [
  ['TEST Answers 404', { status: 404 }, 'mp4'],
  ['TEST Never answers', { hang: true }, 'mp4'],
  ['TEST Slow to start', { delay: 6 }, 'mp4'],
  ['TEST Refuses twice, then plays', { refusals: 2 }, 'mp4'],
  ['TEST Dolby sound', { look: 'dolby' }, 'mp4'],
  ['TEST HEVC picture', { look: 'hevc' }, 'mp4'],
  ['TEST Two languages in a Matroska', { look: 'matroska' }, 'mkv'],
  ['TEST Transport stream', { look: 'transport' }, 'ts'],
  ['TEST HLS with languages and subtitles', { look: 'hls' }, 'm3u8'],
  ['TEST Breaks off half way', { breaksAt: 0.5 }, 'mp4'],
]

export function hash(text) {
  let value = 2166136261
  for (let at = 0; at < text.length; at++) value = Math.imul(value ^ text.charCodeAt(at), 16777619)
  return value >>> 0
}

/** Title number [index] of as many as anybody asks for. Coprime steps, so that neighbours look nothing alike. */
function inventedTitle(index) {
  const pairs = FIRST.length * SECOND.length
  const pair = (index * 1637) % pairs
  const first = FIRST[pair % FIRST.length]
  const second = SECOND[Math.floor(pair / FIRST.length)]
  const round = Math.floor(index / pairs)
  if (round === 0) return `The ${first} ${second}`
  const place = PLACES[(round - 1) % PLACES.length]
  const volume = Math.floor((round - 1) / PLACES.length)
  return volume === 0 ? `${first} ${second} of ${place}` : `${first} ${second} of ${place} ${volume + 1}`
}

/** A film as providers write it: a language in front, a year and a quality behind, or none of them. */
function dressed(title, year, seed, arabic) {
  const quality = QUALITIES[seed % QUALITIES.length]
  const language = arabic ? 'AR' : ['EN', 'EN', 'FR', 'DE', 'AR'][seed % 5]
  switch (seed % 6) {
    case 0: return `${title} (${year})`
    case 1: return `${language} | ${title} (${year}) ${quality}`.trim()
    case 2: return `${language} - ${title} ${quality}`.trim()
    case 3: return `|${language}| ${title} ${year}`
    case 4: return title
    default: return `${title} [${quality || 'MULTI'}] ${year}`
  }
}

function describe(title, year, kind, index) {
  const seed = hash(`${kind}:${title}:${year}`)
  return {
    index, title, year, kind, seed,
    genres: [GENRES[seed % GENRES.length][0], GENRES[(seed >>> 5) % GENRES.length][0]]
      .filter((id, at, all) => all.indexOf(id) === at),
    rating: 4 + (seed % 55) / 10,
    minutes: 78 + (seed % 70),
  }
}

export function buildCatalogue({ films, series, channels, now }) {
  const nowSeconds = Math.floor(now / 1000)
  const titles = new Map()
  const known = (title, year, kind) => {
    const key = `${kind}:${title}:${year}`
    if (!titles.has(key)) titles.set(key, describe(title, year, kind, titles.size + 1))
    return titles.get(key)
  }

  const filmShelves = FILM_SHELVES.map((name, at) => ({ id: String(at + 1), name }))
  filmShelves.push({ id: '90', name: FAULTS })
  const filmList = []
  const addFilm = (name, title, shelf, extension, added, fault) => {
    const id = 10000 + filmList.length
    filmList.push({ id, name, title, shelf, extension, added, fault: fault ?? null })
  }
  for (const [name, fault, extension] of FAULTY_FILMS) {
    addFilm(name, known(name, 2026, 'movie'), '90', extension, nowSeconds - 86400 * 400, fault)
  }
  const wanted = Math.max(films, filmList.length)
  const written = [...FILMS.map(([title, year]) => [title, year, false]), ...ARABIC_FILMS.map(([t, y]) => [t, y, true])]
  for (let at = 0; filmList.length < wanted; at++) {
    const [title, year, arabic] = written[at] ?? [inventedTitle(at - written.length), 1980 + ((at * 7) % 47), false]
    const about = known(title, year, 'movie')
    // One title in four comes several times over, as providers list each quality and language by itself.
    const copies = at < written.length ? (at % 3) + 1 : about.seed % 4 === 0 ? 2 + (about.seed >>> 4) % 3 : 1
    for (let copy = 0; copy < copies && filmList.length < wanted; copy++) {
      const seed = about.seed + copy * 7
      const shelf = arabic ? String(6 + (copy % 2)) : String((seed % FILM_SHELVES.length) + 1)
      // Two in three carry a date. The first few are of this week, so "recently added" has something in it.
      const age = at < 12 ? at * 3600 * 9 : 86400 * (3 + (seed % 900))
      const added = seed % 3 === 0 && at >= 12 ? null : nowSeconds - age
      addFilm(dressed(title, year, seed, arabic), about, shelf, seed % 9 === 0 ? 'mkv' : 'mp4', added)
    }
  }

  const seriesShelves = SERIES_SHELVES.map((name, at) => ({ id: String(at + 1), name }))
  const seriesList = []
  const writtenSeries = [...SERIES.map(([t, y]) => [t, y, false]), ...ARABIC_SERIES.map(([t, y]) => [t, y, true])]
  for (let at = 0; seriesList.length < series; at++) {
    const [title, year, arabic] = writtenSeries[at] ??
      [`${inventedTitle(at * 3 + 11)} Stories`, 1990 + ((at * 5) % 37), false]
    const about = known(title, year, 'tv')
    seriesList.push({
      id: 50000 + seriesList.length,
      name: arabic ? (at % 2 ? `مسلسل ${title}` : `AR | ${title} ${year}`) : dressed(title, year, about.seed, false),
      title: about,
      shelf: arabic ? '3' : String([1, 2, 4][about.seed % 3]),
      added: about.seed % 4 === 0 ? null : nowSeconds - 86400 * (about.seed % 500),
      seasons: 1 + (about.seed % 4),
      episodes: 4 + (about.seed % 7),
    })
  }

  const channelShelves = CHANNEL_SHELVES.map((name, at) => ({ id: String(at + 1), name }))
  channelShelves.push({ id: '90', name: FAULTS })
  const channelList = []
  const addChannel = (name, shelf, fault) =>
    channelList.push({ id: 100 + channelList.length, name, shelf, fault: fault ?? null, seed: hash(name) })
  const wantedChannels = Math.max(channels, FAULTY_CHANNELS.length)
  for (let at = 0; channelList.length < wantedChannels - FAULTY_CHANNELS.length; at++) {
    const arabic = at % 4 === 3
    const names = arabic ? ARABIC_CHANNELS : CHANNELS
    const turn = Math.floor(at / 4)
    const base = arabic ? names[turn % names.length] : names[(at - turn) % names.length]
    const round = Math.floor((arabic ? turn : at - turn) / names.length)
    const quality = ['HD', 'FHD', '', 'SD', '4K'][round % 5]
    const shelf = arabic ? String(3 + (at % 2)) : String([1, 2, 5, 6, 7][hash(base) % 5])
    const tag = arabic ? 'AR' : 'UK'
    const extra = round >= 5 ? ` ${Math.floor(round / 5) + 1}` : ''
    addChannel(`${tag} | ${base}${extra} ${quality}`.trim(), shelf)
  }
  for (const [name, fault] of FAULTY_CHANNELS) addChannel(name, '90', fault)

  return { filmShelves, filmList, seriesShelves, seriesList, channelShelves, channelList, titles: [...titles.values()] }
}

/** Popular on the stand-in for The Movie Database and carried by nobody, so that a row has gaps in it. */
export const NOT_CARRIED = [
  ['The Marble Submarine', 2026], ['Eleven Winters in Vennet', 2025], ['Ask the Cartwright', 2026],
  ['The Dormouse Protocol', 2025],
]

const PLOTS = [
  'When a letter arrives forty years late, the quietest person in town has to answer it.',
  'Two rivals share one boat, one map and a storm that neither of them ordered.',
  'A retired surveyor finds a street that is on no plan, and somebody is still paying its rent.',
  'The night shift discovers that the machine they mind has been keeping a diary.',
  'She came to sell the house. The house has other ideas, and most of them are about soup.',
  'Everybody in the village remembers the summer differently, and only one of them is lying.',
]
const PEOPLE = [
  'Ada Fennwick', 'Tomas Oriel', 'Leila Marrash', 'Joss Penhallow', 'Mirza Dalen', 'Nour Haddadine', 'Ivo Castellan',
  'Greta Osk', 'Sami Bellweather', 'Una Tarnov', 'Farid Olivier', 'Pia Lorne',
]
const ARABIC_PLOT = 'تصل رسالة بعد أربعين عاماً من موعدها، وعلى أهدأ من في الحي أن يجيب عنها قبل أن ينتهي الشتاء.'

export const isArabic = (text) => /[؀-ۿ]/.test(text)
export const plotOf = (title) => (isArabic(title.title) ? ARABIC_PLOT : PLOTS[title.seed % PLOTS.length])
export const personOf = (seed, at) => PEOPLE[(seed + at * 5) % PEOPLE.length]
export const genreName = (id) => GENRES.find(([known]) => known === id)?.[1] ?? 'Drama'
export const dateOf = (title) =>
  `${title.year}-${String(1 + (title.seed % 12)).padStart(2, '0')}-${String(1 + (title.seed % 28)).padStart(2, '0')}`

const PROGRAMMES = [
  'Morning on the Quay', 'The Ten O’Clock Bulletin', 'Garden Clinic', 'Match of the Tarn', 'Cooking Without a Map',
  'Quiz of the Unlikely', 'Harbour Lights', 'Old Films, New Tea', 'The Weather, Properly', 'Songs from the Boathouse',
]
const ARABIC_PROGRAMMES = ['نشرة المرفأ', 'مطبخ بلا خرائط', 'صباح الفنار', 'سهرة على النهر', 'ملعب التلال']

/** What a channel shows between two moments, in seconds. A channel whose number ends in 9 has no guide at all. */
export function programmes(channel, from, to) {
  if (channel.id % 10 === 9 || channel.fault) return []
  const names = isArabic(channel.name) ? ARABIC_PROGRAMMES : PROGRAMMES
  const length = [1800, 2700, 3600, 5400][channel.seed % 4]
  const list = []
  for (let slot = Math.floor(from / length); slot * length < to; slot++) {
    const name = names[(slot * 7 + channel.seed) % names.length]
    list.push({
      id: `${channel.id}${slot}`,
      title: name,
      description: isArabic(name) ? 'برنامج من صنع الخيال لتجربة الدليل.' : `${name}: an invented programme, to fill a guide with.`,
      start: slot * length,
      stop: (slot + 1) * length,
    })
  }
  return list
}
