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

package dev.quiblo.feature.player

import android.content.ClipData
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.data.diagnostics.Diagnosis
import dev.quiblo.core.media.PlaybackState
import dev.quiblo.core.media.PlaybackStatus
import dev.quiblo.core.model.AspectRatioMode
import dev.quiblo.core.model.SeekInterval
import dev.quiblo.core.model.WatchOrigin
import dev.quiblo.core.model.videoScale
import dev.quiblo.designsystem.AmbientColours
import dev.quiblo.designsystem.LeftToRight
import dev.quiblo.designsystem.PLAYER_AMBIENT_CROSSFADE_MILLIS
import dev.quiblo.designsystem.PLAYER_AMBIENT_SAMPLE_MILLIS
import dev.quiblo.designsystem.ambientBackdrop
import dev.quiblo.designsystem.sampleSurfaceAmbient
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private const val CONTROLS_TIMEOUT_MILLIS = 3_000L

/** Long enough to read a sentence, short enough not to sit over the film. */
private const val SUBTITLE_NOTICE_MILLIS = 4_000L
private val SUBTITLE_NOTICE_BOTTOM_PADDING = 96.dp

/** Below the top bar, so the playback info overlay never sits under the back button. */
private val INFO_TOP_PADDING = 64.dp

/** Below the top bar when its buttons have a line of their own (see [TopBar]). */
private val INFO_TOP_PADDING_TWO_LINES = 112.dp

/** How far the top bar keeps from the side the floating lock is parked on. */
private val LOCK_CLEARANCE = 56.dp

/** The top bar's inset on the side without the lock. */
private val BAR_EDGE = 8.dp

/** Back and up to five buttons, at the 48dp every one of them is. */
private val BACK_AND_ACTIONS_WIDTH = 288.dp

/** The least room a title is given beside the buttons: about a dozen characters. */
private val TITLE_MIN_WIDTH = 160.dp

/**
 * The narrowest bar that keeps the title beside its buttons: a portrait phone is narrower
 * every time, and a landscape one never is.
 */
private val TITLE_BESIDE_ACTIONS_WIDTH = BACK_AND_ACTIONS_WIDTH + TITLE_MIN_WIDTH

/**
 * Full-screen playback.
 *
 * The video draws into a plain [SurfaceView] handed to the controller, which is what
 * keeps every Media3 type on the other side of the `:core:media` boundary
 * (docs/FREEZE.md §4.4).
 */
