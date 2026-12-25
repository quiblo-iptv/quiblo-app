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

package dev.quiblo.tv.setup

import android.content.res.Resources
import android.text.TextUtils
import android.view.View
import dev.quiblo.designsystem.TMDB_API_KEY_URL
import dev.quiblo.tv.R
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * The page a phone is given, in the television's own language.
 *
 * It is one file with every word taken out of it, because a sentence in a page is as untranslatable as one in
 * code (AC-NFR-08).
 */
internal fun setupPage(resources: Resources, locale: Locale = resources.configuration.locales[0]): ByteArray {
    val isRightToLeft = TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL
    val words = WORDS.mapValues { (_, id) -> resources.getString(id).asHtml() } + mapOf(
        "language" to locale.toLanguageTag().asHtml(),
        "direction" to if (isRightToLeft) "rtl" else "ltr",
        "key_url" to TMDB_API_KEY_URL.withScheme().asHtml(),
        "words" to Json.encodeToString(SCRIPT_WORDS.mapValues { (_, id) -> resources.getString(id) }).asJson(),
    )
    val page = resources.openRawResource(R.raw.tv_setup_page).use { it.readBytes().toString(Charsets.UTF_8) }
    // A name nobody filled in is a mistake in this file and not in the page, so it fails the first test to look.
    return PLACEHOLDER.replace(page) { words.getValue(it.groupValues[1]) }.toByteArray()
}

/** Every brace escaped: Android's own expressions refuse a bare closing one, where the JDK's take it. */
private val PLACEHOLDER = Regex("""\{\{(\w+)\}\}""")

/** What the page says from the moment it opens. */
private val WORDS = mapOf(
    "title" to R.string.tv_setup_page_title,
    "intro" to R.string.tv_setup_page_intro,
    "source_title" to R.string.tv_setup_page_source_title,
    "source_hint" to R.string.tv_sources_form_hint,
    "name" to R.string.tv_sources_name,
    "url" to R.string.tv_sources_url,
    "username" to R.string.tv_sources_username,
    "password" to R.string.tv_sources_password,
    "show_password" to R.string.tv_setup_page_show_password,
    "key_title" to R.string.tv_setup_page_key_title,
    "key_hint" to R.string.tv_setup_page_key_hint,
    "key_link" to R.string.tv_setup_page_key_link,
    "key" to R.string.tv_setup_page_key,
    "save" to R.string.tv_setup_page_save,
)

/** What it says later, by itself. */
private val SCRIPT_WORDS = mapOf(
    "sending" to R.string.tv_setup_page_sending,
    "saved" to R.string.tv_setup_page_saved,
    "incomplete" to R.string.tv_setup_page_incomplete,
    "expired" to R.string.tv_setup_page_expired,
    "unreachable" to R.string.tv_setup_page_unreachable,
)

private fun String.withScheme(): String = if ("://" in this) this else "https://$this"

private fun String.asHtml(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Safe inside a script element, where the only thing that can end it early is a `<`. */
private fun String.asJson(): String = replace("<", "\\u003c")
