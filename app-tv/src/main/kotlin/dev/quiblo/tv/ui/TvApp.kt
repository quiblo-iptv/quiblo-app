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

package dev.quiblo.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.quiblo.core.data.CatalogueWarmup
import dev.quiblo.core.data.LaunchSync
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.ProfileRepository
import dev.quiblo.core.datastore.ConsentStore
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.Profile
import dev.quiblo.core.model.WatchOrigin
import dev.quiblo.designsystem.ProfileAvatar
import dev.quiblo.designsystem.QuibloColours
import dev.quiblo.designsystem.QuibloSplashHost
import dev.quiblo.designsystem.ambientBackdrop
import dev.quiblo.designsystem.driftingGlow
import dev.quiblo.designsystem.rememberAmbient
import dev.quiblo.feature.browse.MyListSection
import dev.quiblo.feature.sources.AskForHomeNetwork
import dev.quiblo.tv.BuildConfig
import dev.quiblo.tv.R
import dev.quiblo.tv.ui.browse.TvForYouScreen
import dev.quiblo.tv.ui.browse.TvPosterRows
import dev.quiblo.tv.ui.common.AmbientRequest
import dev.quiblo.tv.ui.common.LocalAmbientSink
import dev.quiblo.tv.ui.common.LocalBackdropSink
import dev.quiblo.tv.ui.common.LocalTvReturn
import dev.quiblo.tv.ui.common.TvBackdrop
import dev.quiblo.tv.ui.common.TvReturnSignal
import dev.quiblo.tv.ui.common.alongTheRow
import dev.quiblo.tv.ui.common.insistOnFocus
import dev.quiblo.tv.ui.common.onTap
import dev.quiblo.tv.ui.common.tryRequestFocus
import dev.quiblo.tv.ui.consent.TvConsentScreen
import dev.quiblo.tv.ui.detail.TvMovieScreen
import dev.quiblo.tv.ui.live.TvLiveScreen
import dev.quiblo.tv.ui.mylist.TvMyListScreen
import dev.quiblo.tv.ui.pick.TvPickScreen
import dev.quiblo.tv.ui.player.TvPlaybackRequest
import dev.quiblo.tv.ui.player.TvPlayerScreen
import dev.quiblo.tv.ui.profiles.TvProfileScreen
import dev.quiblo.tv.ui.remote.TvRemoteScreen
import dev.quiblo.tv.ui.search.TvSearchScreen
import dev.quiblo.tv.ui.series.TvSeriesScreen
import dev.quiblo.tv.ui.settings.TvSettingsDoor
import dev.quiblo.tv.ui.settings.TvSettingsScreen
import dev.quiblo.tv.ui.settings.TvUpdatePrompt
import dev.quiblo.tv.ui.sources.TvSourcesScreen
import dev.quiblo.tv.ui.splash.TvSplashScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * The television shell: a text tab bar across the top, content beneath it.
 *
 * T0 of docs/PLAN-TV.md. The content areas are deliberately placeholders — the entire point
 * of this milestone is to prove the focus model on a real remote before anything is built
 * on top of it, because a navigation model that cannot be driven by a D-pad makes every
 * screen above it worthless.
 */
@Composable
fun TvApp(
    /**
     * Ends the activity.
     *
     * The host's, because only it can finish itself, and a parameter rather than a `LocalContext`
     * cast so that a test can compose this app and watch it ask to be closed without one.
     */
    onExit: () -> Unit = {},
    /**
     * Whether the content should make room for a soft keyboard.
     *
     * False on a television, where the keyboard is a full-screen overlay and the window is
     * deliberately held still — see `TvSettingsFieldStabilityTest` and the note in
     * `TvMainActivity`. True on the handsets `022` opened this app to, where a keyboard that
     * covers the bottom of the window would cover the field being typed into.
     */
    insetForKeyboard: Boolean = false,
    initialShowSplash: Boolean = true,
) {
    // Saved, not remembered: a recreated activity is not a cold start, and a splash that
    // replays on one is five seconds in front of an app the viewer is already inside.
    var showSplash by rememberSaveable { mutableStateOf(initialShowSplash) }

    /*
     * The splash spends its seconds reading the catalogue (`030` #5).
     *
     * Nothing here draws the result. What it buys is that the indexes the first browse screen
     * walks are in SQLite's page cache by the time that screen asks, on a television whose storage
     * is the slowest part of it — see `CatalogueWarmup`. The splash then leaves as soon as that is
     * done rather than at a fixed five seconds, bounded on both sides by the screen itself.
     */
    val warmup: CatalogueWarmup = koinInject()
    var warm by remember { mutableStateOf(false) }

    /*
     * And asking every provider what is new, which is the other thing those seconds are for.
     *
     * The catalogue used to be as old as the last scheduled sync — up to four days — so an episode
     * published this morning was not there this evening. Now every launch that shows the splash
     * asks; see `LaunchSync`. A launch that does not show it is an activity being recreated, which
     * is not somebody opening the app, so it asks nothing and waits for nothing.
     *
     * Alongside the warm-up rather than before it: one is the network and the other is the disk.
     * The splash holds for both and gives up at its own ceiling, and a sync that outlasts it
     * carries on behind the app — the screens are database flows, so what it finds arrives.
     */
    val launchSync: LaunchSync = koinInject()
    // Before anything loads: a playlist in the viewer's own home has a question to be asked first.
    AskForHomeNetwork()
    var asked by remember { mutableStateOf(!showSplash) }

    LaunchedEffect(Unit) {
        if (!asked) {
            launch {
                launchSync.check()
                asked = true
            }
        }
        warmup.warm()
        warm = true
    }

    // The splash flies into the app rather than fading to it, so the app is composed underneath
    // before the dive. See `QuibloSplashHost`.
    QuibloSplashHost(
        showSplash = showSplash,
        splash = { reveal ->
            TvSplashScreen(
                versionName = BuildConfig.VERSION_NAME,
                isReady = warm && asked,
                onPrepareReveal = reveal.onPrepare,
                onRevealStart = reveal.onStart,
                onSplashComplete = { showSplash = false },
            )
        },
    ) {
        Box(modifier = if (insetForKeyboard) Modifier.imePadding() else Modifier) {
            TvConsentGate { TvAppBehindConsent(onExit = onExit) }
        }
    }
}