@Composable
fun PlayerScreen(
    channelId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    streamUrl: String? = null,
    title: String? = null,
    startPositionMillis: Long? = null,
    /** Which episode this is, for the history entry. Null for anything that is not one. */
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
    /** Where the viewer was when they chose this. Recorded once, when playback ends. */
    origin: WatchOrigin = WatchOrigin.ROW,
    viewModel: PlayerViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val aspectRatioMode by viewModel.aspectRatioMode.collectAsStateWithLifecycle()
    val infoVisible by viewModel.diagnosticsVisible.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var tracksVisible by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }

    // What there is to choose between, if anything. Shared with the television so the two
    // apps cannot disagree about what a stream offers (#023).
    val subtitlesOff = stringResource(R.string.player_subtitles_off)
    val subtitleActions = rememberSubtitleActions(state)
    val subtitleStyle by viewModel.subtitleStyle.collectAsStateWithLifecycle()
    val appearance = rememberSubtitleAppearance(subtitleStyle)
    val offeredSubtitles by viewModel.offeredSubtitles.collectAsStateWithLifecycle()
    val offered = rememberOfferedSubtitleEntries(offeredSubtitles)
    val trackMenu = remember(state.audioTracks, state.textTracks, subtitlesOff, subtitleActions, appearance, offered) {
        trackMenu(state, subtitlesOff, subtitleActions, appearance, offered)
    }

    // INC-F10. The picker is remembered here rather than inside the menu, which leaves
    // composition the moment a choice is made — taking the launcher with it.
    val subtitleNotice by viewModel.subtitleNotice.collectAsStateWithLifecycle()
    val diagnosis by viewModel.diagnosis.collectAsStateWithLifecycle()
    val pickSubtitleFile = rememberSubtitleFilePicker(
        onPicked = viewModel::attachSubtitleFile,
        onNoPicker = { viewModel.showSubtitleNotice(SubtitleNotice.NO_PICKER) },
    )

    // Hoisted out of PlayerControls, which leaves composition every time the controls
    // auto-hide — taking a `remember` inside it with them. The lock forgot itself after
    // three seconds, and locking never suppressed anything while it lasted.
    var isLocked by remember { mutableStateOf(false) }
    var isLockTopLeft by remember { mutableStateOf(true) }

    val context = LocalContext.current
    val brightness = remember(context) { ScreenBrightness(context.findActivity()) }
    val volume = remember(context) { MediaVolume(context) }
    var gestureFeedback by remember { mutableStateOf<GestureFeedback?>(null) }

    // Brightness is a window override, so it must be handed back when this screen goes
    // away or the whole app inherits whatever the last drag left behind.
    DisposableEffect(brightness) {
        onDispose { brightness.reset() }
    }

    // Immersive playback: the status and navigation bars go away for the duration and come
    // back on the way out. Restoring them in onDispose rather than on back specifically is
    // what keeps the rest of the app usable if playback ends any other way.
    //
    val view = LocalView.current
    KeepScreenOn(enabled = state.holdsScreenOn)
    DisposableEffect(view) {
        val window = (view.context.findActivity())?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        onDispose {
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Saved with the screen, so it is true when the system closed the app in the background and is
    // building this screen again from what it was opened with (`BUG-100`). A new press of play is a
    // new screen, and starts at false.
    var hasOpened by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(channelId, streamUrl, title, startPositionMillis) {
        viewModel.load(
            channelId,
            customUrl = streamUrl,
            customTitle = title,
            startPositionMillis = startPositionMillis,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            origin = origin,
            isRestored = hasOpened,
        )
        hasOpened = true
    }

    HidesControls(controlsVisible, state.isUnderWay, isDragging, onHide = { controlsVisible = false })
    StopsWithTheScreen(viewModel)

    // Back closes the track sheet if open; otherwise system back leaves playback.
    BackHandler(enabled = tracksVisible) {
        tracksVisible = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            // A locked screen ignores taps and drags entirely. That is the whole point of
            // the lock: a sleeve or a stray hand must not pause, seek or change volume.
            .then(
                if (isLocked) {
                    Modifier
                } else {
                    Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { controlsVisible = !controlsVisible }
                        .playerVolumeBrightnessGestures(
                            onFeedback = { gestureFeedback = it },
                            onBrightnessDelta = brightness::adjustBy,
                            onVolumeDelta = volume::adjustBy,
                            currentBrightness = brightness::current,
                            currentVolume = volume::current,
                        )
                },
            ),
    ) {
        VideoSurface(
            viewModel = viewModel,
            videoAspectRatio = state.videoAspectRatio,
            mode = aspectRatioMode,
            hasRenderedFirstFrame = state.hasRenderedFirstFrame,
            modifier = Modifier.fillMaxSize(),
        )

        SubtitleOutput(viewModel = viewModel, modifier = Modifier.fillMaxSize())

        // Under the controls and the lock, and drawn whatever they are doing: it is there to be
        // screenshotted mid-stutter, and takes no touch, so everything under it still works.
        if (infoVisible) {
            PlaybackInfoOverlay(
                diagnostics = diagnostics,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = infoTopPadding()),
            )
        }

        // While locked the lock button is the only thing on screen, and the only thing that
        // responds. It stays visible rather than auto-hiding, because a lock with no
        // visible way out is indistinguishable from a frozen app.
        if (isLocked) {
            LockButton(
                isLocked = true,
                isTopLeft = isLockTopLeft,
                onClick = { isLocked = false },
            )
            return@Box
        }

        when {
            state.status == PlaybackStatus.ERROR -> PlaybackErrorMessage(
                state = state,
                diagnosis = diagnosis,
                onRetry = viewModel::retry,
                onBack = onBack,
            )

            state.status == PlaybackStatus.BUFFERING -> BufferingIndicator(state)
        }

        // Shown whenever playback is paused, independently of the control bars, so a
        // paused stream always offers an obvious way to resume even after the controls
        // have auto-hidden.
        if (state.status == PlaybackStatus.PAUSED) {
            TapToPlay(onPlay = {
                viewModel.togglePlayPause()
                controlsVisible = true
            })
        }

        if (controlsVisible && state.status != PlaybackStatus.ERROR) {
            PlayerControls(
                state = state,
                seekInterval = settings.seekInterval,
                aspectRatioMode = aspectRatioMode,
                isLockTopLeft = isLockTopLeft,
                onLock = { isLocked = true },
                onSwapLockSide = { isLockTopLeft = !isLockTopLeft },
                onBack = onBack,
                onPlayPause = {
                    viewModel.togglePlayPause()
                    controlsVisible = true
                },
                onSeek = viewModel::seekTo,
                onDragging = { isDragging = it },
                onSkip = {
                    viewModel.skipBy(it)
                    controlsVisible = true
                },
                onCycleAspectRatio = {
                    viewModel.cycleAspectRatio()
                    controlsVisible = true
                },
                hasTrackChoice = !trackMenu.isEmpty,
                onOpenTracks = {
                    tracksVisible = true
                    controlsVisible = true
                },
                onToggleInfo = viewModel::toggleDiagnostics,
            )
        }

        TransientOverlays(
            gestureFeedback = gestureFeedback,
            trackMenu = trackMenu.takeIf { tracksVisible },
            onSelectTrack = viewModel::selectTrack,
            onSubtitleAction = subtitleActionHandler(
                onPick = pickSubtitleFile,
                onRemove = viewModel::detachSubtitleFile,
            ),
            onDismissTracks = { tracksVisible = false },
            subtitleNotice = subtitleNotice,
        )

        // The notice clears itself. It is an acknowledgement, not a dialog, and a viewer who
        // has gone back to watching should not have to dismiss anything.
        LaunchedEffect(subtitleNotice) {
            if (subtitleNotice != null) {
                delay(SUBTITLE_NOTICE_MILLIS)
                viewModel.showSubtitleNotice(null)
            }
        }
    }
}

