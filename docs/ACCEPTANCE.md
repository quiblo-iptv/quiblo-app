# Acceptance Criteria — Quiblo v1.0

Every criterion is binary: it passes or it does not. "Mostly works" is a fail.
IDs are stable — reference them in commits and issues (`fix: AC-PL-04 crash on BOM-prefixed M3U`).

---

## AC-PL — Playlist: M3U

| ID | Given / When / Then |
|---|---|
| AC-PL-01 | Given a valid remote M3U URL, when the user adds it, then channels appear grouped by `group-title` within 5s on a 10 Mbps connection. |
| AC-PL-02 | Given a local `.m3u`/`.m3u8` file picked via SAF, when imported, then it parses identically to the remote path. |
| AC-PL-03 | Given entries with `tvg-logo`, when the list renders, then logos load lazily and a placeholder shows on failure. Broken logos never block the row. |
| AC-PL-04 | Given a malformed playlist (UTF-8 BOM, CRLF, missing `#EXTM3U`, truncated final line, unescaped commas in the display name), when parsed, then valid entries load and invalid lines are skipped with a count surfaced to the user. No crash. |
| AC-PL-05 | Given a playlist of 20,000 entries, when opened, then the list scrolls at 60fps and initial render completes under 3s. |
| AC-PL-06 | Given an entry with no `group-title`, when rendered, then it appears under a single "Ungrouped" category. |
| AC-PL-07 | Given a URL that returns 404, times out, or serves HTML instead of a playlist, when added, then a specific, human-readable error is shown. Never a raw stack trace or a bare "Error". |

## AC-XT — Playlist: Xtream Codes

| ID | Given / When / Then |
|---|---|
| AC-XT-01 | Given a base URL, username, and password, when the user authenticates, then live categories, VOD, and series populate. |
| AC-XT-02 | Given wrong credentials, when submitted, then an auth-specific error appears, distinguished from a network error. |
| AC-XT-03 | Given a base URL entered with or without scheme, with or without port, with or without a trailing slash, when submitted, then all normalise to the same working endpoint. |
| AC-XT-04 | Given a successful login, when credentials are persisted, then they are stored encrypted and appear in no log output, no export file, and no crash trace. |
| AC-XT-05 | Given an account whose subscription has expired, when the user opens the app, then the expiry is surfaced clearly rather than presenting as a generic playback failure. |
| AC-XT-06 | Given the API returns fields as strings where numbers are expected (a common panel quirk), when deserialised, then parsing succeeds. |

## AC-EPG — Guide

| ID | Given / When / Then |
|---|---|
| AC-EPG-01 | Given an Xtream source, when a channel row renders, then the current programme title and a progress bar for elapsed time are shown. |
| AC-EPG-02 | Given a channel is selected, when the user opens its detail, then now/next programmes with start and end times are listed. |
| AC-EPG-03 | Given EPG timestamps in a non-local timezone with offsets, when displayed, then times render correctly in the device's local timezone. |
| AC-EPG-04 | Given an M3U source, when a channel row renders, then no guide UI appears and no empty or broken placeholder is shown. |
| AC-EPG-05 | Given cached EPG data and no network, when the app opens, then the cached guide still renders. |

## AC-PLAY — Playback

