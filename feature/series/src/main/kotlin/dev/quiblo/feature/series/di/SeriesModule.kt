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

package dev.quiblo.feature.series.di

import dev.quiblo.feature.series.SeriesDetailViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val seriesModule: Module = module {
    viewModel { (channelId: Long) ->
        // Named rather than positional: four `get()` calls in a row are four chances to hand a
        // repository to the wrong parameter, and Koin resolves by type at runtime rather than
        // failing to compile.
        SeriesDetailViewModel(
            channelId = channelId,
            channelRepository = get(),
            metadataRepository = get(),
            historyRepository = get(),
            preferences = get(),
            opinions = get(),
            versions = get(),
            watched = get(),
        )
    }
}