/**
 * Holds the screen on, for as long as there is something to watch.
 *
 * Nothing else does: watching a film involves no touch input, so the display timeout treats a viewer as
 * an idle user and dims the screen mid-scene. FLAG_KEEP_SCREEN_ON is the declaration that this window is
 * being watched rather than ignored, and it lapses on its own the moment playback is left — a wake lock
 * this app never has to remember to release.
 */
@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        val window = view.context.findActivity()?.window
        if (enabled) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/**
 * AC-PLAY-10: controls auto-hide after three seconds of inactivity.
 *
 * Restarted on every reveal, and suppressed while paused so the user is never left with a paused frame
 * and no way back. Nor while a finger is on the timeline, which would take the bar away before it had
 * said where to go (`BUG-102`). A stall does not start it again: on a stream that stalled every few
 * seconds the controls never left (`BUG-108`).
 */
@Composable
private fun HidesControls(isVisible: Boolean, isUnderWay: Boolean, isDragging: Boolean, onHide: () -> Unit) {
    LaunchedEffect(isVisible, isUnderWay, isDragging) {
        if (isVisible && !isDragging && isUnderWay) {
            delay(CONTROLS_TIMEOUT_MILLIS)
            onHide()
        }
    }
}

/**
 * The things drawn over the video that are not the controls.
 *
 * Pulled out of [PlayerScreen] with the track menu, for the same reason the television's
 * overlays were: that function already held the state, the gestures, the lifecycle and the
 * layering, and only the last of those is about what is on screen.
 *
 * [trackMenu] is null when the menu is shut rather than being paired with a boolean — one
 * argument that says both "there is a menu" and "show it" cannot be set to a contradiction.
 */
@Composable
private fun TransientOverlays(
    gestureFeedback: GestureFeedback?,
    trackMenu: TrackMenu?,
    onSelectTrack: (TrackMenuKind, String?) -> Unit,
    onSubtitleAction: (TrackMenuActionKind) -> Unit,
    onDismissTracks: () -> Unit,
    subtitleNotice: SubtitleNotice?,
) {
    gestureFeedback?.let { GestureIndicator(it) }

    trackMenu?.let {
        TrackMenuSheet(
            menu = it,
            onSelect = onSelectTrack,
            onAction = onSubtitleAction,
            onDismiss = onDismissTracks,
        )
    }

    subtitleNotice?.let { SubtitleNoticeBanner(it) }
}

/**
 * What happened to the subtitle file the viewer picked (INC-F10).
 *
 * Above the controls rather than where a snackbar would sit, because the controls are what a
 * viewer is looking at when they get here and this is the answer to what they just did.
 */