/**
 * What the app is, before it asks who is watching (`FREEZE.md` Amendment 9).
 *
 * In front of the profile gate, and in that order deliberately: "who is watching" is a question
 * about this household, and it should not be the first thing an app says to somebody who has not
 * yet been told what the app is.
 *
 * A wrapper rather than a branch inside [TvApp], which is what the phone does with the same two
 * gates — one shape for one decision, in both apps.
 */
@Composable
private fun TvConsentGate(content: @Composable () -> Unit) {
    val consent: ConsentStore = koinInject()

    // `null` is "the store has not answered yet", a frame or two. Nothing is drawn then, because
    // flashing the terms at somebody who accepted them a year ago is worse than a blank frame.
    val needsConsent by consent.needsConsent.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()

    when (needsConsent) {
        null -> Unit
        true -> TvConsentScreen(onAccept = { scope.launch { consent.accept() } })
        else -> content()
    }
}

@Composable
private fun TvAppBehindConsent(onExit: () -> Unit) {
    // Nobody watches anything until the app knows whose favourites it would be reading. The
    // gate is here rather than inside the shell so that no screen below it ever has to cope
    // with there being no profile — they simply are not composed yet.
    val profiles: ProfileRepository = koinInject()
    val activeProfile by profiles.activeProfile.collectAsStateWithLifecycle()

    // Leaving a profile is a suspending write, and the screen it is triggered from is about
    // to stop existing — so it runs on a scope that outlives that screen.
    //
    // **Above the return below, and that is `BUG-096`.** It was made after it, so it belonged to the
    // very part of this function the write removes: the moment the profile was gone the scope was
    // cancelled, sometimes before the choice was cleared and usually before the app was closed.
    val scope = rememberCoroutineScope()

    if (activeProfile == null) {
        // The update offer over the chooser too (`BUG-061`): 0.27.0 could not get past it while a
        // large catalogue upgraded, and the release that fixed that was only ever offered behind it.
        Box(modifier = Modifier.fillMaxSize()) {
            TvProfileScreen()
            TvUpdatePrompt()
        }
        return
    }

    /*
     * The same warm-up again, for whoever has just been chosen (`030` #6).
     *
     * Every catalogue query is filtered by the profile — the favourites join, the hidden
     * categories, the per-viewer merge switch — so switching profile is four tabs' worth of new
     * answers, which is what made switching feel like a cold start. The pages underneath those
     * answers are the same pages, so this run is the cheap one; it happens while the chooser is
     * fading out rather than while the viewer is looking at a spinner.
     *
     * Keyed on the id, so it runs once per profile rather than once per recomposition.
     */
    val warmup: CatalogueWarmup = koinInject()
    LaunchedEffect(activeProfile?.id) { warmup.warm() }

    val profileSwitch = { scope.launch { profiles.signOut() } }

    // Opens on Home (formerly For You), which is the default landing page.
    var selectedTab by remember { mutableIntStateOf(TvTab.FOR_YOU.ordinal) }

    // What is on top of the shell — as a stack, because back has to pop one step of it.
    //
    // This was a single nullable overlay that every new screen replaced, and that shape *was*
    // #020: a replace keeps no memory of what it replaced, so backing out of an episode could
    // only land on the shell, and the series the viewer had been reading was gone along with
    // which episode they were on. AC-TV-03 asked for exactly that until Amendment 7, which is
    // why the criterion was restated before this line was written.
    //
    // Empty means the shell. The entries stay exclusive — the top one is the only thing
    // composed — so "playing and in settings" is still not expressible.
    val backStack = remember { mutableStateListOf<TvOverlay>() }

    /*
     * Coming back to the app asks the providers what is new, as opening it does (`BUG-069`).
     *
     * A television is left on this app and picked up the next evening: no launch, no splash, and
     * so nothing that asked. `LaunchSync.checkOnReturn` has a floor of its own, which is what
     * makes it safe to call from every start, including the one this effect sees when it is first
     * composed.
     *
     * Not while something is playing. Coming back to a film is the engine reconnecting and a
     * decoder starting again, on a box where either alone has been enough to drop frames, and a
     * catalogue download beside them is a third thing nobody watching asked for.
     */
    val launchSync: LaunchSync = koinInject()
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (backStack.lastOrNull() !is TvOverlay.Playing) scope.launch { launchSync.checkOnReturn() }
    }

    /*
     * What the shell had, kept for while the shell is not there (`027` #1).
     *
     * The shell is *removed from composition* whenever anything opens over it — that is the line
     * below, and it is deliberate: a television plays full screen and a catalogue drawn behind a
     * film is a catalogue still measuring, still fetching artwork and still holding memory. The
     * cost of that is everything the shell remembered going with it, which is what a viewer met as
     * "I searched, opened a film, came back, and I am at the top of the results again".
     *
     * A holder keeps the *saved* state of that subtree — every `rememberSaveable` in it, which
     * includes the scroll position of every list, because `rememberLazyListState` is one — and
     * hands it back when the shell is composed again. It is the same mechanism a navigation
     * library uses for the same reason, and it is a dozen lines rather than a dependency.
     *
     * Where the remote was is *not* saved state and cannot be: focus is a node, and the node is
     * gone. That half is [TvReturnSignal], armed below and spent by whichever list is on screen.
     */
    val shellState = rememberSaveableStateHolder()
    val returning = remember { TvReturnSignal() }

    /** Pops one step, and says so when the pop lands back on the shell. */
    val pop: () -> Unit = {
        backStack.popRestoringCursor()
        if (backStack.isEmpty()) returning.arm()
    }

    /*
     * The room every screen in this app sits in.
     *
     * Black everywhere was the honest default and it reads as bleak: a television fills a dark
     * room, and three metres of unlit rectangle is a void with posters floating in it rather
     * than a background. Whatever has the remote says what it is showing through
     * `LocalAmbientSink` and that picture lights the corners — the same answer Google TV and
     * every set-top box arrive at, for the same reason.
     *
     * **It is here rather than inside `TvShell`, and that is `029` #1.** The shell is *replaced*
     * by whatever opens over it — a film, a series, Settings — so a backdrop owned by the shell
     * went out of composition along with it, and the sink the detail screens were reporting to
     * was the composition local's own do-nothing default. Both detail screens have asked for
     * their artwork's light since the day they were written; there was simply nothing listening
     * and nothing drawing. A film opened from a lit catalogue went black.
     *
     * The black stays underneath. This is light added to it, never a replacement for it, so a
     * poster with no usable colour in it leaves the screen exactly as it was.
     */
    var ambientRequest: AmbientRequest by remember { mutableStateOf(AmbientRequest.None) }
    val ambient = rememberAmbient((ambientRequest as? AmbientRequest.Artwork)?.url)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(QuibloColours.Ink)
            .ambientBackdrop(ambient)
            .then(if (ambientRequest is AmbientRequest.Drift) Modifier.driftingGlow() else Modifier),
    ) {
        CompositionLocalProvider(LocalAmbientSink provides { ambientRequest = it }) {
            TvContent(
                backStack = backStack,
                returning = returning,
                shellState = shellState,
                selectedTab = selectedTab,
                onSelectTab = {
                    // Walking to another tab is arriving there, whatever this one left unspent.
                    returning.disarm()
                    selectedTab = it
                },
                pop = pop,
                onExit = {
                    scope.launch {
                        profiles.signOut()
                        onExit()
                    }
                },
                onSwitchProfile = { profileSwitch() },
                activeProfile = activeProfile,
            )
        }

        /*
         * "New version available", over whatever the app opened on (`029` #7).
         *
         * Outside the composition local above, and last inside the root `Box`, so it is drawn over
         * every screen this shell can show — including a film, which is the one place a viewer
         * would least want to meet it and the one place the shell is not composed at all.
         *
         * It draws nothing until there is an answer, and the answer is only ever "there is a newer
         * one" — see `TvUpdateViewModel.checkOnLaunch`.
         */
        TvUpdatePrompt()
    }
}

