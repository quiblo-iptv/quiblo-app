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
package dev.quiblo.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow

/**
 * The last answer to each of a few questions that take a slow device seconds to ask again.
 *
 * A screen that is left stops listening, and one that is come back to used to start from nothing: a television
 * read, sorted and mapped a whole catalogue for a tab it had drawn ten seconds earlier. The answer it had is
 * given at once instead, and the question is still asked, so what changed meanwhile arrives on its own.
 *
 * In memory and not for long: [limit] answers, and the one unused the longest goes first.
 */
internal class LastAnswers<K : Any, T : Any>(private val limit: Int) {

    private val held = object : LinkedHashMap<K, T>(limit, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, T>?): Boolean = size > limit
    }

    /** [asked], led by what it said the last time anybody listened. */
    fun before(key: K, asked: Flow<T>): Flow<T> = flow {
        synchronized(held) { held[key] }?.let { emit(it) }
        asked.collect { answer ->
            synchronized(held) { held[key] = answer }
            emit(answer)
        }
    }.distinctUntilChanged()

    private companion object {
        const val LOAD_FACTOR = 0.75f
    }
}