@Composable
private fun SubtitleNoticeBanner(notice: SubtitleNotice) {
    // Its own full-size box so that the alignment travels with the banner rather than with
    // whoever draws it. The overlays are already stacked; one more layer costs nothing.
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            text = subtitleNoticeText(notice),
            color = Color.White,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(bottom = SUBTITLE_NOTICE_BOTTOM_PADDING)
                .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

/**
 * The large centred play button shown while paused.
 *
 * Deliberately outside [PlayerControls]: the control bars auto-hide after three seconds
 * (AC-PLAY-10), and a paused video with no visible way to resume reads as a frozen app.
 */
@Composable
private fun TapToPlay(onPlay: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        IconButton(
            onClick = onPlay,
            modifier = Modifier
                .size(88.dp)
                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = stringResource(R.string.player_play),
                tint = Color.White,
                modifier = Modifier.size(56.dp),
            )
        }
    }
}

/** The floating lock toggle, on whichever side the user has parked it. */
@Composable
private fun BoxScope.LockButton(
    isLocked: Boolean,
    isTopLeft: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .padding(16.dp)
            .align(if (isTopLeft) Alignment.TopStart else Alignment.TopEnd)
            // A scrim, not decoration. While locked this is the only control on screen and
            // it sits directly over the video, so against a bright frame a white glyph on
            // nothing is invisible — and an invisible unlock is a player the user cannot
            // get out of.
            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
    ) {
        Icon(
            imageVector = if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
            contentDescription = stringResource(
                if (isLocked) R.string.player_unlock else R.string.player_lock,
            ),
            tint = Color.White,
            modifier = Modifier.size(32.dp),
        )
    }
}

/** Transient readout while a volume or brightness drag is in progress. */
@Composable
private fun GestureIndicator(feedback: GestureFeedback) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Icon(
                imageVector = when (feedback.target) {
                    DragTarget.BRIGHTNESS -> Icons.Filled.BrightnessMedium
                    DragTarget.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp
                },
                contentDescription = stringResource(
                    when (feedback.target) {
                        DragTarget.BRIGHTNESS -> R.string.player_brightness
                        DragTarget.VOLUME -> R.string.player_volume
                    },
                ),
                tint = Color.White,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = "${(feedback.fraction * PERCENT).toInt()}%",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private const val PERCENT = 100

/**
 * The video output.
 *
 * A [SurfaceView] rather than a `TextureView`: it composites in the display pipeline
 * rather than through the GPU, which matters for battery on long viewing sessions.
 */
/**
 * Where the engine draws subtitle cues (INC-F10, INC-F11).
 *
 * **Without this nothing shows subtitles at all.** The engine decodes a text track and hands the
 * cues out; a player drawing into a bare `SurfaceView` — which both apps do, so that no feature
 * module ever names a Media3 type — has nowhere to put them. Selecting a subtitle and seeing an
 * unchanged picture was the symptom, on every track the app has ever offered.
 *
 * The view comes from the controller already wired up, so this is only where it goes: over the
 * video, under the controls, so a control bar never sits behind a line of dialogue.
 */
@Composable
private fun SubtitleOutput(viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val controller = remember { viewModel.controllerHandle() }
    AndroidView(
        factory = { context -> controller.subtitleOutput(context) },
        modifier = modifier,
    )
}

@Composable
private fun VideoSurface(
    viewModel: PlayerViewModel,
    videoAspectRatio: Float?,
    mode: AspectRatioMode,
    /** False until a frame of *this* stream has been drawn. See [PlaybackState]. */
    hasRenderedFirstFrame: Boolean,
    modifier: Modifier = Modifier,
) {
    val controller = remember { viewModel.controllerHandle() }
    val ambientEnabled by viewModel.ambientPlayer.collectAsStateWithLifecycle()
    var ambient by remember { mutableStateOf(AmbientColours.None) }
    var surface by remember { mutableStateOf<SurfaceView?>(null) }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clipToBounds()
            .background(Color.Black)
            .ambientBackdrop(ambient, crossfadeMillis = PLAYER_AMBIENT_CROSSFADE_MILLIS),
    ) {
        // A bare SurfaceView stretches the frame to its bounds, so "fill the container"
        // is the starting point and every mode is expressed as a correction to it.
        val scale = remember(videoAspectRatio, mode, maxWidth, maxHeight) {
            videoScale(
                videoAspectRatio = videoAspectRatio,
                containerAspectRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f,
                mode = mode,
            )
        }
        val hasBars = scale.first < 1f || scale.second < 1f

        // SurfaceView punches a hole through the window at its layout bounds. Sizing it to the
        // exact video rectangle whenever bars are present keeps the ambient backdrop visible on
        // the letterbox or pillarbox bars instead of punching through to black.
        val surfaceModifier = if (hasBars) {
            Modifier.size(width = maxWidth * scale.first, height = maxHeight * scale.second)
        } else {
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale.first
                    scaleY = scale.second
                }
        }

        AndroidView(
            modifier = surfaceModifier,
            factory = { context ->
                SurfaceView(context).also {
                    controller.attachSurface(it)
                    surface = it
                }
            },
        )

        LaunchedEffect(hasRenderedFirstFrame, surface, ambientEnabled, hasBars) {
            val view = surface ?: return@LaunchedEffect
            if (!hasRenderedFirstFrame || !ambientEnabled || !hasBars) {
                ambient = AmbientColours.None
                return@LaunchedEffect
            }

            while (isActive) {
                ambient = sampleSurfaceAmbient(view) ?: ambient
                delay(PLAYER_AMBIENT_SAMPLE_MILLIS)
            }
        }

        // The shutter. Media3 leaves the last decoded frame on the surface until the next one
        // arrives, so opening a second title showed the previous one's final picture while the
        // new one loaded (#013). Reported on the television, and the engine is shared, so the
        // phone had it too — the spinner drew over it rather than replacing it.
        if (!hasRenderedFirstFrame) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.detachSurface() }
    }
}

