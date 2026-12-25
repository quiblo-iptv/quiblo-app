/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * Telling what a subtitle file is, and reading it. Ported from `SubtitleFormat.kt` and `SubtitleCharset.kt`.
 */
export type SubtitleFormat = 'srt' | 'vtt' | 'ass' | 'ttml'

const FORMATS: Readonly<Record<string, SubtitleFormat>> = {
  srt: 'srt', vtt: 'vtt', webvtt: 'vtt', ass: 'ass', ssa: 'ass', ttml: 'ttml', dfxp: 'ttml',
}

export function subtitleFormatOfName(name: string): SubtitleFormat | null {
  const path = withoutQuery(name)
  return FORMATS[path.slice(path.lastIndexOf('.') + 1).toLowerCase()] ?? null
}

/** By what is in it, because a panel names every file `.srt`. */
export function sniffSubtitleFormat(head: string): SubtitleFormat | null {
  const text = head.replace(/^\ufeff/, '').trimStart()
  if (text.startsWith('WEBVTT')) return 'vtt'
  if (/\[Script Info\]/i.test(text)) return 'ass'
  if (/<tt/i.test(text)) return 'ttml'
  if (/\d{1,2}:\d{2}:\d{2},\d{1,3}\s*-->/.test(text)) return 'srt'
  if (/\d{1,2}:\d{2}[:.]\d{2}[.,]\d{1,3}\s*-->/.test(text)) return 'vtt'
  return null
}

/** The language in `film.en.srt`, or null when that part is not one. */
export function subtitleLanguageOfName(name: string): string | null {
  const path = withoutQuery(name)
  const dot = path.lastIndexOf('.')
  const part = dot < 0 ? '' : path.slice(0, dot).split(/[._-]/).pop() ?? ''
  return /^[a-z]+$/i.test(part) ? languageCodeOf(part) : null
}

/** A code of two or three letters as it is, or the code of an English name. Null for anything else. */
export function languageCodeOf(text: string): string | null {
  const wanted = text.trim().toLowerCase()
  if (!wanted) return null
  for (const [two, three, name] of languages()) {
    if (wanted === two || wanted === three) return wanted
    if (wanted === name) return two
  }
  return null
}

function withoutQuery(name: string): string {
  return name.split('?')[0]?.split('#')[0] ?? ''
}

