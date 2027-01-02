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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.quiblo.core.data.ApplicationScope
import dev.quiblo.core.data.AttachResult
import dev.quiblo.core.data.ChannelRepository
import dev.quiblo.core.data.PlayerSettingsRepository
import dev.quiblo.core.data.ProviderSubtitleResult
import dev.quiblo.core.data.SubtitleRepository
import dev.quiblo.core.data.WatchEventRepository
import dev.quiblo.core.data.WatchHistoryRepository
import dev.quiblo.core.data.WatchedRepository
import dev.quiblo.core.data.diagnostics.PlaybackDiagnoser
import dev.quiblo.core.media.PlayableItem
import dev.quiblo.core.media.PlaybackDiagnostics
import dev.quiblo.core.media.PlaybackState
import dev.quiblo.core.media.PlaybackStatus
import dev.quiblo.core.media.PlayerController
import dev.quiblo.core.model.AspectRatioMode
import dev.quiblo.core.model.Channel
import dev.quiblo.core.model.HistoryEntry
import dev.quiblo.core.model.MediaKind
import dev.quiblo.core.model.PlayerSettings
import dev.quiblo.core.model.SubtitleOrigin
import dev.quiblo.core.model.SubtitleStyle
import dev.quiblo.core.model.WatchOrigin
import dev.quiblo.source.api.SeriesDetailsResult
import dev.quiblo.source.api.VodDetailsResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Owns the player for one playback session.
 *
 * The controller is released in [onCleared], so leaving the screen frees the decoder
 * rather than leaving it running behind the browse UI (AC-PLAY-09).
 *
 * Note what this class does not import: nothing from Media3 or ExoPlayer. It talks only
 * to [PlayerController] (docs/FREEZE.md §4.4).
 */