/**
 * The shell, or whatever is open over it.
 *
 * Its own function since `029` #1 moved the ambient layer above both. The layer is one `Box` at
 * the root with a `CompositionLocalProvider` inside it, and folding this back into [TvApp] would
 * put the whole navigation decision inside those two — which is how the shell came to own the
 * light in the first place, and why detail screens lost it.
 */
@Composable
private fun TvContent(
    backStack: SnapshotStateList<TvOverlay>,
    returning: TvReturnSignal,
    shellState: SaveableStateHolder,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    pop: () -> Unit,
    onExit: () -> Unit,
    onSwitchProfile: () -> Unit,
    activeProfile: Profile?,
) {
    // Playing replaces the whole shell rather than sitting inside it: a television plays
    // full screen, and leaving the bar drawn over video would be the same mistake the phone
    // app made for a fortnight.
    val current = backStack.lastOrNull()
    if (current == null) {
        CompositionLocalProvider(LocalTvReturn provides returning) {
            shellState.SaveableStateProvider(SHELL_STATE_KEY) {
                TvShell(
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab,
                    /*
                     * Closing the app, and forgetting who was watching on the way out.
                     *
                     * **Both halves, and the second is the reported one.** Backing out used to fall
                     * through to the system, which backgrounds an activity rather than finishing it — so
                     * the process survived, the chosen profile survived with it, and the next launch
                     * resumed straight into somebody else's favourites. Finishing alone would not fix
                     * that either: the chooser is cleared in `Application.onCreate`, which does not run
                     * again while the process is cached. Signing out is what makes the promise keepable
                     * whether the process dies or not.
                     *
                     * The sign-out is awaited before finishing, because a write racing an activity that
                     * is going away is a write that sometimes happens.
                     */
                    onExit = onExit,
                    onOpenSettings = { backStack.add(TvOverlay.Settings()) },
                    onOpen = { items, index, origin -> overlayFor(items, index, origin)?.let(backStack::add) },
                    onOpenChannel = { channel -> backStack.add(detailFor(channel)) },
                    // The time and not a count: a count starts again with the activity, and the view model does not.
                    onPick = { kind -> backStack.add(TvOverlay.Pick(kind, visit = System.nanoTime())) },
                    // The same sign-out Settings offers, one press closer. Both land on the chooser,
                    // because there is only one thing "switch profile" can mean.
                    onSwitchProfile = onSwitchProfile,
                    activeProfileName = activeProfile?.name,
                    activeProfileAvatar = activeProfile?.avatar,
                )
            }
        }
    } else {
        TvOverlayScreen(
            overlay = current,
            onPush = backStack::add,
            onPop = pop,
            onReplaceTop = { backStack[backStack.lastIndex] = it },
            activeProfileName = activeProfile?.name,
            onSwitchProfile = onSwitchProfile,
        )
    }
}

