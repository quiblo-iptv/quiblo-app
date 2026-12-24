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

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.SurfaceView
import android.view.View
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import dev.quiblo.core.model.BufferMode
import dev.quiblo.core.model.MaxBitrateCap
import dev.quiblo.core.model.PlayerSettings
import dev.quiblo.core.model.SubtitleFile
import dev.quiblo.core.model.SubtitleStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong

/**
 * The Media3 implementation of [PlayerController].
 *
 * This is the only class in the project that knows ExoPlayer exists.
 *
 * Media3 marks its buffering and load-error tuning APIs as unstable. Opting in is
 * deliberate: the defaults let a dead stream hang well past the AC-PLAY-05 budget, and
 * that is exactly the behaviour this class exists to control. The opt-in is confined to
 * this one file, which is the whole point of the [PlayerController] boundary.
 *
 * @param scope drives position polling and the retry backoff; cancelled by [release].
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Suppress("TooManyFunctions") // Each one is a [PlayerController] method it must implement.
class Media3PlayerController(
    context: Context,
    private val scope: CoroutineScope,
    okHttpClient: OkHttpClient,
) : PlayerController {

    private val appContext = context.applicationContext

    /**
     * OkHttp for network reads, wrapped so local files still resolve.
     *
     * Media3 defaults to `DefaultHttpDataSource`, which is `HttpURLConnection` and holds no
     * pool we control — every segment paid a fresh TCP and TLS handshake. The wrapper
     * matters as much as the swap: a playlist the user imported from storage is a `file://`
     * URI, and an HTTP-only factory would simply fail to open it.
     */
    private val dataSourceFactory: DataSource.Factory = DefaultDataSource.Factory(
        appContext,
        OkHttpDataSource.Factory(okHttpClient).setUserAgent(STREAM_USER_AGENT),
    ).setTransferListener(NetworkByteCounter())

    /**
     * Media bytes received from the network for the current item (`FEAT-035`).
     *
     * Written on the engine's loader threads, read on the main thread when a failure is
     * reported. Zero at the moment of failure is the difference between "the server never sent
     * anything" and "it sent something Quiblo could not play" — the two point at different
     * parties, and nothing else in the engine's report separates them.
     */
    private val bytesReceived = AtomicLong(0L)

    /**
     * When the last of [bytesReceived] arrived, in uptime (`BUG-062`).
     *
     * What tells a film the server is still sending from one it has stopped sending: the first is
     * waited for past the initial budget, the second is loaded again.
     */
    private val lastByteAtMillis = AtomicLong(0L)

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var retryJob: Job? = null
    private var progressJob: Job? = null
    private var watchdogJob: Job? = null
    private var frameWatchJob: Job? = null

    /**
     * Whether this item has ever reached a playable state.
     *
     * Separates the two requirements that would otherwise fight each other: AC-PLAY-05
     * caps the *initial* load at 15 seconds, while AC-PLAY-06 wants three backed-off
     * retries when an already-playing stream drops. A URL that never worked is not the
     * same situation as a stream that died.
     */
    private var hasEverBeenReady = false

    /**
     * When the current item was handed to the engine.
     *
     * Uptime rather than wall clock, so a clock correction mid-load cannot produce a
     * negative or absurd duration.
     */
    private var prepareStartedAtMillis = 0L

    /**
     * The last failure the engine reported for this item, kept through a retry.
     *
     * A retry clears the visible error so the screen can say "reconnecting". If the watchdog
     * then runs out of time mid-retry, what it reports should be what actually went wrong —
     * a provider refusing us — and not a generic timeout that hides it.
     */
    private var lastFailure: PlaybackError? = null

    /** The engine's report behind [lastFailure], for [FailureDetails]. */
    private var lastEngineFailure: EngineFailure? = null
    private var lastEngineCode: String? = null

    /**
     * The error the last failed subtitle load ended with (`BUG-079`).
     *
     * A failure the player reports does not say which file it was about, and it carries this very
     * object when it was about a subtitle. Written on the engine's playback thread.
     */
    @Volatile
    private var subtitleLoadError: IOException? = null

    /**
     * Rejoins of the live edge since this item last played (`BUG-036`).
     *
     * Not counted as retries — falling behind a live window is not the stream failing — but
     * bounded, so a server whose window is broken cannot keep the player rejoining forever.
     */
    private var liveEdgeRejoins = 0

    /**
     * When this channel last began to play, in uptime, and how many times running it has ended soon after
     * (`BUG-104`). See [reconnectEndedChannel].
     */
    private var playingSinceMillis = 0L
    private var quickEnds = 0

    /** Whether this item has already been tried again as HLS (`BUG-044`). Once is enough. */
    private var triedAsHls = false

    /**
     * A film or episode starting from the middle, still waiting to be moved onto a keyframe
     * (`BUG-065`, [seekLandingFor]).
     *
     * A start position is applied before the engine knows where the keyframes are, so the engine
     * cannot snap it the way it snaps a seek. The snap is made instead the moment it can be: when
     * the item's tracks are first known, which is before anything has been shown and while the
     * keyframe it lands on is still in the buffer — so it costs no request and nothing is seen.
     */
    private var snapStartToKeyframe = false

    /** Fresh loads the watchdog has made after a stall, for this item (`BUG-062`). */
    private var stallReloads = 0

    /** Fresh loads the frame watch has made after sustained stutter, for this item (`BUG-063`). */
    private var stutterReloads = 0

    /** Items this engine has been handed, the current one included (`BUG-064`, for the overlay). */
    private var engineItems = 0

    private var settings = PlayerSettings()

    /**
     * What the live engine was built with.
     *
     * Tracked separately from [settings] and from the current item because both the
     * `LoadControl` and the load-error policy are fixed when the engine is constructed, so
     * the two legitimately disagree between a change and the next [prepare].
     *
     * Starts as live because that is what the app opens on; the first VOD item rebuilds.
     */
    private var builtWith = EngineProfile(settings.bufferMode, isLive = true)

    /** Kept so the surface can be rebound after the engine is rebuilt. */
    private var attachedSurface: SurfaceView? = null

    /** The view cues are drawn into, once something has asked for one. */
    private var subtitleView: SubtitleView? = null

    /**
     * The last cues the engine produced.
     *
     * Held so that a view built mid-line shows that line rather than waiting for the next one.
     * They go with the engine that produced them: a released one does not say that its line has
     * ended, and it stood over whatever was played next (`BUG-132`).
     */
    private var latestCues: List<Cue> = emptyList()

    private var subtitleStyle = SubtitleStyle()

    /**
     * Whether the software decoder may play the codecs a television box can only play in hardware
     * (`BUG-063`).
     *
     * Read by [videoDecoderSelector] on the engine's playback thread, whenever it picks a decoder.
     */
    @Volatile
    private var softwareVideoAllowed = false

    /** Times the hardware decoder has been tried again after it would not start, for this item. */
    private var hardwareDecoderRetries = 0

    /** The engine's own decoder list, less what [decodersFor] leaves out. */
    private val videoDecoderSelector = MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
        decodersFor(
            mimeType = mimeType,
            decoders = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecure, requiresTunneling),
            softwareAllowed = softwareVideoAllowed,
            isSoftwareOnly = { it.softwareOnly },
        )
    }

    /** Reads the engine for the playback info overlay (`FEAT-040`). Listens from the first engine on. */
    private val diagnosticsSampler = DiagnosticsSampler(appContext)
    private val _diagnostics = MutableStateFlow<PlaybackDiagnostics?>(null)
    override val diagnostics: StateFlow<PlaybackDiagnostics?> = _diagnostics.asStateFlow()
    private var diagnosticsJob: Job? = null

    private var player: ExoPlayer = buildPlayer(builtWith)

    private fun buildPlayer(profile: EngineProfile): ExoPlayer = ExoPlayer.Builder(
        appContext,
        // A failing hardware decoder is the single most common way playback dies on cheap
        // TV boxes: a corrupt header, a stream the vendor's codec mis-handles, and the
        // frame goes green or audio plays over a black screen. Fallback lets the engine
        // try the next decoder that claims the format — in practice the platform software
        // one — instead of surfacing an error the user can do nothing about. Except for the
        // codecs only hardware can keep up with, where the software one is held back until the
        // hardware one has been given a second chance (`BUG-063`, [decodersFor]).
        DefaultRenderersFactory(appContext)
            .setMediaCodecSelector(videoDecoderSelector)
            .setEnableDecoderFallback(true),
    )
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(appContext)
                .setDataSourceFactory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(loadErrorPolicy(profile.isLive)),
        )
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    profile.bufferMode.minBufferMillis,
                    profile.bufferMode.maxBufferMillis,
                    profile.bufferMode.bufferForPlaybackMillis,
                    profile.bufferMode.bufferForReplayMillis,
                )
                // Honour the durations above even when the byte thresholds disagree. A
                // high-bitrate remux hits the size ceiling long before the time target,
                // and the user picked a time.
                .setPrioritizeTimeOverSizeThresholds(true)
                .build(),
        )
        // Headphones pulled out, or a Bluetooth pair switched off: pause, and not carry on out loud
        // (`BUG-111`). Every player on the platform does, and the engine only does when it is told.
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            // handleAudioFocus = true is what satisfies AC-PLAY-08: an incoming call or
            // another app taking focus pauses us, and we resume when it is handed back.
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                HANDLE_AUDIO_FOCUS,
            )
            addListener(PlayerListener())
            addAnalyticsListener(diagnosticsSampler)
            setVideoFrameMetadataListener(diagnosticsSampler)
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .applyBitrateCap(settings.maxBitrate)
                .build()
        }

    override fun applySettings(settings: PlayerSettings) {
        this.settings = settings

        // Takes effect on the next adaptive selection, so mid-stream and without a rebuild.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .applyBitrateCap(settings.maxBitrate)
            .build()
    }

    /**
     * How hard the engine tries before it hands us a load error.
     *
     * These are opposite problems and they were being given one answer.
     *
     * **Live** keeps the fail-fast count. AC-PLAY-05 caps a dead stream at 15 seconds, and
     * the engine's default ladder stacked under our own retry logic blew that budget.
     *
     * **VOD** gets the engine's default ladder back. A film or an episode is one long read
     * from one host, and a transient hiccup partway through is normal. Failing after a
     * single attempt handed the error to [scheduleRetry], which restarts the whole media
     * source — reopening the connection and rebuffering — for something the engine would
     * have absorbed by retrying the same byte range. Because `STATE_READY` resets the
     * attempt counter, that loop never escalated to an error and never stopped: it just
     * stalled for a second or two, every few seconds, forever. That is the stutter.
     *
     * It is also the one place told *which* file a load was for, so a subtitle's is noted on the
     * way past. See [subtitleLoadError].
     */
    private fun loadErrorPolicy(isLive: Boolean): LoadErrorHandlingPolicy {
        val policy =
            if (isLive) DefaultLoadErrorHandlingPolicy(LIVE_ENGINE_LOAD_RETRIES) else DefaultLoadErrorHandlingPolicy()
        return object : LoadErrorHandlingPolicy by policy {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                if (loadErrorInfo.isForSubtitle()) subtitleLoadError = loadErrorInfo.exception
                return policy.getRetryDelayMsFor(loadErrorInfo)
            }
        }
    }

    /** Whether the load was for a subtitle: a track of its own in the stream, or a file beside it. */
    private fun LoadErrorHandlingPolicy.LoadErrorInfo.isForSubtitle(): Boolean =
        mediaLoadData.trackType == C.TRACK_TYPE_TEXT ||
            _state.value.item?.subtitles.orEmpty().any { it.uri == loadEventInfo.dataSpec.uri.toString() }

    /**
     * Swaps in an engine built for [wanted].
     *
     * Only called from [prepare], where a rebuild is invisible: playback is about to
     * restart anyway. Doing it while something is playing would black the screen out.
     */
    private fun rebuildIfNeeded(wanted: EngineProfile) {
        if (wanted == builtWith) return

        progressJob?.cancel()
        frameWatchJob?.cancel()
        player.release()
        showCues(emptyList())
        player = buildPlayer(wanted)
        builtWith = wanted
        engineItems = 0
        diagnosticsSampler.reset()
        attachedSurface?.let(player::setVideoSurfaceView)
    }

    override fun discardEngine() {
        retryJob?.cancel()
        watchdogJob?.cancel()
        progressJob?.cancel()
        frameWatchJob?.cancel()
        player.release()
        showCues(emptyList())
        // Built now rather than on the next prepare, so nothing here is ever left holding a
        // released engine. An idle one has no decoder and no connection: it costs nothing.
        player = buildPlayer(builtWith)
        engineItems = 0
        attachedSurface?.let(player::setVideoSurfaceView)
        diagnosticsSampler.reset()
        _state.value = PlaybackState()
    }

    override fun prepare(item: PlayableItem) {
        retryJob?.cancel()
        hasEverBeenReady = false
        quickEnds = 0
        playingSinceMillis = 0L
        lastFailure = null
        triedAsHls = false
        stallReloads = 0
        stutterReloads = 0
        softwareVideoAllowed = false
        hardwareDecoderRetries = 0
        liveEdgeRejoins = 0
        lastEngineFailure = null
        lastEngineCode = null
        bytesReceived.set(0L)
        lastByteAtMillis.set(0L)
        prepareStartedAtMillis = SystemClock.uptimeMillis()
        rebuildIfNeeded(EngineProfile(settings.bufferMode, item.isLive))
        engineItems++
        val previous = _state.value.item
        _state.value = PlaybackState(status = PlaybackStatus.BUFFERING, item = item, wantsToPlay = true)
        startWatchdog()

        // Close the old live connection before opening the new one (`BUG-037`). Replacing the item
        // alone lets the two overlap for a moment, and a panel that allows one connection sees the
        // second arrive while the first is still open — and refuses it.
        if (previous?.isLive == true) player.stop()
        if (item.subtitles.any { it.selectOnStart }) showSubtitlesOnStart()
        player.setMediaItem(item.toMediaItem())
        snapStartToKeyframe = !item.isLive && item.startPositionMillis > 0L
        // Exact again for live, in case this engine last played a film and was left on keyframes.
        if (item.isLive) player.setSeekParameters(SeekLanding.EXACT.toSeekParameters())
        if (snapStartToKeyframe) {
            player.seekTo(item.startPositionMillis)
        }
        player.prepare()
        player.playWhenReady = true
        startProgressUpdates()
        startFrameWatch()
    }

    override fun play() {
        // An engine that has reached the end has nothing to play and does nothing when asked, so the
        // button was dead on a film that had finished (`BUG-104`).
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun stop() {
        retryJob?.cancel()
        watchdogJob?.cancel()
        frameWatchJob?.cancel()
        player.stop()
        // Said here, because the engine's own word for it is not listened to while something is being
        // waited for. See [PlayerListener.onPlaybackStateChanged].
        if (_state.value.status != PlaybackStatus.ERROR) {
            _state.value = _state.value.copy(status = PlaybackStatus.IDLE)
        }
    }

    override fun seekTo(positionMillis: Long) {
        if (_state.value.isSeekable) {
            snapStartToKeyframe = false
            val isLive = _state.value.item?.isLive == true
            player.setSeekParameters(seekLandingFor(player.currentPosition, positionMillis, isLive).toSeekParameters())
            player.seekTo(positionMillis)
            // Said at once rather than at the next half-second's look at the engine (`BUG-102`). A skip
            // is worked out from the position this reports, so three quick presses started from the
            // same place and moved the film by one.
            val end = _state.value.durationMillis.takeIf { it > 0L } ?: Long.MAX_VALUE
            _state.value = _state.value.copy(positionMillis = positionMillis.coerceIn(0L, end))
        }
    }

    override fun retry() {
        retryJob?.cancel()
        hasEverBeenReady = false
        quickEnds = 0
        lastFailure = null
        triedAsHls = false
        stallReloads = 0
        stutterReloads = 0
        softwareVideoAllowed = false
        hardwareDecoderRetries = 0
        liveEdgeRejoins = 0
        lastEngineFailure = null
        lastEngineCode = null
        bytesReceived.set(0L)
        lastByteAtMillis.set(0L)
        // A manual retry is a fresh attempt with a fresh budget, so the automatic retries it
        // may earn are measured from now rather than from when the item was first opened.
        prepareStartedAtMillis = SystemClock.uptimeMillis()
        startWatchdog()
        _state.value = _state.value.copy(
            status = PlaybackStatus.BUFFERING,
            error = null,
            retryAttempt = 0,
            failure = null,
        )
        // Asked for by a viewer, or by a screen coming back into view: either way, play.
        player.playWhenReady = true
        restart()
    }

    /**
     * Prepares the current item again, at the live edge when it is live (`BUG-036`).
     *
     * **It does not start it (`BUG-101`).** Whether the item plays is the viewer's, and the engine keeps
     * it through a stop and a prepare. This used to say *play* as well, so a film paused by hand, or
     * by leaving the app, began again by itself when its connection dropped and was mended, with
     * nobody in front of it to stop it.
     *
     * A live stream restarted where it stopped asks the server for a moment its playlist no longer
     * holds: the engine fails with `BEHIND_LIVE_WINDOW`, and every retry repeated the same request
     * and failed the same way, three times, before an error. A live channel has nowhere to resume
     * *to* but now.
     */
    private fun restart() {
        playingSinceMillis = 0L
        if (_state.value.item?.isLive == true) {
            player.seekToDefaultPosition()
        } else {
            // A reload starts from where the film was, which is the middle — the case `BUG-065`
            // is about. Without this, a stutter reload put the film straight back into stutter.
            snapStartToKeyframe = player.currentPosition > 0L
        }
        player.prepare()
    }

    override fun selectAudioTrack(trackId: String?) = selectTrack(C.TRACK_TYPE_AUDIO, trackId)

    override fun selectTextTrack(trackId: String?) = selectTrack(C.TRACK_TYPE_TEXT, trackId)

    override fun attachSurface(surfaceView: SurfaceView) {
        attachedSurface = surfaceView
        player.setVideoSurfaceView(surfaceView)
    }

    override fun detachSurface() {
        attachedSurface = null
        player.clearVideoSurface()
    }

    /**
     * The view cues are drawn into.
     *
     * Built once and kept, because it holds the current cue: rebuilding it on a recomposition
     * would blank the line a viewer is reading. It is re-registered on every engine rebuild —
     * [rebuildIfNeeded] releases the player the listener was attached to — which is why the
     * listener is added in [buildPlayer] and not here.
     */
    override fun subtitleOutput(context: Context): View =
        subtitleView ?: SubtitleView(context).also {
            it.setStyle(captionStyle)
            it.setFractionalTextSize(fractionalTextSize)
            it.setCues(latestCues)
            subtitleView = it
        }

    private fun showCues(cues: List<Cue>) {
        latestCues = cues
        subtitleView?.setCues(cues)
    }

    /**
     * Starts from the system's own caption style and overrides it only when asked.
     *
     * `setUserDefaultStyle` and `setUserDefaultTextSize` read what the person set in Android's
     * accessibility settings. Someone who enlarged captions there has already answered this, and
     * quietly ignoring that is the kind of decision an app should not make on their behalf.
     */
    override fun applySubtitleStyle(style: SubtitleStyle) {
        subtitleStyle = style
        subtitleView?.let { view ->
            if (style.matchSystem) {
                view.setUserDefaultStyle()
                view.setUserDefaultTextSize()
            } else {
                view.setStyle(captionStyle)
                view.setFractionalTextSize(fractionalTextSize)
            }
        }
    }

    private val captionStyle: CaptionStyleCompat
        get() = subtitleStyle.let { style ->
            CaptionStyleCompat(
                style.textColor.argb,
                // The alpha is the viewer's, the hue is the viewer's, and they are set
                // separately because "black box" and "how solid" are two questions people
                // answer differently.
                style.background.argb.withAlpha(style.backgroundOpacity.alpha),
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                null,
            )
        }

    private val fractionalTextSize: Float get() = subtitleStyle.textSize.fractionOfHeight

    private fun Int.withAlpha(alpha: Int): Int = (this and RGB_MASK) or (alpha shl ALPHA_SHIFT)

    override fun release() {
        subtitleView = null
        retryJob?.cancel()
        progressJob?.cancel()
        watchdogJob?.cancel()
        frameWatchJob?.cancel()
        diagnosticsJob?.cancel()
        player.release()
        _state.value = PlaybackState()
        _diagnostics.value = null
    }

    override fun setDiagnosticsEnabled(enabled: Boolean) {
        diagnosticsJob?.cancel()
        diagnosticsSampler.recordingFrames = enabled
        if (!enabled) {
            _diagnostics.value = null
            return
        }
        diagnosticsJob = scope.launch {
            while (true) {
                _diagnostics.value = diagnosticsSampler.sample(player, controllerFacts())
                delay(DIAGNOSTICS_INTERVAL_MILLIS)
            }
        }
    }

    /** What the overlay needs that only this class knows. */
    private fun controllerFacts(): ControllerFacts {
        val current = _state.value
        return ControllerFacts(
            isLive = current.item?.isLive == true,
            bytesReceived = bytesReceived.get(),
            lastByteAtMillis = lastByteAtMillis.get(),
            softwareAllowed = softwareVideoAllowed,
            recovery = RecoveryDiagnostics(
                retries = current.retryAttempt,
                rebuffers = current.rebufferCount,
                loadTimeMillis = current.loadTimeMillis,
                stallReloads = stallReloads,
                stutterReloads = stutterReloads,
                hardwareDecoderRetries = hardwareDecoderRetries,
                liveEdgeRejoins = liveEdgeRejoins,
            ),
            // The setting's own name, for a screenshot read by whoever fixes the bug; it is not
            // the label the settings screen shows.
            bufferMode = builtWith.bufferMode.name,
            maxVideoBitrate = settings.maxBitrate.bitsPerSecond,
            lastEngineError = lastEngineCode,
            engineItems = engineItems,
        )
    }

    private fun selectTrack(trackType: @C.TrackType Int, trackId: String?) {
        val parameters = player.trackSelectionParameters.buildUpon()
        if (trackId == null) {
            // Null means "off", which only makes sense for subtitles.
            parameters.clearOverridesOfType(trackType)
            parameters.setTrackTypeDisabled(trackType, trackType == C.TRACK_TYPE_TEXT)
        } else {
            val group = player.currentTracks.groups
                .filter { it.type == trackType }
                .firstOrNull { groupId(it) == trackId }

            if (group != null) {
                parameters.setTrackTypeDisabled(trackType, false)
                parameters.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            }
        }
        player.trackSelectionParameters = parameters.build()
    }

    /**
     * Lets the engine pick the subtitle flagged to show (`BUG-045`).
     *
     * A choice of "off", or of another track, outlives a prepare in the selection parameters, and
     * would keep the default flag from doing anything.
     */
    private fun showSubtitlesOnStart() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    /**
     * The stream, plus any sidecar subtitles (INC-F10).
     *
     * `DefaultMediaSourceFactory` merges each configuration in as its own text track, so
     * everything downstream — [selectTextTrack], the track list, the menu — is the code that
     * already existed. Nothing is flagged default or forced — a file the viewer attached is one
     * they still have to switch on, which is the same rule the container's own tracks follow —
     * except a provider subtitle they have just chosen ([SubtitleFile.selectOnStart], `BUG-045`).
     */
    private fun PlayableItem.toMediaItem(mimeOverride: String? = null): MediaItem = MediaItem.Builder()
        .setUri(url)
        // What the item says, or what its URL says anywhere in it (`BUG-044`); null lets the engine
        // decide from the path, as it always did.
        .setMimeType(mimeOverride ?: mimeType ?: hlsMimeTypeFor(url))
        .setSubtitleConfigurations(subtitles.map { it.toSubtitleConfiguration() })
        .build()

    private fun SubtitleFile.toSubtitleConfiguration(): MediaItem.SubtitleConfiguration =
        MediaItem.SubtitleConfiguration.Builder(Uri.parse(uri))
            .setMimeType(mimeType)
            .setLanguage(language)
            .setLabel(label)
            .setSelectionFlags(if (selectOnStart) C.SELECTION_FLAG_DEFAULT else 0)
            .build()

    private fun groupId(group: Tracks.Group): String =
        "${group.type}:${group.mediaTrackGroup.id}:${group.getTrackFormat(0).language ?: "und"}"

    /**
     * Fails the initial load if nothing becomes playable in time.
     *
     * AC-PLAY-05 requires a clear error within 15 seconds and forbids hanging
     * indefinitely. Relying on the engine to report that is not enough: a server that
     * accepts the connection and then stalls produces no error at all.
     *
     * A film or an episode that has sent data is neither dead nor unreachable, and is given
     * longer — see [afterLoadTimeout].
     */
    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var wait = INITIAL_LOAD_TIMEOUT_MILLIS
            while (true) {
                delay(wait)
                if (hasEverBeenReady) return@launch

                val now = SystemClock.uptimeMillis()
                val step = afterLoadTimeout(
                    isLive = _state.value.item?.isLive == true,
                    bytesReceived = bytesReceived.get(),
                    millisSinceLastByte = now - lastByteAtMillis.get(),
                    elapsedMillis = now - prepareStartedAtMillis,
                    reloadsSoFar = stallReloads,
                )
                wait = when (step) {
                    is LoadTimeoutStep.WaitMore -> step.delayMillis

                    LoadTimeoutStep.Reload -> {
                        reloadAfterStall()
                        INITIAL_LOAD_TIMEOUT_MILLIS
                    }

                    LoadTimeoutStep.GiveUp -> {
                        failOnTimeout()
                        return@launch
                    }
                }
            }
        }
    }

    /**
     * Closes a load the server stopped answering and starts it again, where it was (`BUG-062`).
     *
     * Stopped first, so the panel sees the hanging connection close before the new one arrives —
     * on an account allowed one screen, the old one is the screen.
     */
    private fun reloadAfterStall() {
        retryJob?.cancel()
        stallReloads++
        player.stop()
        _state.value = _state.value.copy(
            status = PlaybackStatus.BUFFERING,
            retryAttempt = _state.value.retryAttempt + 1,
            error = null,
            failure = null,
        )
        restart()
    }

    /**
     * Reports the timeout, and closes the load behind it (`BUG-062`).
     *
     * The engine used to be left loading under the error. Its connection held the account's screen
     * while the diagnosis asked the panel about it, and *Try again* did nothing at all: `prepare()`
     * is ignored by an engine that is not idle, so the hanging load simply carried on.
     */
    private fun failOnTimeout() {
        retryJob?.cancel()
        player.stop()
        _state.value = _state.value.copy(
            status = PlaybackStatus.ERROR,
            error = _state.value.error ?: lastFailure ?: PlaybackError.TIMEOUT,
            failure = failureDetails(),
        )
    }

    private fun startProgressUpdates() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                if (player.isPlaying || player.playbackState == Player.STATE_READY) {
                    _state.value = _state.value.copy(
                        positionMillis = player.currentPosition.coerceAtLeast(0L),
                        bufferedPositionMillis = player.bufferedPosition.coerceAtLeast(0L),
                    )
                }
                delay(PROGRESS_INTERVAL_MILLIS)
            }
        }
    }

    /**
     * Reloads a film or an episode that keeps dropping frames, where it is (`BUG-063`).
     *
     * Reported after skipping forward or back on some films: the picture carried on at a fraction
     * of its rate until the viewer gave up. Nothing in the engine reports this — the film is
     * playing, and no error is ever raised — so the decoder's own counts are compared every
     * [STUTTER_WINDOW_MILLIS] and [reloadsForStutter] decides.
     *
     * Only while playing: a pause, a buffer or a seek starts the count again, so the frames thrown
     * away around a seek are never held against it. Live channels are left alone; reloading one
     * means a new connection to the panel, and that is a different trade.
     */
    private fun startFrameWatch() {
        frameWatchJob?.cancel()
        frameWatchJob = scope.launch {
            var counters: DecoderCounters? = null
            var rendered = 0L
            var dropped = 0L
            var stutteringWindows = 0
            while (true) {
                delay(STUTTER_WINDOW_MILLIS)
                val current = player.videoDecoderCounters?.takeIf {
                    player.isPlaying && _state.value.item?.isLive == false
                }
                current?.ensureUpdated()

                // A new decoder brings new counts; its first window is only where they start.
                val comparable = current != null && current === counters
                val renderedNow = current?.renderedOutputBufferCount?.toLong() ?: 0L
                val droppedNow = current?.droppedBufferCount?.toLong() ?: 0L
                stutteringWindows = when {
                    !comparable -> 0
                    isStuttering(renderedNow - rendered, droppedNow - dropped) -> stutteringWindows + 1
                    else -> 0
                }
                counters = current
                rendered = renderedNow
                dropped = droppedNow

                if (reloadsForStutter(stutteringWindows, stutterReloads)) {
                    stutteringWindows = 0
                    counters = null
                    reloadAfterStutter()
                }
            }
        }
    }

    /**
     * Closes the decoder and the connection and opens both again, at the same moment of the film.
     *
     * Not a retry: nothing failed, and the viewer is not told *Reconnecting*. It is the same
     * stop-then-prepare as [reloadAfterStall], because a prepare on an engine that is not idle is
     * ignored.
     */
    private fun reloadAfterStutter() {
        stutterReloads++
        // The stutter is most likely the software decoder; give the hardware one another chance.
        softwareVideoAllowed = false
        hardwareDecoderRetries = 0
        player.stop()
        _state.value = _state.value.copy(status = PlaybackStatus.BUFFERING)
        restart()
    }

    /**
     * Reconnects after a failure, or reports it.
     *
     * AC-PLAY-06 requires at least three automatic attempts with backoff before the user
     * is shown an error. Streams that die for a few seconds are the norm on live IPTV, and
     * surfacing an error immediately would make the app feel broken when it is not. Which
     * failures are tried again, and when, is [nextStep] — a plain function, tested as one.
     */
    private fun scheduleRetry(error: PlaybackError) {
        lastFailure = error
        val step = nextStep(
            error = error,
            hasEverBeenReady = hasEverBeenReady,
            retriesSoFar = _state.value.retryAttempt,
            elapsedMillis = SystemClock.uptimeMillis() - prepareStartedAtMillis,
        )

        when (step) {
            NextStep.GiveUp -> {
                watchdogJob?.cancel()
                _state.value = _state.value.copy(
                    status = PlaybackStatus.ERROR,
                    error = error,
                    failure = failureDetails(),
                )
            }

            is NextStep.RetryAfter -> {
                _state.value = _state.value.copy(
                    status = PlaybackStatus.BUFFERING,
                    retryAttempt = step.attempt,
                    error = null,
                    failure = null,
                )

                retryJob?.cancel()
                retryJob = scope.launch {
                    delay(step.delayMillis)
                    restart()
                }
            }
        }
    }

    /**
     * A channel does not end (`BUG-104`).
     *
     * What ends is the connection: a server that restarts, or that closes a stream after so many minutes,
     * closes it politely, and the engine reports the end of the media and no error. Nothing here
     * listened for that, so the picture stood still, with no word and no reconnection, until the
     * viewer changed the channel. It is the same loss as a dropped one and is mended the same way.
     *
     * **Bounded by how long it played.** Playing at all resets the count of retries, so a server that
     * sends two seconds and closes would be asked for a new stream every few seconds for as long as
     * the television is on. Ends that come one soon after another are counted as attempts instead,
     * and the last one is reported.
     */
    private fun reconnectEndedChannel() {
        val playedMillis = SystemClock.uptimeMillis() - playingSinceMillis
        if (playedMillis >= STEADY_PLAY_MILLIS) quickEnds = 0
        player.stop()
        _state.value = _state.value.copy(retryAttempt = quickEnds)
        quickEnds++
        scheduleRetry(PlaybackError.NETWORK)
    }

    /**
     * Prepares the current item again as HLS, when the failure suggests it was one (`BUG-044`).
     *
     * Inside the same watchdog budget as everything else on the initial load: the watchdog is not
     * restarted, so a stream that is neither still fails within AC-PLAY-05's fifteen seconds.
     */
    private fun tryAsHls(failure: EngineFailure): Boolean {
        val item = _state.value.item ?: return false
        val declared = item.mimeType ?: hlsMimeTypeFor(item.url)
        if (!retriesAsHls(failure.errorCode, declared, item.url, triedAsHls)) return false

        triedAsHls = true
        val start = if (item.isLive) C.TIME_UNSET else item.startPositionMillis
        snapStartToKeyframe = !item.isLive && item.startPositionMillis > 0L
        player.setMediaItem(item.toMediaItem(mimeOverride = HLS_MIME_TYPE), start)
        player.prepare()
        return true
    }

    /**
     * Switches subtitles off and carries on, when the engine failed with one showing (`BUG-045`).
     *
     * A sidecar subtitle is loaded only once its track is selected, and its failure surfaces as a
     * fatal error for the whole item — so a subtitle that would not load stopped the film, and a
     * retry, with the same track still selected, stopped it again. Provider subtitles are fetched
     * before they reach the engine now; this is the net under whatever still gets through. Once
     * per item: a stream that fails again without subtitles is failing for its own reasons. What
     * counts as a subtitle's failure is [dropsSubtitles]' to say.
     */
    private fun dropSubtitles(failure: EngineFailure): Boolean {
        val current = _state.value
        val showing = current.textTracks.any { it.isSelected }
        if (!dropsSubtitles(failure, showing, alreadyDropped = current.subtitleDropped)) return false

        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        _state.value = current.copy(subtitleDropped = true)
        if (current.item?.isLive == true) player.seekToDefaultPosition()
        player.prepare()
        return true
    }

    /** The evidence behind the error being reported now. */
    private fun failureDetails(): FailureDetails = FailureDetails(
        httpStatus = lastEngineFailure?.httpStatus,
        engineCode = lastEngineCode,
        hostUnreachable = lastEngineFailure?.hostUnreachable == true,
        bytesReceived = bytesReceived.get(),
        hadPlayed = hasEverBeenReady,
        retries = _state.value.retryAttempt,
    )

    /** Counts what arrives over the network, and nothing read from a local file. */
    private inner class NetworkByteCounter : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit

        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit

        override fun onBytesTransferred(
            source: DataSource,
            dataSpec: DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int,
        ) {
            if (!isNetwork) return
            bytesReceived.addAndGet(bytesTransferred.toLong())
            lastByteAtMillis.set(SystemClock.uptimeMillis())
        }

        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    }

    inner class PlayerListener : Player.Listener {

        /**
         * The cues for this instant, pushed straight at the view (INC-F10).
         *
         * Without this nothing draws subtitles at all. The engine decodes the text track and
         * reports it here, and a player built on a bare `SurfaceView` — which this one is,
         * deliberately, to keep Media3's views out of the feature modules — has nowhere for it
         * to land. Selecting a subtitle track and seeing nothing was the whole symptom.
         */
        override fun onCues(cueGroup: CueGroup) {
            showCues(cueGroup.cues)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val current = _state.value
            if (playbackState == Player.STATE_ENDED && current.item?.isLive == true) {
                reconnectEndedChannel()
                return
            }
            _state.value = when (playbackState) {
                // Buffering after the first frame is a stall the user sees. Counted so the
                // acceptance sweep can measure smoothness instead of arguing about it.
                Player.STATE_BUFFERING -> current.copy(
                    status = PlaybackStatus.BUFFERING,
                    rebufferCount = current.rebufferCount + if (hasEverBeenReady) 1 else 0,
                )

                Player.STATE_READY -> {
                    val firstReady = !hasEverBeenReady
                    hasEverBeenReady = true
                    if (playingSinceMillis == 0L) playingSinceMillis = SystemClock.uptimeMillis()
                    liveEdgeRejoins = 0
                    watchdogJob?.cancel()
                    current.copy(
                        loadTimeMillis = if (firstReady) {
                            SystemClock.uptimeMillis() - prepareStartedAtMillis
                        } else {
                            current.loadTimeMillis
                        },
                        status = if (player.playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                        // A live stream reports no duration, which tells the UI to hide the
                        // seek bar rather than render an unusable one (AC-PLAY-02).
                        durationMillis = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
                        isSeekable = player.isCurrentMediaItemSeekable && current.item?.isLive != true,
                        error = null,
                        retryAttempt = 0,
                    )
                }

                Player.STATE_ENDED -> current.copy(status = PlaybackStatus.ENDED)

                // ExoPlayer drops to STATE_IDLE immediately after reporting an error.
                // Letting that through would overwrite the error we just recorded and
                // leave the user staring at a blank frame with no message at all. The same goes
                // for a retry that is waiting its turn: this arrives after it was announced, and
                // took *Reconnecting* off the screen for as long as the wait lasted (`BUG-108`).
                else -> if (current.status in KEPT_WHEN_THE_ENGINE_STOPS) {
                    current
                } else {
                    current.copy(status = PlaybackStatus.IDLE)
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _state.value = _state.value.copy(wantsToPlay = playWhenReady)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val current = _state.value
            if (current.status == PlaybackStatus.PLAYING || current.status == PlaybackStatus.PAUSED) {
                _state.value = current.copy(
                    status = if (isPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                )
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            _state.value = _state.value.copy(
                audioTracks = tracks.toOptions(C.TRACK_TYPE_AUDIO),
                textTracks = tracks.toOptions(C.TRACK_TYPE_TEXT),
            )

            // The first moment the keyframes are known. See [snapStartToKeyframe].
            if (snapStartToKeyframe && !tracks.isEmpty) {
                snapStartToKeyframe = false
                val position = player.currentPosition
                player.setSeekParameters(seekLandingFor(null, position, isLive = false).toSeekParameters())
                player.seekTo(position)
            }
        }

        override fun onRenderedFirstFrame() {
            // The moment the surface stops showing the previous stream. Until this fires the
            // UI holds a shutter over it (#013).
            _state.value = _state.value.copy(hasRenderedFirstFrame = true)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            // The bare SurfaceView the UI hands us has no aspect handling of its own, so
            // the frame size has to reach the UI for it to fit the video to the screen.
            _state.value = _state.value.copy(
                videoWidth = videoSize.width,
                videoHeight = videoSize.height,
                videoFrameRate = player.videoFormat?.frameRate?.takeIf { it > 0f },
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            val failure = error.toEngineFailure().copy(
                receivedData = bytesReceived.get() > 0L,
                fromSubtitle = error.isCausedBy(subtitleLoadError),
            )
            if (recoversInPlace(failure)) return
            lastEngineFailure = failure
            lastEngineCode = error.errorCodeName
            scheduleRetry(classify(failure))
        }
    }

    /**
     * Mends a failure without counting it as one, when its cause is known and fixable on the spot:
     * a live channel fallen behind (`BUG-036`), a subtitle that would not load (`BUG-045`), an HLS
     * playlist read as a file (`BUG-044`), a hardware decoder that would not start (`BUG-063`). Each
     * is bounded, so none can loop.
     */
    private fun recoversInPlace(failure: EngineFailure): Boolean {
        if (rejoinsLiveEdge(failure, liveEdgeRejoins)) {
            liveEdgeRejoins++
            player.seekToDefaultPosition()
            player.prepare()
            return true
        }
        return recoverDecoder(failure) || dropSubtitles(failure) || tryAsHls(failure)
    }

    /**
     * Starts the video decoder again when the hardware one would not start (`BUG-063`).
     *
     * Once more on hardware after a moment, which is usually all a decoder still held by the
     * instance before it needs; then with the software one let in, as the fallback always did.
     * Neither is a retry the viewer is told about: nothing is wrong with the stream.
     */
    private fun recoverDecoder(failure: EngineFailure): Boolean {
        val step = afterDecoderInitFailure(failure.errorCode, softwareVideoAllowed, hardwareDecoderRetries)
        when (step) {
            DecoderInitStep.NotMine -> return false

            is DecoderInitStep.RetryHardware -> {
                hardwareDecoderRetries++
                _state.value = _state.value.copy(status = PlaybackStatus.BUFFERING)
                retryJob?.cancel()
                retryJob = scope.launch {
                    delay(step.delayMillis)
                    restart()
                }
            }

            DecoderInitStep.AllowSoftware -> {
                softwareVideoAllowed = true
                restart()
            }
        }
        return true
    }

    /**
     * Constrains adaptive selection to renditions at or below the cap.
     *
     * [MaxBitrateCap.UNLIMITED] clears the constraint rather than setting a huge number, so
     * the engine's own logic is left alone rather than merely bounded very high.
     */
    private fun TrackSelectionParameters.Builder.applyBitrateCap(
        cap: MaxBitrateCap,
    ): TrackSelectionParameters.Builder =
        setMaxVideoBitrate(cap.bitsPerSecond ?: Int.MAX_VALUE)

    private fun Tracks.toOptions(trackType: @C.TrackType Int): List<TrackOption> =
        groups.filter { it.type == trackType && it.length > 0 }
            .map { group ->
                val format = group.getTrackFormat(0)
                TrackOption(
                    id = groupId(group),
                    label = format.label ?: format.language ?: "Track",
                    language = format.language,
                    isSelected = group.isSelected,
                )
            }

    private companion object {
        /**
         * Live only: let the engine attempt a load once. Reconnection strategy is ours to
         * decide there, and stacking its ladder under ours blew the AC-PLAY-05 budget.
         * VOD deliberately keeps the engine default — see [loadErrorPolicy].
         */
        const val LIVE_ENGINE_LOAD_RETRIES = 1

        /** Where the alpha byte sits in an ARGB colour, and what is left when it is dropped. */
        const val ALPHA_SHIFT = 24
        const val RGB_MASK = 0x00FFFFFF

        /**
         * Sent on stream requests, matching what the API client already sends. Some panels
         * gate on a recognised player agent, and answering as two different clients on the
         * same account invites exactly the attention we do not want. Carries no device
         * identifier.
         */
        const val STREAM_USER_AGENT = "IPTVSmartersPlayer"

        /** AC-PLAY-08: the engine pauses and resumes us as focus moves. */
        const val HANDLE_AUDIO_FOCUS = true

        const val PROGRESS_INTERVAL_MILLIS = 500L

        /** What the screen goes on saying when the engine stops underneath it. */
        val KEPT_WHEN_THE_ENGINE_STOPS = setOf(PlaybackStatus.ERROR, PlaybackStatus.BUFFERING)

        /** A channel that played this long was working, whatever ended it. */
        const val STEADY_PLAY_MILLIS = 30_000L

        /** Once a second: often enough to watch a stutter happen, rarely enough to cost nothing. */
        const val DIAGNOSTICS_INTERVAL_MILLIS = 1_000L
    }
}

/**
 * The engine settings that can only be chosen when the player is constructed.
 *
 * Grouped into one value so there is a single thing to compare against, rather than a
 * growing list of `builtWithX` fields that can drift apart.
 */
internal data class EngineProfile(
    val bufferMode: BufferMode,
    val isLive: Boolean,
)

/** The engine's name for a [SeekLanding]. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun SeekLanding.toSeekParameters(): SeekParameters = when (this) {
    SeekLanding.EXACT -> SeekParameters.EXACT
    SeekLanding.PREVIOUS_KEYFRAME -> SeekParameters.PREVIOUS_SYNC
    SeekLanding.NEXT_KEYFRAME -> SeekParameters.NEXT_SYNC
}

/**
 * Reduces an engine exception to the facts [classify] reads. No engine detail reaches the UI.
 *
 * The status is dug out of the cause chain because the engine wraps it: the exception the
 * listener receives says only "bad HTTP status", and which status is the whole question.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlaybackException.toEngineFailure(): EngineFailure {
    val causes = generateSequence<Throwable>(this) { it.cause }.take(MAX_CAUSE_DEPTH).toList()
    return EngineFailure(
        errorCode = errorCode,
        httpStatus = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.responseCode,
        hostUnreachable = causes.any {
            it is UnknownHostException || it is ConnectException || it is NoRouteToHostException
        },
    )
}