// Eight collaborators. The seventh is the watch log — a different question from the resume
// point beside it: one is "where was I", the other is "what did I choose, and how often". Merging
// them into one repository would put two tables with two lifetimes behind one name.
//
// And one function per thing a screen does to a playback session — load, the transport, tracks, the
// three lifecycle moments (`BUG-037`). Splitting them across classes would give the two apps two
// objects to keep in step for one session.
@Suppress("LongParameterList", "TooManyFunctions")
class PlayerViewModel(
    private val controller: PlayerController,
    private val channelRepository: ChannelRepository,
    private val historyRepository: WatchHistoryRepository,
    private val subtitleRepository: SubtitleRepository,
    private val settingsRepository: PlayerSettingsRepository,
    /**
     * Where the resume point is written, and deliberately not [viewModelScope].
     *
     * On the phone this ViewModel belongs to its navigation entry, so the back press that makes a
     * resume point worth writing is the same event that cancels the coroutine writing it. See
     * [ApplicationScope].
     */
    private val applicationScope: ApplicationScope,
    private val watchEvents: WatchEventRepository,
    /** Where a series goes when its last episode ends (`FEAT-054`). A film goes there by itself. */
    private val watched: WatchedRepository,
    /** Explains a failure: whose side it is on (`FEAT-035`). */
    private val diagnoser: PlaybackDiagnoser,
) : ViewModel() {

    /** Whether this sitting has already been written down. See [recordOccasion]. */
    private var recorded = false

    /** Whether [onStopped] let go of a live channel that [onStarted] should pick up again. */
    private var stoppedLive = false

    /**
     * Which sitting this is: one per [load], and one more each time the screen is left.
     *
     * **A film backed out of while it was still opening started playing behind the catalogue
     * (`BUG-070`).** Opening is a coroutine — the row, the account's URL, the panel's subtitle
     * list, which for a film is a request — and on the television this ViewModel outlives the
     * screen, so nothing stopped that coroutine when the viewer pressed back. It finished a second
     * later, handed its item to an engine [onLeft] had just emptied, and the film played with no
     * screen to stop it from.
     *
     * Everything that prepares the engine after a suspension — opening, and the three subtitle
     * paths that restart a film — remembers the number it started under and prepares only if it is
     * still the number. See [prepare].
     */
    private var sitting = 0

    /** The channel on the screen. Null for a film or an episode, and while a channel is still being looked up. */
    private val channelOnScreen = MutableStateFlow<Channel?>(null)

    /** Whether the channel on the screen is a favourite (`BUG-147`). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val isFavoriteChannel: StateFlow<Boolean> = channelOnScreen
        .flatMapLatest { channel -> channel?.let(channelRepository::observeIsFavorite) ?: flowOf(false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    /** Keeps the channel on the screen, or lets go of it. Nothing until it is known which channel that is. */
    fun toggleFavoriteChannel() {
        val channel = channelOnScreen.value ?: return
        viewModelScope.launch { channelRepository.toggleFavorite(channel) }
    }

    /** The opening in flight, so that leaving or choosing something else stops its requests too. */
    private var loadJob: Job? = null

    /**
     * Whether the screen is in front of somebody. Set by [onStopped] and [onStarted].
     *
     * The same fault from the other direction: Home pressed while a film was opening paused an
     * engine that had nothing in it yet, and the film then started in the background. [prepare]
     * waits here instead.
     */
    private val inForeground = MutableStateFlow(true)

    val state: StateFlow<PlaybackState> = controller.state

    private val _diagnosis = MutableStateFlow<DiagnosisState>(DiagnosisState.None)

    /**
     * Why the current failure happened, once that is known (`FEAT-035`).
     *
     * [DiagnosisState.None] while nothing has failed. The error screen does not wait for this: it
     * appears when playback fails, says "checking why", and updates in place.
     */
    val diagnosis: StateFlow<DiagnosisState> = _diagnosis.asStateFlow()

    private var diagnosisJob: Job? = null

    /**
     * The persisted tuning, pushed into the engine as it changes.
     *
     * The UI needs it too — the skip buttons are labelled with the interval — so this is
     * one flow feeding both rather than the screen reading the store separately and the
     * two drifting apart.
     */
    val settings: StateFlow<PlayerSettings> = settingsRepository.settings
        .onEach(controller::applySettings)
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerSettings())

    /**
     * How the video is fitted to the screen.
     *
     * Deliberately not persisted. It is a response to how one particular stream is framed —
     * a 4:3 channel pillarboxed inside a 16:9 transport, say — so carrying the choice over
     * to the next channel would be wrong more often than right.
     */
    private val _aspectRatioMode = MutableStateFlow(AspectRatioMode.FIT)
    val aspectRatioMode: StateFlow<AspectRatioMode> = _aspectRatioMode.asStateFlow()

    /**
     * The playback key of whatever [load] last accepted.
     *
     * The identity of *what is playing*, not of the row it came from. The guard used to be a
     * channel id plus "and no custom URL", which meant it stopped guarding for the one case
     * that needs it most: an episode is always played with a custom URL, so re-entering the
     * screen — a configuration change the activity does not declare, a restore after process
     * death, navigating back into the player — re-ran [load] and restarted the episode from
     * the position it originally opened at, discarding both the viewer's progress and any
     * subtitle they had attached. A key covers both cases, because a plain channel's key is
     * its stable key and an episode's is its URL.
     */
    private var loadedRequest: LoadRequest? = null

    /**
     * What identifies one request to play something.
     *
     * All three parts matter. The channel is the row; the custom URL is which episode of it, if
     * any; and the start position is what separates "Resume" from "Start from beginning" for the
     * same item. Every one of them is a navigation argument, so this value is stable across a
     * screen being recreated and different whenever the viewer actually asked for something else.
     */
    private data class LoadRequest(
        val channelId: Long,
        val customUrl: String?,
        val startPositionMillis: Long?,
    )

    /**
     * What was last handed to the engine.
     *
     * Kept because attaching a subtitle file means preparing the same item again with one more
     * track on it, and the alternative — reconstructing it from the arguments [load] was called
     * with — is a second copy of that construction waiting to drift from the first.
     */
    private var prepared: PlayableItem? = null

    /**
     * The outcome of the last attempt to attach a subtitle file, for the screen to say something
     * about. Null once it has been said.
     */
    private val _subtitleNotice = MutableStateFlow<SubtitleNotice?>(null)
    val subtitleNotice: StateFlow<SubtitleNotice?> = _subtitleNotice.asStateFlow()

    /** The panel's subtitles for what is playing, not yet fetched (`BUG-045`). */
    private val _offeredSubtitles = MutableStateFlow<List<OfferedSubtitle>>(emptyList())
    val offeredSubtitles: StateFlow<List<OfferedSubtitle>> = _offeredSubtitles.asStateFlow()

    /**
     * What is playing, in the terms history is recorded in.
     *
     * Held here rather than read back at save time because saving happens on the way out,
     * when the screen is already going and a database read racing teardown is the kind of
     * thing that silently loses the last position of every session.
     */
    private var playing: PlayingItem? = null

    /**
     * The item being played, described well enough to write a history row.
     *
     * @property seriesStableKey set only for an episode, whose own identity is its stream
     *   URL and which therefore has no row of its own to be looked up from.
     */
    private data class PlayingItem(
        val sourceId: Long,
        val kind: MediaKind,
        val title: String,
        val artworkUrl: String?,
        val seriesStableKey: String? = null,
        val seasonNumber: Int? = null,
        val episodeNumber: Int? = null,
        /** The series this is an episode of, or null. */
        val series: Channel? = null,
        /** Where the viewer was when they chose it. */
        val chosenFrom: WatchOrigin = WatchOrigin.ROW,
    )

    fun cycleAspectRatio() {
        val modes = AspectRatioMode.entries
        _aspectRatioMode.value = modes[(_aspectRatioMode.value.ordinal + 1) % modes.size]
    }

    private val _diagnosticsVisible = MutableStateFlow(false)

    /** Whether the playback info overlay is open (`FEAT-040`). Held here so a rotation keeps it. */
    val diagnosticsVisible: StateFlow<Boolean> = _diagnosticsVisible.asStateFlow()

    /** What the overlay shows; null while it is shut, because nothing is sampled then. */
    val diagnostics: StateFlow<PlaybackDiagnostics?> = controller.diagnostics

    fun toggleDiagnostics() {
        val open = !_diagnosticsVisible.value
        _diagnosticsVisible.value = open
        controller.setDiagnosticsEnabled(open)
    }

    /** Skips by the configured interval, clamped so a rewind cannot run past the start. */
    fun skipBy(direction: Int) {
        val delta = settings.value.seekInterval.millis * direction
        controller.seekTo((state.value.positionMillis + delta).coerceAtLeast(0L))
    }

    /**
     * Loads the channel with [channelId] if it is not already loaded, or prepares custom stream details.
     *
     * Guarded so a recomposition, or a rotation that re-runs the effect, does not restart
     * a stream that is already playing (AC-PLAY-07). The guard is on the whole request — see
     * [LoadRequest] — because guarding on the channel id alone silently exempted every episode.
     */
    @Suppress("LongParameterList")
    fun load(
        channelId: Long,
        customUrl: String? = null,
        customTitle: String? = null,
        startPositionMillis: Long? = null,
        /** Where the viewer was when they chose this. Recorded once, when playback ends. */
        origin: WatchOrigin = WatchOrigin.ROW,
        /**
         * Which episode this is, when it is one.
         *
         * Carried from the series screen rather than derived here, because an episode's
         * stream URL says nothing about where it sits in a run and the player never sees
         * the episode list it came from.
         */
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        /**
         * Whether this screen opened the title before, in a process the system has since closed.
         *
         * [startPositionMillis] is then where the viewer began and no longer where they are. See
         * [startPosition].
         */
        isRestored: Boolean = false,
    ) {
        val request = LoadRequest(channelId, customUrl, startPositionMillis)
        if (loadedRequest == request) return
        // One title straight after another, as the next episode is: nothing stops in between, so this is
        // where the one before is written down (`BUG-134`).
        if (loadedRequest != null) {
            rememberPosition()
            recordOccasion()
        }
        loadedRequest = request
        stoppedLive = false
        _offeredSubtitles.value = emptyList()
        channelOnScreen.value = null

        // The newest choice is the only one that may play. Two channels pressed in quick
        // succession used to race, and the slower answer won whichever it belonged to.
        val sitting = ++sitting
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val channel = channelRepository.findById(channelId) ?: return@launch
            channelOnScreen.value = channel.takeIf { it.kind == MediaKind.LIVE }
            // What is stored is a reference; the URL - with an Xtream account's credentials in it - is built
            // now and kept only in memory (`BUG-041`).
            val playUrl = channelRepository.playbackUrl(channel.sourceId, customUrl ?: channel.streamUrl)
            val playTitle = customTitle ?: channel.name
            val isEpisode = customUrl != null && channel.kind == MediaKind.SERIES
            val opening = PlayingItem(
                sourceId = channel.sourceId,
                kind = channel.kind,
                // The series' name, not the episode's: history lists titles, and the
                // episode is named by its season and number underneath.
                title = channel.name,
                artworkUrl = channel.logoUrl,
                seriesStableKey = channel.stableKey.takeIf { isEpisode },
                seasonNumber = seasonNumber.takeIf { isEpisode },
                episodeNumber = episodeNumber.takeIf { isEpisode },
                series = channel.takeIf { isEpisode },
                chosenFrom = origin,
            )
            val playbackKey = customUrl ?: channel.stableKey
            // Beside the opening rather than before it (`BUG-072`): this is a request to the panel, and
            // a film must not wait for a menu nobody has opened. Cancelled with the opening.
            launch { _offeredSubtitles.value = offeredSubtitlesFor(channel.kind, channelId) }
            prepare(
                PlayableItem(
                    id = playbackKey,
                    title = playTitle,
                    url = playUrl,
                    isLive = channel.kind == MediaKind.LIVE,
                    startPositionMillis = startPosition(channel, playbackKey, startPositionMillis, isRestored),
                    // Only the viewer's own, which are local files. The panel's are offered in the
                    // menu and fetched when chosen (`BUG-045`).
                    subtitles = subtitleRepository.forTitle(channel.sourceId, playbackKey),
                ),
                sitting,
                opening,
            )
        }
    }

    /**
     * Where to start [channel], or the episode of it that [playbackKey] names.
     *
     * An explicit position wins over the saved one, which is what makes "Start from beginning"
     * different from "Resume" for an item that has a resume point. Live has no meaningful position
     * either way.
     *
     * **Unless this screen is being put back (`BUG-100`).** The system closes an app left in the
     * background and rebuilds its screens from what they were opened with, so a film resumed at ten
     * minutes and watched to fifty was handed ten again. It played from there, and ten seconds later
     * that was the place written down. What was saved is the later of the two facts, and it wins.
     */
    private suspend fun startPosition(
        channel: Channel,
        playbackKey: String,
        asked: Long?,
        isRestored: Boolean,
    ): Long {
        if (channel.kind == MediaKind.LIVE) return 0L
        if (asked != null && !isRestored) return asked
        val saved = historyRepository.resumePosition(channel.sourceId, playbackKey)
        return saved.takeIf { it > 0L } ?: asked ?: 0L
    }

    /**
     * The subtitles the panel lists for this title, as offers for the menu (INC-F10, `BUG-045`).
     *
     * **The details call is made for a film and for nothing else.** It is one request, on an
     * explicit press of play rather than on a scroll, and it is usually already cached by the
     * screen the viewer pressed play from. Live has no details call at all, and an episode's
     * subtitles are not something `get_series_info` carries.
     */
    private suspend fun offeredSubtitlesFor(kind: MediaKind, channelId: Long): List<OfferedSubtitle> {
        if (kind != MediaKind.VOD) return emptyList()
        return (channelRepository.getVodDetails(channelId) as? VodDetailsResult.Success)
            ?.details
            ?.subtitles
            .orEmpty()
            .mapIndexed { index, subtitle -> OfferedSubtitle("$OFFERED_SUBTITLE_PREFIX$index", subtitle) }
    }

    /**
     * Fetches a subtitle the panel offers and restarts the film with it showing (`BUG-045`).
     *
     * The film keeps playing while it is fetched. A copy that arrives is added to the item, which
     * is prepared again at the moment the viewer is at — the only way to add a track to a media
     * item — with the new one selected, since that is what they chose. One that does not arrive
     * is marked in the menu and said so, and the film is never touched.
     */
    private fun showOfferedSubtitle(id: String) {
        val offer = _offeredSubtitles.value.firstOrNull { it.id == id } ?: return
        if (offer.status == OfferedSubtitleStatus.FETCHING) return
        val itemId = prepared?.id ?: return
        setOfferStatus(id, OfferedSubtitleStatus.FETCHING)

        val sitting = sitting
        viewModelScope.launch {
            val result = subtitleRepository.fetchProviderSubtitle(offer.subtitle)
            // Another title may have been opened while this one's subtitle was on its way.
            val item = prepared?.takeIf { it.id == itemId } ?: return@launch
            when (result) {
                is ProviderSubtitleResult.Fetched -> {
                    _offeredSubtitles.value = _offeredSubtitles.value.filterNot { it.id == id }
                    prepare(
                        item.copy(
                            subtitles = item.subtitles.map { it.copy(selectOnStart = false) } +
                                result.subtitle.copy(selectOnStart = true),
                            startPositionMillis = placeIn(item),
                        ),
                        sitting,
                    )
                }

                ProviderSubtitleResult.Unavailable -> {
                    setOfferStatus(id, OfferedSubtitleStatus.UNAVAILABLE)
                    _subtitleNotice.value = SubtitleNotice.SUBTITLE_FAILED
                }
            }
        }
    }

    /**
     * Where [item] carries on from when it is prepared again for a subtitle.
     *
     * The engine says 0:00 until it has played something. Taken at its word, a subtitle chosen while a
     * film was still opening sent it from where the viewer had left it to the beginning, and that was
     * then written down as their place (`BUG-106`). Until it has played, the place is the one it was asked to
     * start at.
     */
    private fun placeIn(item: PlayableItem): Long = state.value.let { now ->
        if (now.positionMillis > 0L || now.loadTimeMillis > 0L) now.positionMillis else item.startPositionMillis
    }

    private fun setOfferStatus(id: String, status: OfferedSubtitleStatus) {
        _offeredSubtitles.value = _offeredSubtitles.value.map { if (it.id == id) it.copy(status = status) else it }
    }

    /**
     * Copies the file at [pickedUri] into the app and restarts this item with it loaded.
     *
     * A restart, because a subtitle track cannot be added to something already playing: the
     * engine takes them as part of the media item. It resumes at the position it was at, so what
     * a viewer sees is a moment of buffering rather than a film starting again.
     */
    fun attachSubtitleFile(pickedUri: String) {
        val item = prepared ?: return
        val sourceId = playing?.sourceId ?: return
        val sitting = sitting
        viewModelScope.launch {
            when (val result = subtitleRepository.attach(sourceId, item.id, pickedUri)) {
                is AttachResult.Attached -> {
                    prepare(
                        item.copy(
                            subtitles = item.subtitles.filterNot { it.origin == SubtitleOrigin.PICKED } +
                                result.subtitle,
                            startPositionMillis = placeIn(item),
                        ),
                        sitting,
                    )
                    _subtitleNotice.value = SubtitleNotice.ATTACHED
                }

                AttachResult.NotSubtitles -> _subtitleNotice.value = SubtitleNotice.NOT_SUBTITLES
                AttachResult.TooLarge -> _subtitleNotice.value = SubtitleNotice.TOO_LARGE
                AttachResult.Unreadable -> _subtitleNotice.value = SubtitleNotice.UNREADABLE
            }
        }
    }

    /** Forgets the picked file and restarts without it. The panel's own subtitles stay. */
    fun detachSubtitleFile() {
        val item = prepared ?: return
        val sourceId = playing?.sourceId ?: return
        val sitting = sitting
        viewModelScope.launch {
            subtitleRepository.detach(sourceId, item.id)
            prepare(
                item.copy(
                    subtitles = item.subtitles.filterNot { it.origin == SubtitleOrigin.PICKED },
                    startPositionMillis = placeIn(item),
                ),
                sitting,
            )
        }
    }

    /**
     * Says something about subtitles, or stops saying it.
     *
     * One method for both because the screen does both from the same place: it shows what came
     * back, waits, and clears it. [SubtitleNotice.NO_PICKER] is set from the screen rather than
     * from here, because the absence of a file picker is something only the screen can discover.
     */
    fun showSubtitleNotice(notice: SubtitleNotice?) {
        _subtitleNotice.value = notice
    }

    /**
     * How subtitles are drawn, pushed at the renderer as it changes (INC-F11).
     *
     * Eager, and separate from [settings], because this one has to reach the view the moment it
     * is edited — the viewer is looking at the effect while they choose it.
     */
    val subtitleStyle: StateFlow<SubtitleStyle> = settingsRepository.subtitleStyle
        .onEach(controller::applySubtitleStyle)
        .stateIn(viewModelScope, SharingStarted.Eagerly, SubtitleStyle())

    /**
     * Whether the player lights its black bars with the colours of the picture.
     *
     * On unless switched off, and the default here matches the store's rather than restating it
     * as `false` — a screen that starts with the feature off and turns it on a frame later is a
     * flash of black bars at the start of every film.
     *
     * Off means the surface is never sampled at all. Same rule as the live-in-search switch: a
     * feature switched off does not do its work and throw the answer away.
     */
    val ambientPlayer: StateFlow<Boolean> = settingsRepository.ambientPlayer
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Whether the television matches its refresh rate to the film's (`FEAT-041`). */
    val matchFrameRate: StateFlow<Boolean> = settingsRepository.matchFrameRate
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /**
     * Hands [item] to the engine — if the viewer is still there to watch it (`BUG-070`).
     *
     * Every caller reaches this after waiting on something: a database, a keystore, a panel. The
     * engine starts playing the moment it is prepared, so what is checked here is whether the
     * wait changed the answer. A screen in the background is waited for, because that viewer is
     * coming back to this title. A screen that was left, or a title that was replaced by another
     * choice, is not: [startedIn] is no longer the [sitting], and nothing is prepared at all.
     *
     * Checked after the wait rather than before it, since leaving is one of the things that can
     * happen while waiting.
     *
     * @param opening what [item] is, when it is another title than the one before. It becomes what is
     *   [playing] here and not a line sooner: until now the engine has the one before, and its place
     *   would be written down under this one's name (`BUG-134`).
     */
    private suspend fun prepare(item: PlayableItem, startedIn: Int, opening: PlayingItem? = null) {
        inForeground.first { it }
        if (startedIn != sitting) return
        if (opening != null) {
            playing = opening
            recorded = false
        }
        prepared = item
        controller.prepare(item)
    }

    fun togglePlayPause() {
        if (state.value.isPlayingOrStarting) controller.pause() else controller.play()
    }

    fun seekTo(positionMillis: Long) = controller.seekTo(positionMillis)

    fun retry() = controller.retry()

    /**
     * Selects whichever kind the menu asked for.
     *
     * One entry point rather than a `when` at each call site: both apps draw the same menu and
     * would otherwise each write the same two-branch mapping, which is how the two frontends
     * come to disagree about a thing neither of them decided. It is also the only entry point —
     * the per-kind methods this replaced had no caller outside it.
     */
    fun selectTrack(kind: TrackMenuKind, trackId: String?) {
        when (kind) {
            TrackMenuKind.AUDIO -> controller.selectAudioTrack(trackId)
            TrackMenuKind.SUBTITLES ->
                if (trackId != null && isOfferedSubtitleId(trackId)) {
                    showOfferedSubtitle(trackId)
                } else {
                    controller.selectTextTrack(trackId)
                }
            TrackMenuKind.SUBTITLE_SIZE,
            TrackMenuKind.SUBTITLE_TEXT_COLOUR,
            TrackMenuKind.SUBTITLE_BACKGROUND,
            -> changeSubtitleStyle(kind, trackId)
        }
    }

    /**
     * Applies one appearance choice (INC-F11).
     *
     * The mapping itself is [withChoice] — a plain function, tested as one, because which row
     * changes what is the whole of this feature's behaviour and none of it needs a player.
     */
    private fun changeSubtitleStyle(kind: TrackMenuKind, id: String?) {
        val next = subtitleStyle.value.withChoice(kind, id) ?: return
        viewModelScope.launch { settingsRepository.setSubtitleStyle(next) }
    }

    fun controllerHandle(): PlayerController = controller

    /**
     * Stops playback when the screen leaves the foreground, so no audio leaks.
     *
     * **A live channel is stopped, not paused (`BUG-037`).** A paused engine keeps reading to fill
     * its buffer, so a paused channel went on holding one of the account's connections for as long
     * as the app sat in the background or the television was on another input. On an account
     * allowed one screen, that is the screen: the next device was refused, and so was this one
     * after a channel change. And there is nothing to resume a live channel *to* — coming back to a
     * stale buffer of a broadcast that has moved on only fails. [onStarted] starts it again, live.
     *
     * A film or an episode is paused as before: it has a position worth keeping, and a buffer worth
     * keeping with it.
     */
    fun onStopped() {
        inForeground.value = false
        if (isLive()) {
            controller.stop()
            stoppedLive = true
        } else {
            controller.pause()
        }
        rememberPosition()
        recordOccasion()
    }

    /** Back in the foreground: a live channel [onStopped] let go of is picked up again, at live. */
    fun onStarted() {
        inForeground.value = true
        if (!stoppedLive) return
        stoppedLive = false
        controller.retry()
    }

    /**
     * The viewer has left the player screen, and the ViewModel outlives it (the television's).
     *
     * Like [onStopped], except that nothing is restarted on the way back in: a live channel is
     * forgotten as well as stopped, so choosing the same channel again loads it afresh instead of
     * finding it already "loaded" and stopped (`BUG-037`).
     *
     * **A film or an episode lets go of the whole engine (`BUG-064`).** It used to be paused, and
     * the paused engine — its hardware decoder, its buffer, still filling — was the one the next
     * film played on. On a MediaTek television that second film dropped one frame in five from the
     * first second to the last, until the process was killed; the first film after a fresh start
     * never did. The place is written down first, so Resume still finds it.
     */
    fun onLeft() {
        // First, so that nothing still on its way can start what is being stopped below: an
        // opening that had not finished, a subtitle that had not arrived (`BUG-070`).
        sitting++
        loadJob?.cancel()
        prepared = null
        // Nobody is watching this ViewModel's lifecycle any more. The next screen says where it is.
        inForeground.value = true
        rememberPosition()
        recordOccasion()
        if (isLive()) {
            controller.stop()
            stoppedLive = false
        } else {
            controller.discardEngine()
        }
        loadedRequest = null
    }

    private fun isLive(): Boolean = state.value.item?.isLive == true

    override fun onCleared() {
        rememberPosition()
        recordOccasion()
        controller.release()
        super.onCleared()
    }

    /**
     * Writes down that this was watched, once per sitting.
     *
     * **Once**, which is what makes "how many times" mean how many times rather than how long: a
     * row per position write would turn a two-hour film into seven hundred viewings. The guard is
     * cleared by [load], so opening the same title again tomorrow is a second occasion and opening
     * it twice in one screen's lifetime is not.
     *
     * Live is never recorded, for the same reason it is never given a resume point: a channel is
     * not something anybody continues, and a suggestion built from one would be a suggestion built
     * from what happened to be on.
     */
    @Suppress("ReturnCount")
    private fun recordOccasion() {
        if (recorded) return
        val current = state.value
        val item = current.item?.takeIf { !it.isLive } ?: return
        val playing = playing ?: return
        val fraction = if (current.durationMillis > 0L) {
            (current.positionMillis.toDouble() / current.durationMillis).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
        if (fraction <= 0.0 && current.positionMillis <= 0L) return

        recorded = true
        applicationScope.launch {
            watchEvents.record(
                sourceId = playing.sourceId,
                stableKey = item.id,
                kind = playing.kind,
                title = playing.title,
                fraction = fraction,
                origin = playing.chosenFrom,
            )
        }
    }

    /**
     * Persists the VOD resume point and the history entry beside it (AC-PLAY-03).
     *
     * Live has no meaningful position and is never recorded — a channel is not something
     * anyone continues, and putting one in "continue watching" would fill the row with
     * things that cannot be resumed.
     */
    private fun rememberPosition() {
        val entry = currentHistoryEntry() ?: return
        val series = playing?.series
        applicationScope.launch {
            historyRepository.saveProgress(entry)
            // After the place is written, so the mark is the later of the two and the series is behind them.
            if (entry.isFinished && series != null && endsSeries(series, entry.stableKey)) watched.add(entry)
        }
    }

    /**
     * Whether the episode that just ended is the last there is.
     *
     * The list the viewer chose it from, which is still in memory. Nothing is marked when there is none: a
     * series left in *Continue watching* can be marked by hand, and one marked by mistake disappears.
     */
    private suspend fun endsSeries(series: Channel, episodeKey: String): Boolean =
        (channelRepository.getSeriesDetails(series) as? SeriesDetailsResult.Success)
            ?.details?.isLastEpisode(episodeKey) == true

    /**
     * What is playing as a history entry, or null when there is nothing worth remembering.
     *
     * Null covers all three cases together — nothing loaded, a live channel, a position of
     * zero — because the caller's response to each is identical, and separating them would
     * imply an order of precedence that does not exist.
     */
    private fun currentHistoryEntry(): HistoryEntry? {
        val current = state.value
        val item = current.item?.takeIf { !it.isLive && current.positionMillis > 0L }
        val playing = playing
        if (item == null || playing == null) return null

        return HistoryEntry(
            stableKey = item.id,
            sourceId = playing.sourceId,
            kind = playing.kind,
            title = playing.title,
            artworkUrl = playing.artworkUrl,
            positionMillis = current.positionMillis,
            // Zero until the engine has read the container. A history tile draws no progress
            // bar rather than an empty one when that is all we have.
            durationMillis = current.durationMillis.coerceAtLeast(0L),
            seriesStableKey = playing.seriesStableKey,
            seasonNumber = playing.seasonNumber,
            episodeNumber = playing.episodeNumber,
        )
    }

    /*
     * A resume point every ten seconds of playback, rather than only when playback stops.
     *
     * Stop and dispose were the two moments a position was written, and both assume the app gets
     * to run afterwards. A process killed for memory while a film is paused, a television switched
     * off at the wall, a crash: each of those lost everything since the title was opened, which on
     * a two-hour film is up to two hours of "where was I".
     *
     * **Driven by the position rather than by a timer**, and that is the whole of why there is no
     * clock here. A ten-second timer keeps running while a film is paused, while a viewer reads a
     * description, and for as long as the screen exists — writing the same number to the database
     * over and over. Watching the position cross a ten-second boundary writes exactly when there
     * is something new to say and stops on its own when nothing is moving.
     *
     * `rememberPosition` returns immediately for live, for nothing loaded, and for a position
     * still at zero, so the first crossing of a fresh item costs nothing.
     *
     * **This block is last in the class, and that is load-bearing.** `viewModelScope` dispatches on
     * `Dispatchers.Main.immediate`, which on the main thread runs the body *now* rather than after
     * the constructor returns — so an `init` placed above a property it reads collects a null and
     * takes the app down the moment anything is played. It was placed above `state`, and it did.
     * Kotlin runs initialisers in declaration order; anything this touches has to be declared
     * before it. `PlayerStartsCollectingImmediatelyTest` is the guard, and it fails when this block
     * moves back up.
     */
    init {
        viewModelScope.launch {
            controller.state.map { it.positionMillis / PERSIST_INTERVAL_MILLIS }
                .distinctUntilChanged()
                .collect { rememberPosition() }
        }
        // Diagnosed once per failure: when the status becomes ERROR, and forgotten when it stops
        // being one — a retry, a new channel. Under the same ordering rule as the block above.
        viewModelScope.launch {
            controller.state.map { it.status == PlaybackStatus.ERROR }
                .distinctUntilChanged()
                .collect { failed -> if (failed) diagnose() else forgetDiagnosis() }
        }
        // A subtitle the engine could not load is switched off by the controller and the film carries
        // on (`BUG-045`); this is where the viewer is told why their subtitle went away.
        viewModelScope.launch {
            controller.state.map { it.subtitleDropped }
                .distinctUntilChanged()
                .collect { dropped -> if (dropped) _subtitleNotice.value = SubtitleNotice.SUBTITLE_FAILED }
        }
    }

    /**
     * Gathers the evidence for the failure on screen and asks for a verdict (`FEAT-035`).
     *
     * Runs only after the controller has given up — after its own retries — so a stream that
     * drops and recovers is never diagnosed at all.
     */
    private fun diagnose() {
        val evidence = state.value.streamEvidence() ?: return
        val item = prepared ?: return
        val playing = playing ?: return

        _diagnosis.value = DiagnosisState.Checking
        diagnosisJob?.cancel()
        diagnosisJob = viewModelScope.launch {
            _diagnosis.value = DiagnosisState.Ready(
                diagnoser.diagnose(
                    sourceId = playing.sourceId,
                    streamUrl = item.url,
                    title = item.title,
                    stream = evidence,
                ),
            )
        }
    }

    private fun forgetDiagnosis() {
        diagnosisJob?.cancel()
        _diagnosis.value = DiagnosisState.None
    }

    private companion object {
        /**
         * How often a position is written down while something is playing.
         *
         * Ten seconds of *playback*, not of wall clock: the position is what is watched, so a
         * paused film writes nothing and a film left open on a details screen writes nothing.
         * Ten is the most a viewer can lose to a process that never gets to run its shutdown, and
         * it is less than the time it takes to notice. The in-memory position already ticks every
         * 500ms; this is about how often it reaches the database.
         */
        const val PERSIST_INTERVAL_MILLIS = 10_000L
    }
}