/**
 * Pops one step, and hands the screen underneath the cursor it earned.
 *
 * Backing out of an episode should not merely reach the series again — it should reach the
 * episode the viewer was on, which is the second half of #020. That is recorded here rather
 * than stored anywhere: the fact is "which step of this journey was taken", it is true only
 * while the journey exists, and a table holding it would be a second source of truth for
 * something watch history already knows and would drift from the continue-watching row.
 */
private fun SnapshotStateList<TvOverlay>.popRestoringCursor() {
    val leaving = removeLastOrNull() ?: return
    val door = when (leaving) {
        TvOverlay.Sources -> TvSettingsDoor.SOURCES
        TvOverlay.Remote -> TvSettingsDoor.REMOTE
        else -> null
    }
    if (door != null && lastOrNull() is TvOverlay.Settings) this[lastIndex] = TvOverlay.Settings(cameFrom = door)
    val episode = (leaving as? TvOverlay.Playing)?.request as? TvPlaybackRequest.Episode ?: return
    val beneath = lastOrNull() as? TvOverlay.Series ?: return
    this[lastIndex] = beneath.copy(focusEpisodeId = episode.episodeId)
}

/**
 * Whichever screen is currently drawn over the shell.
 *
 * Separated from [TvApp] so that one holds the state and this one spends it. They were a
 * single function until Sources moved in here from the tab bar, at which point the routing
 * and the state-keeping between them were more than any one function should be asked to hold
 * in view at once.
 */
@Composable
private fun TvOverlayScreen(
    overlay: TvOverlay,
    onPush: (TvOverlay) -> Unit,
    onPop: () -> Unit,
    onReplaceTop: (TvOverlay) -> Unit,
    activeProfileName: String?,
    onSwitchProfile: () -> Unit,
) {
    when (overlay) {
        is TvOverlay.Playing -> TvPlayerScreen(
            request = overlay.request,
            onBack = onPop,
            // Zapping replaces this step rather than adding one. Twenty channels in, back
            // should be one press back to where the viewer started watching, not twenty.
            onZap = { direction ->
                val live = overlay.request as? TvPlaybackRequest.Live
                if (live != null) onReplaceTop(TvOverlay.Playing(live.zappedBy(direction)))
            },
            // The same replace, for the same reason: six episodes into an evening, back
            // belongs to the series, not to episode five. It also keeps `popRestoringCursor`
            // honest — the top of the stack is always the episode actually playing, so the
            // series reopens on that row rather than on whichever one was pressed first.
            onStepEpisode = { direction ->
                val episode = (overlay.request as? TvPlaybackRequest.Episode)?.steppedBy(direction)
                if (episode != null) onReplaceTop(TvOverlay.Playing(episode))
            },
        )

        is TvOverlay.Series -> TvSeriesScreen(
            channel = overlay.channel,
            // Set when the viewer backs out of an episode, so the list reopens on the row
            // they were watching rather than at the top of the season (#020).
            focusEpisodeId = overlay.focusEpisodeId,
            onPlayEpisode = { episode, run, resumeFrom ->
                onPush(
                    TvOverlay.Playing(
                        TvPlaybackRequest.Episode(
                            channel = overlay.channel,
                            episodeId = episode.id,
                            streamUrl = episode.streamUrl,
                            episodeTitle = episode.title,
                            seasonNumber = episode.seasonNumber,
                            episodeNumber = episode.episodeNumber,
                            startPositionMillis = resumeFrom,
                            run = run,
                            // Found rather than passed. The screen knows which row was
                            // pressed and the run is sorted, so the two indices are not the
                            // same number and handing over the wrong one would put the
                            // viewer one episode out for the rest of the series.
                            runIndex = run.indexOfFirst { it.id == episode.id }.coerceAtLeast(0),
                            origin = overlay.origin,
                        ),
                    ),
                )
            },
            onBack = onPop,
            modifier = Modifier.padding(SCREEN_PADDING),
        )

        is TvOverlay.Movie -> TvMovieScreen(
            channel = overlay.channel,
            // A null position means "whatever was stored", which is what the player does
            // with a film by default; zero means the viewer chose to start again.
            onPlay = { startAt ->
                onPush(
                    TvOverlay.Playing(
                        TvPlaybackRequest.Film(
                            channel = overlay.channel,
                            startPositionMillis = startAt,
                            origin = overlay.origin,
                        ),
                    ),
                )
            },
            onBack = onPop,
            modifier = Modifier.padding(SCREEN_PADDING),
        )

        is TvOverlay.Pick -> TvPickScreen(
            kind = overlay.kind,
            visit = overlay.visit,
            onPlay = { channel -> onPush(chosenFor(channel)) },
            onBack = onPop,
            modifier = Modifier.padding(horizontal = SCREEN_PADDING, vertical = PICK_PADDING),
        )

        is TvOverlay.Settings -> TvSettingsScreen(
            onBack = onPop,
            onOpenSources = { onPush(TvOverlay.Sources) },
            onOpenRemote = { onPush(TvOverlay.Remote) },
            cameFrom = overlay.cameFrom,
            activeProfileName = activeProfileName,
            // Straight back to the chooser: there is nothing to confirm, and whatever was on
            // screen belonged to the profile being left.
            onSwitchProfile = onSwitchProfile,
            modifier = Modifier.padding(SCREEN_PADDING),
        )

        // Reached from Settings, and back returns there rather than to the catalogue — which
        // is now what popping one step does, rather than a destination this screen has to
        // name for itself. It used to name it, and that was the only reason the two-step
        // journey worked anywhere in this app.
        TvOverlay.Sources -> TvSourcesScreen(
            onBack = onPop,
            modifier = Modifier.padding(SCREEN_PADDING),
        )

        TvOverlay.Remote -> TvRemoteScreen(
            onBack = onPop,
            modifier = Modifier.padding(SCREEN_PADDING),
        )
    }
}