/** What a Java machine calls ISO 639. Chromium 68 has no list of its own to ask. */
const LANGUAGES =
  'aa aar afar|ab abk abkhazian|ae ave avestan|af afr afrikaans|ak aka akan|am amh amharic|an arg aragonese|ar ara arabic|as asm assamese|av ava avaric|ay aym aymara|az aze azerbaijani|ba bak bashkir|be bel belarusian|bg bul bulgarian|bh bih bihari|bi bis bislama|bm bam bambara|bn ben bangla|bo bod tibetan|br bre breton|bs bos bosnian|ca cat catalan|ce che chechen|ch cha chamorro|co cos corsican|cr cre cree|cs ces czech|cu chu church slavic|cv chv chuvash|cy cym welsh|da dan danish|de deu german|dv div divehi|dz dzo dzongkha|ee ewe ewe|el ell greek|en eng english|eo epo esperanto|es spa spanish|et est estonian|eu eus basque|fa fas persian|ff ful fula|fi fin finnish|fj fij fijian|fo fao faroese|fr fra french|fy fry western frisian|ga gle irish|gd gla scottish gaelic|gl glg galician|gn grn guarani|gu guj gujarati|gv glv manx|ha hau hausa|he heb hebrew|hi hin hindi|ho hmo hiri motu|hr hrv croatian|ht hat haitian creole|hu hun hungarian|hy hye armenian|hz her herero|ia ina interlingua|id ind indonesian|ie ile interlingue|ig ibo igbo|ii iii sichuan yi|ik ipk inupiaq|in ind indonesian|io ido ido|is isl icelandic|it ita italian|iu iku inuktitut|iw heb hebrew|ja jpn japanese|ji yid yiddish|jv jav javanese|ka kat georgian|kg kon kongo|ki kik kikuyu|kj kua kuanyama|kk kaz kazakh|kl kal kalaallisut|km khm khmer|kn kan kannada|ko kor korean|kr kau kanuri|ks kas kashmiri|ku kur kurdish|kv kom komi|kw cor cornish|ky kir kyrgyz|la lat latin|lb ltz luxembourgish|lg lug ganda|li lim limburgish|ln lin lingala|lo lao lao|lt lit lithuanian|lu lub luba-katanga|lv lav latvian|mg mlg malagasy|mh mah marshallese|mi mri māori|mk mkd macedonian|ml mal malayalam|mn mon mongolian|mo mol moldavian|mr mar marathi|ms msa malay|mt mlt maltese|my mya burmese|na nau nauru|nb nob norwegian bokmål|nd nde north ndebele|ne nep nepali|ng ndo ndonga|nl nld dutch|nn nno norwegian nynorsk|no nor norwegian|nr nbl south ndebele|nv nav navajo|ny nya nyanja|oc oci occitan|oj oji ojibwa|om orm oromo|or ori odia|os oss ossetic|pa pan punjabi|pi pli pali|pl pol polish|ps pus pashto|pt por portuguese|qu que quechua|rm roh romansh|rn run rundi|ro ron romanian|ru rus russian|rw kin kinyarwanda|sa san sanskrit|sc srd sardinian|sd snd sindhi|se sme northern sami|sg sag sango|si sin sinhala|sk slk slovak|sl slv slovenian|sm smo samoan|sn sna shona|so som somali|sq sqi albanian|sr srp serbian|ss ssw swati|st sot southern sotho|su sun sundanese|sv swe swedish|sw swa swahili|ta tam tamil|te tel telugu|tg tgk tajik|th tha thai|ti tir tigrinya|tk tuk turkmen|tl tgl tagalog|tn tsn tswana|to ton tongan|tr tur turkish|ts tso tsonga|tt tat tatar|tw twi twi|ty tah tahitian|ug uig uyghur|uk ukr ukrainian|ur urd urdu|uz uzb uzbek|ve ven venda|vi vie vietnamese|vo vol volapük|wa wln walloon|wo wol wolof|xh xho xhosa|yi yid yiddish|yo yor yoruba|za zha zhuang|zh zho chinese|zu zul zulu'

let table: readonly (readonly [string, string, string])[] | null = null

function languages() {
  table ??= LANGUAGES.split('|').map((row) => [row.slice(0, 2), row.slice(3, 6), row.slice(7)] as const)
  return table
}

/**
 * The text of a subtitle file in whatever encoding it was saved.
 *
 * Nothing in the file says which one, so each candidate is scored by how often it yields the commonest letters of
 * its own language. The first wins a tie.
 */
export function decodeSubtitle(bytes: Uint8Array): string {
  return new TextDecoder(subtitleCharset(bytes)).decode(bytes).replace(/^\ufeff/, '')
}

const CANDIDATES: readonly (readonly [string, string])[] = [
  ['windows-1252', 'éèàêôçüöäñáíóúâëïûùãõå'],
  ['windows-1256', 'الموينهربتدع'],
  ['windows-1251', 'оеаинтсрвл'],
  ['windows-1255', 'יוהמלארנתשב'],
  ['windows-1254', 'ışğüöçâîû'],
]

const SAMPLE_BYTES = 64 * 1024

export function subtitleCharset(bytes: Uint8Array): string {
  if (bytes[0] === 0xff && bytes[1] === 0xfe) return 'utf-16le'
  if (bytes[0] === 0xfe && bytes[1] === 0xff) return 'utf-16be'
  try {
    new TextDecoder('utf-8', { fatal: true }).decode(bytes)
    return 'utf-8'
  } catch {
    const sample = bytes.subarray(0, SAMPLE_BYTES)
    let best = CANDIDATES[0]?.[0] ?? 'utf-8'
    let bestScore = -Infinity
    for (const [charset, frequent] of CANDIDATES) {
      const score = scored(sample, new TextDecoder(charset).decode(sample), frequent)
      if (score > bestScore) [best, bestScore] = [charset, score]
    }
    return best
  }
}

function scored(sample: Uint8Array, decoded: string, frequent: string): number {
  let score = 0
  for (let i = 0; i < sample.length; i++) {
    if ((sample[i] ?? 0) < 0x80) continue
    const character = decoded.charAt(i)
    if (frequent.includes(character)) score += 2
    else if (!/\p{L}/u.test(character)) score -= 1
  }
  return score
}