| ID | Given / When / Then |
|---|---|
| AC-PLAY-01 | Given an HLS live stream, when selected, then playback begins within 3s on a 10 Mbps connection. |
| AC-PLAY-02 | Given a raw MPEG-TS stream, when selected, then it plays with no seek bar shown (correctly reflecting that it is unseekable). |
| AC-PLAY-03 | Given a VOD `.mp4` or `.mkv`, when played, then seek, pause, and resume all work, and playback position is remembered on reopen. |
| AC-PLAY-04 | Given a stream with multiple audio tracks or subtitle tracks, when playing, then the user can switch between them. |
| AC-PLAY-05 | Given a dead or unreachable stream URL, when selected, then a clear error appears within 15s. The app does not hang indefinitely. |
| AC-PLAY-06 | Given a stream drops mid-playback, when the connection returns, then the player retries automatically at least 3 times with backoff before surfacing an error. |
| AC-PLAY-07 | Given playback is active, when the user rotates the device, then playback continues without re-buffering from zero. |
| AC-PLAY-08 | Given playback is active, when an incoming call or another app takes audio focus, then playback pauses and resumes appropriately. |
| AC-PLAY-09 | Given the player is open, when the user backgrounds the app, then video playback stops and no audio leaks (no background playback in v1). |
| AC-PLAY-10 | Given full-screen playback, when the user taps once, then controls appear and auto-hide after 3s of inactivity. |
| AC-PLAY-11 | Given a VOD episode or film of at least 20 minutes, when played through without touching the controls, then `PlaybackState.rebufferCount` stays at 0 on a connection that streams the same file continuously elsewhere. |
| AC-PLAY-12 | Given a live channel is playing, when the user zaps to another, then `PlaybackState.loadTimeMillis` for the new channel is under 500ms. |
| AC-PLAY-13 | Given TalkBack is on, when a stream buffers or fails, then the state is spoken. A silent spinner is a failure of this criterion. |
| AC-PLAY-14 | Given a film or a channel that leaves bars on the screen and *Ambient light* on, when it plays, then each part of a bar is lit in the colour of the edge of the picture beside it, dimmer with the distance, and follows a change of scene within a second. With the setting off the bars are black. *(`BUG-148`. Not on Samsung, which lets nobody look at the picture.)* |

## AC-FAV — Favourites and Groups