@Composable
private fun BufferingIndicator(state: PlaybackState) {
    // A spinner is silent to a screen reader: the stream stops, nothing is said, and the
    // user cannot tell a slow stream from a dead one. Polite, so it waits for whatever
    // TalkBack is already saying rather than cutting across it.
    val announcement = if (state.retryAttempt > 0) {
        stringResource(R.string.player_reconnecting, state.retryAttempt)
    } else {
        stringResource(R.string.player_a11y_buffering)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announcement
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White)
            if (state.retryAttempt > 0) {
                Text(
                    text = stringResource(R.string.player_reconnecting, state.retryAttempt),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/**
 * The failure, and — once the evidence is in — whose side it is on (`FEAT-035`).
 *
 * Appears the moment playback fails, with the engine-level message and "checking why", so
 * AC-PLAY-05's budget is untouched by the account check. The verdict then replaces that message
 * in place: a heading naming the side, one sentence, one piece of advice, and underneath the
 * redacted evidence with **Copy details** for a report.
 */
@Composable
private fun PlaybackErrorMessage(
    state: PlaybackState,
    diagnosis: DiagnosisState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    val ready = (diagnosis as? DiagnosisState.Ready)?.diagnosis
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (ready != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = ready.verdict.side.icon(),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(ready.verdict.side.labelRes()),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        Text(
            text = ready?.headline() ?: stringResource(state.error.messageRes()),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            // Assertive rather than polite: playback has stopped and will not resume on
            // its own, so this is worth interrupting for.
            modifier = Modifier
                .padding(top = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Assertive },
        )
        when {
            ready != null -> Text(
                text = stringResource(ready.verdict.adviceRes()),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )

            diagnosis == DiagnosisState.Checking -> Text(
                text = stringResource(R.string.player_checking_why),
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Row(modifier = Modifier.padding(top = 20.dp)) {
            Button(onClick = onRetry) { Text(stringResource(R.string.player_retry)) }
        }
        Row(modifier = Modifier.padding(top = 8.dp)) {
            Button(onClick = onBack) { Text(stringResource(R.string.player_back)) }
        }
        ready?.let { FailureDetailsLine(it) }
    }
}

/** The redacted evidence, small, with the one control that does something with it. */
@Composable
private fun FailureDetailsLine(diagnosis: Diagnosis) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember(diagnosis) { mutableStateOf(false) }

    Text(
        text = diagnosis.details,
        color = Color.White.copy(alpha = 0.5f),
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 24.dp),
    )
    TextButton(
        onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Quiblo", diagnosis.reportText())))
                copied = true
            }
        },
    ) {
        Text(
            text = stringResource(if (copied) R.string.player_details_copied else R.string.player_copy_details),
            color = Color.White,
        )
    }
}

@Composable
private fun PlayerControls(
    state: PlaybackState,
    seekInterval: SeekInterval,
    aspectRatioMode: AspectRatioMode,
    isLockTopLeft: Boolean,
    onLock: () -> Unit,
    onSwapLockSide: () -> Unit,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onDragging: (Boolean) -> Unit,
    onSkip: (Int) -> Unit,
    onCycleAspectRatio: () -> Unit,
    hasTrackChoice: Boolean,
    onOpenTracks: () -> Unit,
    onToggleInfo: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LockButton(isLocked = false, isTopLeft = isLockTopLeft, onClick = onLock)

        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                title = state.item?.title.orEmpty(),
                isLockTopLeft = isLockTopLeft,
                onBack = onBack,
            ) {
                // Only for content that can actually be seeked. A live stream cannot, so
                // the controller drops the request and the button does nothing — the same
                // reasoning that hides the seek bar in AC-PLAY-02.
                if (state.isSeekable) {
                    IconButton(onClick = { onSeek(0L) }) {
                        Icon(
                            imageVector = Icons.Filled.Replay,
                            contentDescription = stringResource(R.string.player_start_over),
                            tint = Color.White,
                        )
                    }
                }

                // Lock Position Swap (Top-Left <-> Top-Right)
                IconButton(onClick = onSwapLockSide) {
                    Icon(
                        imageVector = Icons.Filled.SwapHoriz,
                        contentDescription = stringResource(R.string.player_swap_lock),
                        tint = Color.White,
                    )
                }

                // Cycles Fit → Fill → Zoom → Stretch. The label names the mode being
                // applied now, not the one a tap would move to.
                IconButton(onClick = onCycleAspectRatio) {
                    Icon(
                        imageVector = Icons.Filled.AspectRatio,
                        contentDescription = stringResource(
                            R.string.player_aspect_ratio,
                            stringResource(aspectRatioMode.labelRes()),
                        ),
                        tint = Color.White,
                    )
                }

                // One button that opens the choices, rather than one that cycles subtitles.
                //
                // Cycling was the whole of what this app offered for tracks, and it offered
                // nothing at all for audio — while the engine has been able to select either
                // since it was written. AC-PLAY-04 requires switching between audio *or*
                // subtitle tracks, so it did not pass (#023). A viewer also cannot tell what
                // cycling landed on; a list can say.
                if (hasTrackChoice) {
                    IconButton(onClick = onOpenTracks) {
                        Icon(
                            imageVector = Icons.Filled.ClosedCaption,
                            contentDescription = stringResource(R.string.player_tracks),
                            tint = Color.White,
                        )
                    }
                }

                // Opens and closes the playback info overlay (`FEAT-040`).
                IconButton(onClick = onToggleInfo) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.player_info_open),
                        tint = Color.White,
                    )
                }
            }

            LeftToRight {
                // fillMaxWidth is load-bearing. `weight` in a Column only claims height, so
                // without it this Box wrapped its content and `Alignment.Center` centred the
                // transport controls inside a box the width of the controls — leaving them
                // pinned to the left edge of the screen.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        // Skip is meaningless on an unseekable stream: the controller ignores
                        // the seek, so the button would look active and do nothing.
                        if (state.isSeekable) {
                            IconButton(onClick = { onSkip(-1) }) {
                                Icon(
                                    imageVector = seekInterval.replayIcon(),
                                    contentDescription = stringResource(
                                        R.string.player_skip_back,
                                        seekInterval.seconds,
                                    ),
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }

                        val willPause = state.isPlayingOrStarting
                        IconButton(onClick = onPlayPause, modifier = Modifier.size(72.dp)) {
                            Icon(
                                imageVector = if (willPause) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(
                                    if (willPause) R.string.player_pause else R.string.player_play,
                                ),
                                tint = Color.White,
                                modifier = Modifier.size(56.dp),
                            )
                        }

                        if (state.isSeekable) {
                            IconButton(onClick = { onSkip(1) }) {
                                Icon(
                                    imageVector = seekInterval.forwardIcon(),
                                    contentDescription = stringResource(
                                        R.string.player_skip_forward,
                                        seekInterval.seconds,
                                    ),
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.4f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.isSeekable && state.durationMillis > 0L) {
                        SeekBar(
                            positionMillis = state.positionMillis,
                            durationMillis = state.durationMillis,
                            onSeek = onSeek,
                            onDragging = onDragging,
                        )
                    } else {
                        // AC-PLAY-02: an unseekable stream shows no seek bar at all, rather than
                        // one that looks interactive and does nothing.
                        Text(
                            text = stringResource(R.string.player_live),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Back, the title, and the buttons that act on what is playing.
 *
 * **Two shapes, chosen by the width there is.** Side by side, five buttons and Back leave a
 * portrait phone about one letter's width for the title, and a `Text` given one letter's width
 * wraps after every letter: the title ran down the screen a character to a line, pushing the
 * buttons into the middle of the picture. So where the title cannot have [TITLE_MIN_WIDTH]
 * beside the buttons, the buttons move to a line of their own beneath it. A landscape phone has
 * the room and keeps the single bar, with an over-long title ending in an ellipsis rather than
 * growing the bar downwards over the film.
 *
 * The bar keeps clear of the lock on whichever side it is parked: it used to keep clear of the
 * left only, so with the lock moved right it sat on top of the info button.
 */
@Composable
internal fun TopBar(
    title: String,
    isLockTopLeft: Boolean,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.4f))
            .padding(
                start = if (isLockTopLeft) LOCK_CLEARANCE else BAR_EDGE,
                end = if (isLockTopLeft) BAR_EDGE else LOCK_CLEARANCE,
                top = 8.dp,
                bottom = 8.dp,
            ),
    ) {
        val isRoomy = maxWidth >= TITLE_BESIDE_ACTIONS_WIDTH

        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.player_back),
                        tint = Color.White,
                    )
                }
                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    // Bounded either way: a bar that grows with its title covers the picture.
                    maxLines = if (isRoomy) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                )
                if (isRoomy) actions()
            }

            if (!isRoomy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth(),
                    content = actions,
                )
            }
        }
    }
}