/**
 * What pressing a row in a catalogue opens.
 *
 * Only live plays immediately, because only a live channel is a thing you simply watch. A
 * film opens its own screen — that is #005, and it is where a resume point can be offered at
 * all — and a series has no stream of its own to play.
 *
 * Decided per item rather than per screen, because a favourites list and a page of search
 * results both hold every kind at once, and deciding it per screen is how a series reached
 * the player.
 *
 * Null when the index does not exist, which leaves the viewer where they are rather than
 * opening a screen about nothing.
 */
private fun overlayFor(items: List<Channel>, index: Int, origin: WatchOrigin): TvOverlay? {
    val channel = items.getOrNull(index) ?: return null
    return when (channel.kind) {
        MediaKind.LIVE -> TvOverlay.Playing(TvPlaybackRequest.Live.chosenFrom(items, index))
        MediaKind.VOD -> TvOverlay.Movie(channel, origin)
        MediaKind.SERIES -> TvOverlay.Series(channel, origin = origin)
    }
}

/** Where a title already begun is picked up: its own screen, never the player directly. */
private fun detailFor(channel: Channel): TvOverlay = when (channel.kind) {
    // Reached from continue-watching, which is a different sort of choice: the viewer is picking
    // something up rather than deciding on it.
    MediaKind.SERIES -> TvOverlay.Series(channel, origin = WatchOrigin.CONTINUE)
    else -> TvOverlay.Movie(channel, origin = WatchOrigin.CONTINUE)
}

/**
 * What Pick for me chose. The page it was chosen on said what a film's page says, and the button on it was Play, so
 * a film plays. A series has no one thing to play.
 */
private fun chosenFor(channel: Channel): TvOverlay = when (channel.kind) {
    MediaKind.SERIES -> TvOverlay.Series(channel)
    // From wherever it was left, as the player does with a film by default.
    else -> TvOverlay.Playing(
        TvPlaybackRequest.Film(channel = channel, startPositionMillis = null, origin = WatchOrigin.ROW),
    )
}

/**
 * A screen drawn over the shell.
 *
 * Exclusive by construction: the shell is `null`, and everything else replaces it whole.
 */
private sealed interface TvOverlay {
    data class Playing(val request: TvPlaybackRequest) : TvOverlay

    /**
     * A series' episode list.
     *
     * [focusEpisodeId] is null on the way in and set on the way back out of an episode, which
     * is the difference between opening a series and returning to one. Both matter and they
     * want opposite things: opening shows the title and artwork with nothing scrolled (#015),
     * returning puts the remote back where it was (#020).
     */
    data class Series(
        val channel: Channel,
        val focusEpisodeId: String? = null,
        /** Where the viewer was when they chose this. See `WatchOrigin`. */
        val origin: WatchOrigin = WatchOrigin.ROW,
    ) : TvOverlay

    data class Movie(val channel: Channel, val origin: WatchOrigin = WatchOrigin.ROW) : TvOverlay

    /**
     * Pick for me (`FEAT-055`).
     *
     * @param visit new each time it is opened from Home, and the same while it waits under a film. The view model
     *   outlives both, and has to tell a viewer who came in again from one who came back.
     */
    data class Pick(val kind: MediaKind, val visit: Long) : TvOverlay

    /** @param cameFrom what was open over it, so the remote goes back to what opened that. */
    data class Settings(val cameFrom: TvSettingsDoor? = null) : TvOverlay
    data object Sources : TvOverlay
    data object Remote : TvOverlay
}

