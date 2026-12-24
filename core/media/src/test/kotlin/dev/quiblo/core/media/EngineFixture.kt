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

package dev.quiblo.core.media

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient
import org.robolectric.RuntimeEnvironment

/**
 * A [Media3PlayerController] around an engine a test can drive.
 *
 * The decisions the controller makes are plain functions with tests of their own. What is left is what
 * it does with the answers, and that is told to an engine: this one remembers whether it was asked to
 * play, and lets a test say what a real one would have reported. Nothing is decoded and nothing is
 * fetched.
 */
@OptIn(UnstableApi::class)
internal class EngineFixture(scope: CoroutineScope) {

    private val listeners = mutableListOf<Player.Listener>()

    /** What the engine has been told: play, or do not. */
    var playWhenReady = false
        private set(value) {
            if (field == value) return
            field = value
            listeners.forEach {
                it.onPlayWhenReadyChanged(value, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            }
        }

    val engine: ExoPlayer = mockk(relaxed = true) {
        every { addListener(capture(listeners)) } returns Unit
        every { trackSelectionParameters } returns TrackSelectionParameters.DEFAULT
        every { playWhenReady } answers { this@EngineFixture.playWhenReady }
        every { playWhenReady = any() } answers { this@EngineFixture.playWhenReady = firstArg() }
        every { play() } answers { this@EngineFixture.playWhenReady = true }
        every { pause() } answers { this@EngineFixture.playWhenReady = false }
    }

    val controller: Media3PlayerController

    init {
        mockkConstructor(ExoPlayer.Builder::class)
        every { anyConstructed<ExoPlayer.Builder>().build() } returns engine
        controller = Media3PlayerController(RuntimeEnvironment.getApplication(), scope, OkHttpClient())
    }

    /** What a real engine says when a connection drops: the failure, and then that it has stopped. */
    fun drops() {
        val failure = PlaybackException("dropped", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        listeners.forEach { it.onPlayerError(failure) }
        reports(Player.STATE_IDLE)
    }

    fun says(line: Cue) = listeners.forEach { it.onCues(CueGroup(listOf(line), 0L)) }

    fun reports(state: Int) = listeners.forEach { it.onPlaybackStateChanged(state) }

    fun close() = unmockkConstructor(ExoPlayer.Builder::class)
}

internal fun film() = PlayableItem(id = "film", title = "A film", url = "https://example.invalid/film", isLive = false)

internal fun channel() =
    PlayableItem(id = "channel", title = "A channel", url = "https://example.invalid/channel", isLive = true)