/**
 * Where the playback info overlay starts: under the top bar, which is one line tall or two.
 *
 * The bar's own test — the width left beside the lock — so the two never disagree about which
 * shape the bar took.
 */
@Composable
private fun infoTopPadding(): Dp {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val barWidth = windowWidth - LOCK_CLEARANCE - BAR_EDGE
    return if (barWidth >= TITLE_BESIDE_ACTIONS_WIDTH) INFO_TOP_PADDING else INFO_TOP_PADDING_TWO_LINES
}

/**
 * Icons that carry the interval, falling back to a plain arrow where Material has no
 * numbered glyph. Better a generic icon than one that says 10 while skipping 15.
 */
private fun SeekInterval.replayIcon(): ImageVector = when (this) {
    SeekInterval.FIVE -> Icons.Filled.Replay5
    SeekInterval.TEN -> Icons.Filled.Replay10
    SeekInterval.THIRTY -> Icons.Filled.Replay30
    SeekInterval.FIFTEEN -> Icons.Filled.FastRewind
}

private fun SeekInterval.forwardIcon(): ImageVector = when (this) {
    SeekInterval.FIVE -> Icons.Filled.Forward5
    SeekInterval.TEN -> Icons.Filled.Forward10
    SeekInterval.THIRTY -> Icons.Filled.Forward30
    SeekInterval.FIFTEEN -> Icons.Filled.FastForward
}

@StringRes
private fun AspectRatioMode.labelRes(): Int = when (this) {
    AspectRatioMode.FIT -> R.string.player_aspect_fit
    AspectRatioMode.FILL -> R.string.player_aspect_fill
    AspectRatioMode.ZOOM -> R.string.player_aspect_zoom
    AspectRatioMode.STRETCH -> R.string.player_aspect_stretch
}

private const val MILLIS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600

/** Formats a position as h:mm:ss, dropping the hour component when it is zero. */
internal fun Long.asClock(): String {
    val totalSeconds = this / MILLIS_PER_SECOND
    val hours = totalSeconds / SECONDS_PER_HOUR
    val minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/**
 * AC-PLAY-09: leaving the foreground stops playback so no audio leaks. There is no background
 * playback in v1 (docs/FREEZE.md §2).
 *
 * Coming back picks a live channel up again, at live (`BUG-037`): in the background it was stopped
 * rather than paused, so that it stopped holding the account's connection.
 */
@Composable
private fun StopsWithTheScreen(viewModel: PlayerViewModel) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onStopped()
                Lifecycle.Event.ON_START -> viewModel.onStarted()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