/** The tab bar and whichever catalogue is selected beneath it. */
@Composable
private fun TvShell(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpen: (List<Channel>, Int, WatchOrigin) -> Unit,
    onOpenChannel: (Channel) -> Unit,
    onPick: (MediaKind) -> Unit,
    onSwitchProfile: () -> Unit,
    /**
     * Closes the app, having first forgotten who was watching.
     *
     * Both halves matter and only one of them is obvious. See [TvApp], where it is built.
     */
    onExit: () -> Unit,
    activeProfileName: String?,
    activeProfileAvatar: String?,
) {
    // Focus starts in the bar, so the first thing a viewer sees is where they are. An app
    // that opens with nothing focused leaves the remote apparently dead.
    val barFocusRequester = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }

    // One holder for all six tabs. See the note at the provider below.
    val tabState = rememberSaveableStateHolder()

    // Insists rather than tries, and that distinction is `022` #4. `requestFocus()` returns a
    // boolean rather than throwing when its node is not placed yet, and `tryRequestFocus` drops
    // that `false` on the floor — so the shell sat with *nothing* focused: no highlight on the
    // gear or the face, and a remote that appeared dead because the bar's key handler was never
    // reached. This effect runs after composition and before layout has necessarily placed
    // anything, and the shell leaves composition whenever an overlay opens, so it lost that race
    // again on every return from Settings, a detail screen or the player.
    //
    // **Keyed on [isForYou], not on `Unit`.** Home draws its bar in a different branch from every
    // other tab (it floats over the shelves rather than sitting above them), so walking along the
    // bar between Home and Search *replaces* the focused bar with a new one that has no focus. The
    // next Right then reached no bar at all, and Android's own focus search dropped the remote into
    // the search field instead of on to Live. Only a key press on the bar or Back changes the tab,
    // and both leave the remote on the bar, so asking again on every flip asks for what was true.
    val isForYou = TvTab.entries[selectedTab] == TvTab.FOR_YOU
    LaunchedEffect(isForYou) { barFocusRequester.insistOnFocus() }

    /**
     * Whether one back press has already been spent, and the app is waiting for the second.
     *
     * Its own state rather than a timestamp compared on the next press, so the notice on screen
     * and the meaning of the next press are one fact. Cleared by the effect below and by walking
     * off Search, because a viewer who has gone somewhere else has stopped leaving.
     */
    var exitArmed by remember { mutableStateOf(false) }

    LaunchedEffect(exitArmed) {
        if (!exitArmed) return@LaunchedEffect
        delay(EXIT_WINDOW_MILLIS)
        exitArmed = false
    }

    /*
     * Back walks to the first tab, and then takes two presses to leave.
     *
     * **Leaving used to mean falling through to the system**, which *backgrounds* an activity
     * rather than finishing it. The process survived, the chosen profile survived with it, and
     * the next launch resumed straight into somebody else's favourites — which is the reported
     * half: "so I can pick profile again". [onExit] is what makes leaving mean leaving.
     *
     * Two presses rather than one, because back is also how a viewer walks out of everything
     * else, and a stray press that closes the app is the one mistake a television app cannot
     * let somebody make. Two presses rather than a dialog because this app has none, and a first
     * modal on the way out would be a poor place to grow one.
     */
    /*
     * The bar as this viewer has arranged it (`029` #5).
     *
     * Read here rather than passed down from [TvApp], because the shell is the only thing that
     * draws a bar — and it follows the active profile, so handing the remote to somebody else
     * redraws the tabs along with their favourites.
     */
    val settings: PlayerSettingsRepository = koinInject()
    val hiddenTabs by settings.hiddenTabs.collectAsStateWithLifecycle(emptySet())
    val tabs = remember(hiddenTabs) { TvTab.visible(hiddenTabs) }

    /*
     * Off a tab that has just been switched off.
     *
     * Hiding the tab you are standing on is the one way to be left looking at a screen with no
     * way back to it, and it is a press away on the settings screen. Home is where it lands
     * because Home cannot be hidden — see `TvTab.tab`.
     */
    LaunchedEffect(tabs) {
        if (TvTab.entries[selectedTab] !in tabs) onSelectTab(TvTab.FOR_YOU.ordinal)
    }

    BackHandler {
        when (tvBackAction(TvBackState(selectedTab, exitArmed))) {
            TvBackAction.GoToHome -> {
                onSelectTab(TvTab.FOR_YOU.ordinal)
                // The bar is already placed here — this is a press, not a first composition — so
                // one ask is enough and there is no coroutine to insist from.
                barFocusRequester.tryRequestFocus()
                exitArmed = false
            }

            TvBackAction.ArmExit -> exitArmed = true

            TvBackAction.Exit -> onExit()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isForYou) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(contentFocusRequester)
                    .focusGroup(),
            ) {
                tabState.SaveableStateProvider(TvTab.FOR_YOU) {
                    TvForYouScreen(
                        onPlay = { items, index -> onOpen(items, index, WatchOrigin.ROW) },
                        onPick = onPick,
                    )
                }
            }

            TvTopBar(
                tabs = tabs,
                selectedTab = selectedTab,
                onSelect = onSelectTab,
                focusRequester = barFocusRequester,
                onEnterContent = { contentFocusRequester.tryRequestFocus() },
                onOpenSettings = onOpenSettings,
                onSwitchProfile = onSwitchProfile,
                activeProfileName = activeProfileName,
                activeProfileAvatar = activeProfileAvatar,
            )
        } else {
            /*
             * The focused title's picture, in the screen's top right-hand corner, under the bar.
             *
             * Drawn here rather than in the catalogue's banner because only the shell's box is
             * the whole screen: inside the banner the picture had four edges to fade, and a
             * rectangle faded on four sides still reads as a rectangle. Here two of its sides are
             * the screen's own edges and the bar's dark gradient lies over its top. Only Movies
             * and Series report one; every other tab leaves it empty, and it fades away.
             */
            var backdrop by remember { mutableStateOf(emptyList<String>()) }
            val backdropSink = remember { { candidates: List<String> -> backdrop = candidates } }
            TvBackdrop(candidates = { backdrop })

            Column(modifier = Modifier.fillMaxSize()) {
                TvTopBar(
                    tabs = tabs,
                    selectedTab = selectedTab,
                    onSelect = onSelectTab,
                    focusRequester = barFocusRequester,
                    onEnterContent = { contentFocusRequester.tryRequestFocus() },
                    onOpenSettings = onOpenSettings,
                    onSwitchProfile = onSwitchProfile,
                    activeProfileName = activeProfileName,
                    activeProfileAvatar = activeProfileAvatar,
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = SCREEN_PADDING, end = SCREEN_PADDING, bottom = SCREEN_PADDING)
                        .focusRequester(contentFocusRequester)
                        .focusGroup(),
                ) {
                    tabState.SaveableStateProvider(TvTab.entries[selectedTab]) {
                        CompositionLocalProvider(LocalBackdropSink provides backdropSink) {
                            TvTabContent(TvTab.entries[selectedTab], onOpen, onOpenChannel)
                        }
                    }
                }
            }
        }

        /*
         * "Press back again to close", along the bottom.
         *
         * A line rather than a dialog, because this app has none and the way out is a poor place
         * to grow the first one. A line rather than a `Toast`, because a toast on a television is
         * a phone-sized rectangle in a corner of a three-metre screen, drawn by the system in the
         * system's own type at the system's own size.
         *
         * It takes no focus and no space: the shell underneath is laid out exactly as it is
         * without it, so arming the exit cannot move anything the viewer was looking at.
         */
        if (exitArmed) {
            Text(
                text = stringResource(R.string.tv_back_again_to_close),
                color = Color.White.copy(alpha = EXIT_NOTICE_ALPHA),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = SCREEN_PADDING),
            )
        }
    }
}

