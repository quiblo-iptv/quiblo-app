/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/**
 * The language or country a provider puts in front of a title: `|AR|`, `EN -`, `FR:`. Ported from `LanguageTag.kt`.
 *
 * Only a known one. When any two or three capitals did, `BAD BOYS` and `THE BOYS` were one film (BUG-081). Between
 * pipes any code is a tag, since nothing else is written there.
 */
const TAGS =
  'AR|EN|FR|DE|ES|PT|NL|TR|PL|RU|UA|RO|BG|HU|CZ|SK|SI|HR|RS|BA|MK|GR|CY|SE|DK|FI|IE|UK|GB|CA|AU|NZ|ZA|' +
  'PK|BD|LK|IR|IL|KU|AF|AZ|GE|KZ|CN|HK|TW|JP|KR|TH|VN|PH|ID|SG|BR|MX|CO|CL|PE|VE|EC|UY|PY|CH|LU|MT|EE|' +
  'LV|LT|MD|SA|AE|QA|KW|BH|OM|YE|JO|LB|SY|IQ|EG|DZ|TN|LY|SD|NG|GH|KE|ET|' +
  'ARA|ENG|FRA|FRE|GER|DEU|SPA|ESP|ITA|POR|TUR|POL|RUS|UKR|ROM|HUN|CZE|GRE|SWE|NOR|DUT|NED|HIN|URD|FAS|' +
  'KUR|HEB|CHN|JPN|JAP|KOR|THA|VIE|IND|PAK|USA|UAE|KSA|EGY|LAT|ALB|SRB|CRO|BRA|MEX|AUS'

/** Tags that also open titles: `IT FOLLOWS`, `NO ESCAPE`. A tag only when the title behind it is not in capitals itself. */
const TAGS_THAT_ARE_WORDS = 'IT|NO|IN|IS|MY|BE|HE|US|AM|AT|DO|SO|TO|AL|MA|PS'

const ALL_TAGS: ReadonlySet<string> = new Set(`${TAGS}|${TAGS_THAT_ARE_WORDS}`.split('|'))

const PIPED_TAG = /^\s*\|?\s*[A-Z]{2,3}\s*\|\s*/
const PARTING = '(?:\\s*:\\s*|\\s+[-–—]\\s+|\\s+)'
const LANGUAGE_TAG = new RegExp(
  `^\\s*(?:(?:${TAGS})${PARTING}(?=\\S)|(?:${TAGS_THAT_ARE_WORDS})${PARTING}(?=\\S*[a-z]))`,
)

export function withoutLanguageTag(text: string): string {
  return text.replace(PIPED_TAG, '').replace(LANGUAGE_TAG, '')
}

export function isLanguageTag(word: string): boolean {
  return ALL_TAGS.has(word)
}
