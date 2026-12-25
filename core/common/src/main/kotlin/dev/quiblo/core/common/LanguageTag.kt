/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.quiblo.core.common

/**
 * This title without the language or country its provider put in front of it: `|AR|`, `EN -`, `FR:`.
 *
 * Only a known one, because any two or three capitals used to do (`BUG-081`), and `BAD BOYS` and
 * `THE BOYS` were both `BOYS`: one film to the merge, and one poster between them. Between pipes any
 * code is a tag, since nothing else is written there.
 */
fun String.withoutLanguageTag(): String = replace(PIPED_TAG, "").replace(LANGUAGE_TAG, "")

/** Whether this word, in capitals, is one of the languages or countries providers write. */
fun String.isLanguageTag(): Boolean = this in ALL_TAGS

private const val TAGS =
    "AR|EN|FR|DE|ES|PT|NL|TR|PL|RU|UA|RO|BG|HU|CZ|SK|SI|HR|RS|BA|MK|GR|CY|SE|DK|FI|IE|UK|GB|CA|AU|NZ|ZA|" +
        "PK|BD|LK|IR|IL|KU|AF|AZ|GE|KZ|CN|HK|TW|JP|KR|TH|VN|PH|ID|SG|BR|MX|CO|CL|PE|VE|EC|UY|PY|CH|LU|MT|EE|" +
        "LV|LT|MD|SA|AE|QA|KW|BH|OM|YE|JO|LB|SY|IQ|EG|DZ|TN|LY|SD|NG|GH|KE|ET|" +
        "ARA|ENG|FRA|FRE|GER|DEU|SPA|ESP|ITA|POR|TUR|POL|RUS|UKR|ROM|HUN|CZE|GRE|SWE|NOR|DUT|NED|HIN|URD|FAS|" +
        "KUR|HEB|CHN|JPN|JAP|KOR|THA|VIE|IND|PAK|USA|UAE|KSA|EGY|LAT|ALB|SRB|CRO|BRA|MEX|AUS"

/**
 * The tags that are also words, and open titles: `IT FOLLOWS`, `NO ESCAPE`, `MY SPY`.
 *
 * One of these is a tag only in front of a title that is not in capitals itself: nobody writes
 * `IT Follows` for the film.
 */
private const val TAGS_THAT_ARE_WORDS = "IT|NO|IN|IS|MY|BE|HE|US|AM|AT|DO|SO|TO|AL|MA|PS"

private val ALL_TAGS = "$TAGS|$TAGS_THAT_ARE_WORDS".split('|').toSet()

private val PIPED_TAG = Regex("""^\s*\|?\s*[A-Z]{2,3}\s*\|\s*""")

/** What parts a tag from its title. A hyphen only between spaces: `EN-ROUTE` is one word. */
private const val PARTING = """(?:\s*:\s*|\s+[-–—]\s+|\s+)"""

private val LANGUAGE_TAG = Regex("""^\s*(?:(?:$TAGS)$PARTING(?=\S)|(?:$TAGS_THAT_ARE_WORDS)$PARTING(?=\S*[a-z]))""")