/** What sits under the bar on every tab but Home. Its own function so [TvShell] stays readable. */
@Composable
private fun TvTabContent(
    tab: TvTab,
    onOpen: (List<Channel>, Int, WatchOrigin) -> Unit,
    onOpenChannel: (Channel) -> Unit,
) {
    when (tab) {
        TvTab.SEARCH -> TvSearchScreen(
            onOpen = { items, index -> onOpen(items, index, WatchOrigin.SEARCH) },
        )

        TvTab.LIVE -> TvLiveScreen(
            onPlay = { items, index -> onOpen(items, index, WatchOrigin.ROW) },
        )

        TvTab.MOVIES -> TvPosterRows(
            kind = MediaKind.VOD,
            onPlay = { items, index -> onOpen(items, index, WatchOrigin.ROW) },
            onResume = onOpenChannel,
        )

        TvTab.SERIES -> TvPosterRows(
            kind = MediaKind.SERIES,
            onPlay = { items, index -> onOpen(items, index, WatchOrigin.ROW) },
            onResume = onOpenChannel,
        )

        TvTab.MY_LIST -> TvMyListScreen(
            onOpen = { items, index, section ->
                // Choosing from among one's favourites says more than choosing off a shelf does. Opening
                // something on Watched is not that choice, whatever else the title is.
                val origin = if (section == MyListSection.FAVOURITES) WatchOrigin.FAVOURITE else WatchOrigin.ROW
                onOpen(items, index, origin)
            },
        )

        TvTab.FOR_YOU -> Unit
    }
}

/**
 * The one key the shell's saved state is filed under.
 *
 * There is only ever one shell, so the key names nothing a viewer can see — it exists because a
 * holder files state by key and something has to be written there.
 */
private const val SHELL_STATE_KEY = "shell"

/** Less than a page's own margin, above and below: the card is given the difference. */
private val PICK_PADDING = 27.dp

/** Long enough to find the button again, short enough that a stray press cannot close it later. */
private const val EXIT_WINDOW_MILLIS = 3_000L

/** Legible from a sofa, and quieter than anything the viewer came here to look at. */
private const val EXIT_NOTICE_ALPHA = 0.75f

/**
 * The lockup, then the tabs as words, with a soft pill under the selected one.
 *
 * Words because a bar of words needs no legend, and one pill because the selection is a place the
 * remote is, not a state each label has. See [TvBarTabs].
 * **The bar is one focus target, not five.** Moving left and right along it still switches
 * tab immediately, which is the Google TV feel this was always after, but the switch is
 * driven by the key press rather than by which label happens to hold focus.
 *
 * That distinction is the whole bug this shape exists to prevent. With a focusable per tab
 * and selection following focus, *any* event that destroyed the focused element inside the
 * content below — opening the add-source form, the refresh spinner appearing, a list
 * emptying — left Compose with no focus target, so it fell back to the first focusable in
 * the tree, which was a tab, which selected itself and threw the viewer onto another
 * screen. Content could silently change which tab you were on. Now it cannot: nothing but a
 * key press on this bar moves the selection.
 */