| ID | Given / When / Then |
|---|---|
| AC-FAV-01 | Given any live channel, VOD item, or series, when the user marks it favourite, then it appears in a dedicated Favourites section. *(Since `FEAT-054` that is the first of My List's two lists, for films and series. For channels it is the Favourites shelf on Live, since `BUG-147`.)* |
| AC-FAV-02 | Given a favourite, when the app is killed and reopened, then the favourite persists. |
| AC-FAV-03 | Given a playlist is refreshed and a favourited channel's URL changed but its `tvg-id`/stream ID is the same, when the refresh completes, then the favourite survives. |
| AC-FAV-04 | Given multiple categories, when the user browses, then they can filter to a single category and search by name within it. |
| AC-FAV-05 | Given a search query, when typed, then results filter within 200ms across a 20,000-entry list. |

## AC-LIST — My List and what has been seen

Added with `FEAT-054`, for both Android applications and the web family.

| ID | Criterion |
|---|---|
| AC-LIST-01 | A film played to its credits, and a series played to the end of its last episode, leaves Continue watching and is the first title in Watched, without anything being pressed. |
| AC-LIST-02 | The eye on a title's page puts it in Watched and takes it out again, and the page says which of the two it did. Taken out, a title that was half-watched is back in Continue watching where it was. |
| AC-LIST-03 | Seen, favourite and half-watched are independent: changing one leaves the other two as they were. A title that was seen can be played, from its beginning, and can be a favourite. |
| AC-LIST-04 | A title marked on one of its listings is marked on the others. |
| AC-LIST-05 | A seen title that is played again, or a seen series that has gained an episode, is in Continue watching again. |
| AC-LIST-06 | Two profiles have different Watched lists, a guest's is gone after leaving it, and after upgrading every profile's holds the films that profile had already finished. |

## AC-PICK — Pick for me

Added with `FEAT-055`, for both Android applications and the web family.

| ID | Criterion |
|---|---|
| AC-PICK-01 | Home offers a random film and a random series, each only when the playlist has any. |
| AC-PICK-02 | Every card can be answered, taken back and watched with a remote alone, without the remote leaving the card. A key that is held gives one answer. |
| AC-PICK-03 | Three yeses lead to choosing between the three, by hand or by Quiblo, and Back from there returns to the cards with the third undone. |
| AC-PICK-04 | No card shows a title that was watched, marked as seen or turned down with a thumb, on any of its listings, nor one from a hidden category or a hidden writing system. |
| AC-PICK-05 | Every card says why it is there, and what it says is true of it. |
| AC-PICK-06 | What was answered is written nowhere and changes no suggestion. |

## AC-DATA — Storage, Export, Import

| ID | Given / When / Then |
|---|---|
| AC-DATA-01 | Given a configured app, when the user exports, then a single file containing sources, favourites, and settings is written via SAF to a user-chosen location. |
| AC-DATA-02 | Given an export file, when imported on a fresh install, then sources, favourites, and settings are fully restored. |
| AC-DATA-03 | Given an export, when inspected, then Xtream passwords are either omitted or encrypted — never plaintext. |
| AC-DATA-04 | Given an export file from a future schema version, when imported, then it is rejected with a clear version-mismatch message rather than corrupting state. |
| AC-DATA-05 | Given no network, when the app opens, then the last-known channel list renders from local cache. |

## AC-NFR — Non-Functional

| ID | Criterion |
|---|---|
| AC-NFR-01 | Cold start to interactive: under 2s on a mid-range Android 11 device. |
| AC-NFR-02 | Release APK under 25 MB. |
| AC-NFR-03 | Zero network requests to any host the user did not configure, with one named exception. Verifiable by packet capture on a clean install. A metadata service the user has enabled by entering their own key counts as configured; with no key entered, a packet capture must show no contact with it at all. **The exception is the launch update check** (`FREEZE.md` Amendment 13): one `GET` for this project's public release manifest per launch, carrying nothing about the device or the viewer, and making no request at all when the setting is off — see AC-UPD-02 and AC-UPD-05. Any other unconfigured host fails this criterion. |
| AC-NFR-04 | This project declares `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_LOCAL_NETWORK` on the phone and the television, `REQUEST_INSTALL_PACKAGES` on the television only, and `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` and, up to Android 11, `BLUETOOTH` and `BLUETOOTH_ADMIN` on both. Quiblo Remote declares `BLUETOOTH_SCAN` (never for location), `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`, `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_LOCAL_NETWORK`, and its merged manifest adds the receiver permission of androidx.core and nothing else. The other two merged manifests additionally contain `WAKE_LOCK` (Media3), `<applicationId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (androidx.core), and `FOREGROUND_SERVICE` and `RECEIVE_BOOT_COMPLETED` (WorkManager) — those four and no others. No storage permission (SAF instead), no location, no contacts, no camera, no microphone. `REQUEST_INSTALL_PACKAGES` in the phone's merged manifest fails this criterion. A permission from any source that is not on this list fails it until it is examined and named in `FREEZE.md` — see Amendments 11, 14, 16, 17, 19 and 20 for the current list and why each is there. |
| AC-NFR-05 | Passes `./gradlew lint detekt test` with zero errors in CI. |
| AC-NFR-06 | `:core:*` modules have no dependency on Compose or any `:feature:*` module — enforced by a build-level dependency check, not convention. |
| AC-NFR-07 | Parser modules (M3U, Xtream) have unit test coverage above 80%, including the malformed-input cases in AC-PL-04. |
| AC-NFR-08 | Full RTL layout support and no hardcoded user-facing strings outside `strings.xml`. |
| AC-NFR-09 | Dark theme and light theme both render correctly; the app respects the system setting. |

## AC-TV — Television

Added by `FREEZE.md` Amendment 1 (2026-08-03), which brought Android TV and Google TV into
v1. These apply to the `:app-tv` build only; the phone criteria above apply to it too,
except where a criterion names an input method the television does not have.

| ID | Criterion |
|---|---|
| AC-TV-01 | Every interactive element is reachable and operable with a D-pad alone. No control requires touch. |
| AC-TV-02 | Focus is visible at all times. At no point is there no focused element on screen. |
| AC-TV-03 | Back pops exactly one step of the journey the viewer took, and never strands them. No step is discarded on the way. From a top-level screen, back exits. *(Restated by `FREEZE.md` Amendment 7; the original wording described a two-level frontend and was overtaken by Amendment 4's detail screens.)* |
| AC-TV-04 | The app is installable from the TV launcher, carries a banner, and appears in the launcher's app row. |
| AC-TV-05 | A held D-pad scroll through 20,000 live channels issues guide requests only for rows focus settles on. |
| AC-TV-06 | Playback controls appear on D-pad down and hide on back, without pausing. |
| AC-TV-07 | Text entry is never required to restore a configuration that exists as a backup file. |
| AC-TV-08 | Cold start to interactive under 3s on a low-end Android TV box — a looser bound than AC-NFR-01, because the hardware is weaker. |
| AC-TV-09 | Every setting the phone offers is reachable and changeable on the television, and changing one changes what the app does — not merely what the screen says. Theme mode and dynamic colour are excepted by FREEZE Amendment 4 and must be absent rather than present-and-inert. |
| AC-TV-10 | A text field can be left with the on-screen keyboard **up**. Typing into consecutive fields puts each value in its own field. |
| AC-TV-11 | Opening a film shows what it is before it plays, and offers Resume separately from Start from the beginning whenever a stored position exists. |
| AC-TV-12 | Opening a series shows its seasons and episodes, and the same information a film shows — artwork, plot, score, cast, favouriting. Pressing a series never sends its own URL to the player. |
| AC-TV-13 | A live source with more than one category can be filtered from the Live list by remote, and filtering never issues a request per category passed over. |
| AC-TV-14 | A title can be found by name from one screen whichever kind the provider filed it under, and every result is reachable and openable with the D-pad. A term typed on the on-screen keyboard does not put a query to the database per keystroke, and no term returns more rows than a viewer could walk. |
| AC-TV-15 | Playlists and accounts are reachable from Settings, and back from them returns to Settings rather than to the catalogue. They are not in the tab bar. |
| AC-TV-16 | Every control the player draws is reachable and operable with the D-pad, and pressing down twice reaches the second row. The remote's own keys continue to drive playback with nothing on screen, and focus returns to the screen when the controls time out. *(Added by `FREEZE.md` Amendment 10.)* |
| AC-TV-17 | From inside the player, a series moves to the next and previous episode in the order the episodes were made, stopping at the first and the last. When an episode ends the next is offered; the offer is not made for a film, at the end of a series, or after a failure, and it starts nothing once the viewer has declined it or left. *(Added by `FREEZE.md` Amendment 10.)* |
| AC-TV-18 | Every text field on the television opens its keyboard when it is pressed and never when focus merely arrives on it, and leaving a field by any route puts the keyboard down and leaves focus on something. The category editor is passed in one press when shut, entered with one press, and left by Back or by walking off either end. *(`019` Part A.)* |
| AC-TV-19 | The For You tab holds Recently Added, Now popular and You may like; a row with nothing to show is absent rather than empty; walking along any of them moves the screen not at all; and Now popular costs no more than two requests to the metadata service in any seven days and none without a key. *(`020`.)* |
| AC-TV-20 | A live channel can be made a favourite and taken out again with the remote alone, from the Live list and while it is playing. Holding OK on a channel changes nothing about it by itself, and after taking one out of the Favourites shelf the remote is on a channel next to it. |

## AC-SETUP — Setting a television up from a phone

`FREEZE.md` Amendment 14.

| ID | Criterion |
|---|---|
| AC-SETUP-01 | The first launch and Settings both offer to add a playlist from a phone, by a QR code, beside typing it with the remote. Neither way hides the other. |
| AC-SETUP-02 | The television listens on the home network only while the code is on its screen. A connection before, after, or once a form has been received is refused. Verifiable with a port scan. |
| AC-SETUP-03 | What is typed on the phone is unreadable in a packet capture of the home network, and a form not sealed with the key in the code is refused. |
| AC-SETUP-04 | The page asks for nothing from any other host. |
| AC-SETUP-05 | With no home network, or with the permission refused, the screen says so and the remote can still type everything. |

## AC-WEB — The desktop, LG webOS and Samsung Tizen

`FREEZE.md` Amendment 15. The criteria of AC-SRC, AC-BRW, AC-FAV, AC-EPG, AC-PROF, AC-TABS, AC-HIDE and AC-TV
apply to these apps wherever `PLAN-WEB.md` §6 does not take the thing they describe away.

| ID | Criterion |
|---|---|
| AC-WEB-01 | Every screen can be reached and left with four arrows, OK and Back alone, and the focus is visible at every moment. |
| AC-WEB-02 | The build has no syntax and no style that Chromium 68 cannot read. |
| AC-WEB-03 | A catalogue of 100 000 titles browses without the whole of any list being drawn. |
| AC-WEB-04 | No password is in the app's storage in the clear, in a log, or in an address other than the provider's. |
| AC-WEB-05 | The desktop program's relay listens on loopback only and refuses a request without its key. |
| AC-WEB-06 | Nothing is contacted but the provider, The Movie Database when there is a key, the sources AC-NFR-05 names, and the releases page. |
| AC-WEB-07 | The `.ipk` is accepted by LG's packager, and the `.wgt` holds a valid `config.xml` and no signature. |
| AC-WEB-08 | An app that has not been driven on a real set says so where it is downloaded. |

## AC-REMOTE — A phone as the remote

`FREEZE.md` Amendments 16, 18, 19 and 20.

| ID | Criterion |
|---|---|
| AC-REMOTE-01 | Scanning the desktop program's code gives arrows, OK, Back, play and pause, and a way to type, with nothing installed on the phone. |
| AC-REMOTE-02 | A key press not sealed with the code's key, or sealed once and sent again, does nothing. |
| AC-REMOTE-03 | Ending the remote in the program closes the port at once. |
| AC-REMOTE-04 | The phone app offers itself to a television as a Bluetooth keyboard, reconnects to one it knows, and types a whole address into the field that has the focus. |
| AC-REMOTE-05 | Bluetooth permissions are asked for when the remote is opened and at no other time. Refusing them costs the remote and nothing else. |
| AC-REMOTE-06 | Leaving the remote's screen lets go of the television. |
| AC-REMOTE-07 | On Windows, where the firewall would keep a phone out, *Allow* in the program and Yes in Windows' question are all it takes. Nothing listens before that, a No is said on the screen, and the rule is for Quiblo and the same network only. |
| AC-REMOTE-08 | Quiblo Remote finds Quiblo on an Android TV or a Windows computer with no network at all, and becomes its remote after the same number was on both screens and both said yes. |
| AC-REMOTE-09 | It connects by itself the next time, and after Bluetooth, Quiblo or the phone was off. Forgetting it on either side ends it, and it takes a new number to come back. |
| AC-REMOTE-10 | Text in any script arrives as it was written, in the field the remote is on. |
| AC-REMOTE-11 | A press that is not sealed with the pair's key, or is sent a second time, does nothing. |
| AC-REMOTE-12 | No press reaches anything but Quiblo, and with Quiblo closed or behind another app its radio is off. |
| AC-REMOTE-13 | Quiblo Remote finds Quiblo on an LG on the same Wi-Fi, and AC-REMOTE-08 to 12 hold there with the network in the place of Bluetooth. |
| AC-REMOTE-14 | Quiblo Remote calls no address but one of the house, and only one that answered as Quiblo. With Quiblo on the LG closed or behind another app, neither of its ports answers. |
| AC-REMOTE-15 | Bluetooth being off costs the LG nothing, and Wi-Fi being off costs the others nothing. |

## AC-META — Film and series information

Added 2026-08-09 with the catalogue scan (`FREEZE.md` Amendment 5). Every one of these is
about a service the user pays for with their own key, and the failure they guard against is
the app spending it badly.

| ID | Criterion |
|---|---|
| AC-META-01 | With no key configured, nothing here issues a request. A scan cannot be started, and a packet capture shows no contact with the service (this is AC-NFR-03, restated where it is easiest to break). |
| AC-META-02 | A scan of a catalogue with duplicate quality variants issues **one request per distinct cleaned title**, not one per row. Counted at the source, not by eye. |
| AC-META-03 | The sustained request rate stays within the documented budget for the whole run, however many workers are in flight. A concurrency cap does not satisfy this. |
| AC-META-04 | A refusal — rate limit, rejected key, unreachable host — stops the scan and is **never cached as an answer**. After one, the cache holds no row for the titles that were being asked about. |
| AC-META-05 | A scan interrupted by cancelling, leaving the app, or a refusal resumes from where it stopped rather than from the beginning, and re-running it immediately after it completes issues no requests at all. |
| AC-META-06 | Progress is visible while it runs and survives leaving the screen and returning. |

## AC-PROF — Profiles

Added 2026-08-09 by `FREEZE.md` Amendment 6.

| ID | Criterion |
|---|---|
| AC-PROF-01 | On a device where nobody has been chosen, no catalogue, favourite or resume point is shown until a profile or Guest is chosen. |
| AC-PROF-02 | Favourites and continue-watching differ between two profiles on the same source, and neither can see the other's. |
| AC-PROF-03 | Playlists, credentials, the metadata key, the backup file and the launch update check are unchanged by switching profile. *(Restated 2026-08-24 by Amendment 12; it previously named player settings and hidden categories, both of which now follow the profile — see AC-PROF-07.)* |
| AC-PROF-04 | A guest session's favourites and resume points are gone after leaving it, **and** after force-stopping the app mid-session and reopening it. |
| AC-PROF-05 | Upgrading from a build without profiles keeps every favourite and resume point, reachable under a profile named Default. |
| AC-PROF-06 | Deleting a profile deletes its favourites and resume points and leaves every other profile's intact. |
| AC-PROF-07 | Theme, seek interval, buffering, bitrate cap, auto-next, subtitle style, ambient player light, hidden writing systems, channel logos, the merge settings, the visible tabs and the category edits all differ between two profiles, and switching profile redraws the app to the new profile's answers without anything being reopened. |
| AC-PROF-08 | Upgrading from a build with app-wide settings shows every profile the settings the device already had. A profile that then changes one changes it for itself alone. |
| AC-PROF-09 | The settings screen separates what belongs to the profile from what belongs to the device, and every control is under the heading that owns it. |

## AC-TABS — Which tabs a viewer sees

Added 2026-08-24 by `FREEZE.md` Amendment 12.

| ID | Criterion |
|---|---|
| AC-TABS-01 | Switching a tab off removes it from the bar on both applications and leaves every other tab where it was. |
| AC-TABS-02 | The last visible tab cannot be switched off. The control refuses rather than greying out. |
| AC-TABS-03 | Switching off the tab currently on screen moves the app to a visible one rather than leaving a screen with no way back to it. Relaunching does the same when the graph's own start destination is hidden. |
| AC-TABS-04 | Search, Sources and the television's Home cannot be switched off from any screen. |

## AC-HIDE — Hidden categories

Added 2026-08-24 by `FREEZE.md` Amendment 12. This is behaviour the app has claimed since
categories became editable; these criteria exist because it was not true of the catalogue.

| ID | Criterion |
|---|---|
| AC-HIDE-01 | A category switched off is absent from the phone's grid, from the television's rows, from the paged catalogue and from Recently Added — not merely from the category list. |
| AC-HIDE-02 | A favourite in a hidden category is still shown in Favourites. Hiding a shelf never removes something the viewer picked by hand. |
| AC-HIDE-03 | Search omits hidden categories unless *Include hidden* is on, and two profiles hiding different categories see different catalogues from the same source. |

## AC-UPD — Update check

Added 2026-08-24 by `FREEZE.md` Amendment 13.

| ID | Criterion |
|---|---|
| AC-UPD-01 | With the launch check on and a newer release published, opening the app offers it once, with *Update now* and *Later* and no third option. |
| AC-UPD-02 | With the launch check off, a packet capture over a whole launch shows **no** contact with the releases host. |
| AC-UPD-03 | Every outcome but "a newer release exists" is silent: up to date, offline, unreachable and malformed change nothing on screen. |
| AC-UPD-04 | The check runs at most once per process. A profile switch, a rotation, or backing out to the shell does not repeat it. |
| AC-UPD-05 | The request carries no identifier, no device information and no body. The installed version is compared on the device. |
| AC-UPD-06 | *Update now* on the television downloads and verifies the published SHA-256 before the installer is offered, exactly as the Settings button does. On the phone it opens the releases page, and the phone's merged manifest still declares no `REQUEST_INSTALL_PACKAGES` (AC-NFR-04). |
| AC-UPD-07 | The consent screen names the launch check and says it can be switched off. |

## AC-LEGAL — Licensing and Compliance

| ID | Criterion |
|---|---|
| AC-LEGAL-01 | `LICENSE` contains the full, unmodified GPLv3 text. |
| AC-LEGAL-02 | Every source file carries a GPLv3 header. |
| AC-LEGAL-03 | An in-app "Open Source Licenses" screen lists all third-party dependencies and their licenses. |
| AC-LEGAL-04 | The repository ships no playlist, no provider URL, no credentials, and no reference to where any of these may be obtained — including in tests, fixtures, issues, and documentation. Test fixtures use synthetic data only. |
| AC-LEGAL-05 | The README states the app supplies no content and that users are responsible for the legality of sources they configure. |
| AC-LEGAL-06 | A fresh install shows two screens before anything else: what the app is, then what is being agreed to. Both are readable and both can be got past **with a remote as the only input device**. |
| AC-LEGAL-07 | The essential terms are on the screen itself, not only behind the link — a television cannot usefully follow one. The link opens the full page where a browser exists. |
| AC-LEGAL-08 | Acceptance survives a force-stop and a relaunch, is recorded per install rather than per profile, and the Guest profile is never asked again. |
| AC-LEGAL-09 | An upgrade over an existing install does not show the screens again, unless the terms version has been raised. |

---

## Definition of Done for v1.0

Every AC above passes on a physical Android 11 device and a physical Android 14 device, with both an M3U source and an Xtream source configured, verified against a fresh install and against an upgrade from the previous release.

Since Amendment 1 the television is part of v1.0, so there is a third row: **AC-TV-\* and the phone criteria that still apply pass on a physical Android TV device, driven by its remote alone.** A green phone sweep is not a v1.0. Progress against all three is recorded in [`ACCEPTANCE-SWEEP.md`](ACCEPTANCE-SWEEP.md).

Amendment 4 added AC-TV-09…13 for the settings and detail screens the television gained on 2026-08-04. They are part of that third row and not a separate gate.

AC-TV-18 and 19 arrived on 2026-08-15 with `019` and `020`. Both are the third row again rather
than a separate gate, and the second of them carries the request bound this project has twice had
to learn the hard way.

AC-TV-14 and 15 arrived with the search screen on 2026-08-09, which is `PLAN-TV.md` §3.1
being delivered rather than new scope: the bar in that document has always had a magnifier on
the far left and has never had Sources in it. Same third row, still not a separate gate.

AC-PROF-07…09, AC-TABS-\*, AC-HIDE-\* and AC-UPD-\* arrived on 2026-08-24 with `029`, under
`FREEZE.md` Amendments 12 and 13. They apply to both applications and so sit in every row above
rather than being a gate of their own. AC-HIDE-\* is the odd one: it describes behaviour the app
has claimed since categories became editable, and is written down because the catalogue queries
never implemented it.