@Composable
internal fun TvTopBar(
    /**
     * The tabs this viewer has left switched on, in bar order (`029` #5).
     *
     * The bar's cursor is a position in *this* list, not an ordinal in `TvTab`. Those are the
     * same number only while nothing is hidden, and conflating them is how a bar with Live
     * switched off would move the selection onto Live anyway — the shell then draws a tab the
     * viewer cannot see and cannot get back to. Everything the bar reports is translated back
     * into an ordinal before it leaves.
     */
    tabs: List<TvTab>,
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    focusRequester: FocusRequester,
    onEnterContent: () -> Unit,
    onOpenSettings: () -> Unit,
    onSwitchProfile: () -> Unit,
    activeProfileName: String?,
    activeProfileAvatar: String?,
) {
    // The state itself and not `collectIsFocusedAsState`, which is told of it by an event. Android gives a new bar the
    // focus while it takes the old one away, before anything here is listening, and Home's bar then had the remote
    // and did not show it (`BUG-125`).
    var isFocused by remember { mutableStateOf(false) }
    val direction = LocalLayoutDirection.current
    val lastIndex = tabs.lastIndex

    // Where the cursor sits along the bar. Coerced rather than trusted: for the one frame between
    // a tab being hidden and the shell moving off it, the selected tab is not in this list.
    val cursor = tabs.indexOfFirst { it.ordinal == selectedTab }.coerceAtLeast(0)

    /**
     * Whether the remote is resting on the settings icon rather than on a tab.
     *
     * The gear is a *position along this bar*, not a focusable of its own, for the same
     * reason the tabs are not: the bar is one focus target and moves by key press. Making
     * the icon separately focusable and handing focus across was tried and does not work —
     * the icon sits inside the bar's own focusable, so a focus search walks past it into
     * the content below, and the gear could not be reached by remote at all. That is half
     * of why #004 read as a missing screen when it was really an unreachable one.
     */
    var spot by remember { mutableStateOf(TvBarSpot.TABS) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.95f),
                        Color.Black.copy(alpha = 0.85f),
                        Color.Black.copy(alpha = 0.50f),
                        Color.Black.copy(alpha = 0.15f),
                        Color.Transparent,
                    ),
                ),
            )
            .padding(start = SCREEN_PADDING, end = SCREEN_PADDING, top = 20.dp, bottom = 32.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val key = event.key.alongTheRow(direction)
                    when (val action = tvBarAction(key, TvBarState(cursor, spot), lastIndex)) {
                        is TvBarAction.Move -> {
                            spot = action.state.spot
                            if (action.state.selectedTab != cursor) onSelect(tabs[action.state.selectedTab].ordinal)
                            true
                        }

                        TvBarAction.EnterContent -> {
                            spot = TvBarSpot.TABS
                            onEnterContent()
                            true
                        }

                        TvBarAction.OpenSettings -> {
                            onOpenSettings()
                            true
                        }

                        TvBarAction.SwitchProfile -> {
                            onSwitchProfile()
                            true
                        }

                        TvBarAction.Unhandled -> false
                    }
                }
                .onFocusChanged { isFocused = it.isFocused }
                .focusable(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            TvBarLockup()

            // Bright only when the bar holds the remote *and* the remote is on the tabs rather than
            // one of the icons past them. That is how a viewer tells where a press will land.
            TvBarTabs(
                tabs = tabs,
                selectedTab = selectedTab,
                isBarFocused = isFocused && spot == TvBarSpot.TABS,
                onTap = { tab ->
                    spot = TvBarSpot.TABS
                    onSelect(tab.ordinal)
                },
            )

            Spacer(modifier = Modifier.weight(1f))

            /*
             * The gear and the face, as one group.
             *
             * Their own row, because the bar spaces its children 28dp apart to separate five tab
             * labels — and a gap sized for words between two icons at the end of it left them
             * looking like two unrelated controls that happened to land near each other. Nested,
             * they are one child of that row and space themselves.
             */
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(BAR_ICON_GAP),
            ) {
                BarIcon(
                    icon = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.tv_settings),
                    isHighlighted = spot == TvBarSpot.GEAR && isFocused,
                    modifier = Modifier.onTap(onOpenSettings),
                )

                /*
                 * Who is watching, on the right of the gear.
                 *
                 * **Their own face rather than a generic figure**, which is the whole point of it
                 * being here: the one thing this control has to answer from across a room is "is
                 * this still mine", and a person-shaped outline answers that for nobody. It is the
                 * same `ProfileAvatar` the chooser draws, at a corner-control size, so the picture
                 * somebody picked when they made the profile is the one they see in the bar.
                 *
                 * Last along the bar, so it is one press further than Settings. Settings is where a
                 * viewer goes on purpose; this is where they go when the remote changes hands,
                 * which is rarer and is the one press nobody minds.
                 */
                BarProfile(
                    name = activeProfileName,
                    avatar = activeProfileAvatar,
                    isHighlighted = spot == TvBarSpot.PROFILE && isFocused,
                    modifier = Modifier.onTap(onSwitchProfile),
                )
            }
        }
    }
}

/**
 * The active profile's face, drawn as a bar control.
 *
 * Not focusable, for the same reason [BarIcon] is not: the bar above owns focus and decides where
 * along itself the remote is resting. The ring is how that answer is drawn here — a scale would
 * shift the two icons beside each other every time the remote moved between them.
 */
@Composable
private fun BarProfile(
    name: String?,
    avatar: String?,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .border(
                width = if (isHighlighted) 2.dp else 0.dp,
                color = if (isHighlighted) Color.White else Color.Transparent,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Null only in the frame between signing out and the chooser appearing. Nothing is drawn
        // then rather than a placeholder, because the bar is on its way off screen.
        if (name != null) {
            ProfileAvatar(
                name = name,
                avatar = avatar,
                size = BAR_AVATAR_SIZE,
                modifier = Modifier.alpha(if (isHighlighted) 1f else IDLE_ALPHA),
            )
        }
    }
}

@Composable
private fun BarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    // Not focusable, by design. The bar above owns focus and decides where along itself the
    // remote is resting; this only has to look like the answer.
    Box(
        modifier = modifier
            .size(40.dp)
            .background(
                color = if (isHighlighted) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                shape = RoundedCornerShape(20.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White.copy(alpha = if (isHighlighted) 1f else IDLE_ALPHA),
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Overscan margin. Televisions crop the edges of the frame, and many still do. */
private val SCREEN_PADDING = 48.dp
private const val IDLE_ALPHA = 0.55f

/** Close enough that the gear and the face read as one group at the end of the bar. */
private val BAR_ICON_GAP = 8.dp

/** Smaller than the 40dp control around it, so the highlight ring has somewhere to be drawn. */
private val BAR_AVATAR_SIZE = 32.dp
