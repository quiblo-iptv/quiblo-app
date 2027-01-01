# Freeze Prompt — Quiblo

**Tagline:** a vibe-coded IPTV player. Free, open source, GPLv3. Bring your own playlist.
**Repo / org:** `quiblo-iptv/quiblo-app` *(corrected 2026-08-11, see Amendment 8)*
**Application ID:** `dev.quiblo.player`
**Status:** FROZEN for v1.0
**Date:** 2026-08-03
**Purpose:** This is the canonical description of the project. Any new contributor, or any AI agent asked to work on this codebase, is given this document first. Nothing outside this scope is built until v1.0 ships. Scope changes require an explicit amendment at the bottom of this file.

---

## 1. One-sentence definition

**Quiblo** is a free, open-source, GPLv3-licensed Android IPTV **client** that plays Live TV, VOD, and Series from playlists the user supplies themselves.

**Naming note:** the name was chosen deliberately to avoid the "VIPTV" / "VIP TV" namespace, which is saturated with paid subscription resellers. Do not reintroduce that string in the package ID, repo name, store listing, or documentation — the distance from that space is a legal and reputational asset, not an accident.

## 2. What this project is NOT

These are non-goals. Rejecting them is a decision, not an oversight.

- **Not a content service.** The project hosts, indexes, bundles, aggregates, and distributes zero streams. It ships with no default playlist, no channel directory, no "discover content" feature, and no built-in provider list.
- **Not a backend.** There is no server component, no user accounts, no telemetry, no cloud sync, no remote configuration.
- **Not a DRM client.** No Widevine, no ClearKey, no PlayReady in v1.
- **Not a TV app in v1** — *amended 2026-08-03, see Amendment 1, and extended by Amendment 4. Android TV and Google TV are now in v1, with the same screens as the phone.* LG webOS, Linux desktop, and Xbox remain phase 2 or later. *(Amendment 15, 2026-12-24: LG webOS, Samsung Tizen and the desktop are in. Xbox is not.)*
- **Not a downloader/recorder.** No recording, no catch-up, no timeshift in v1.

## 3. Locked decisions

| Area | Decision |
|---|---|
| License | **GPLv3** |
| Language | **Kotlin**; TypeScript for the web family, Rust for its desktop shell *(Amendment 15)* |
| UI | **Jetpack Compose** (Material 3); Preact for the web family *(Amendment 15)* |
| Player | **AndroidX Media3 / ExoPlayer**; the set's own player, hls.js or mpegts.js for the web family *(Amendment 15)* |
| Platform (v1) | **Android phones**, portrait-first, tablet-tolerant |
| minSdk | **30** (Android 11) |
| Sources | **M3U/M3U8** (remote URL + local file) and **Xtream Codes API** |
| EPG | **Xtream API only.** M3U playlists have no guide in v1. |
| Formats | **HLS, DASH, raw MPEG-TS, progressive MP4/MKV.** No DRM. *(DASH added by Amendment 2.)* |
| Content types | **Live TV, VOD, Series** |
| Storage | **Local only** (Room), with manual export/import to a file |
| Distribution | **GitHub Releases (APK)**; `.ipk`, `.wgt` and desktop installers from the same page *(Amendment 15)* |
| Network | Direct client-to-provider. No proxy, no relay, no intermediary. *(The television answers a phone in the same home while a setup code is on its screen: Amendment 14.)* |

### Rationale for the non-obvious ones

- **GPLv3 over GPLv2:** the dependency tree (Media3, Compose, all AndroidX) is Apache-2.0, which is incompatible with GPLv2 but compatible with GPLv3. GPLv3 also carries an explicit patent grant and anti-tivoization terms, satisfying the requirement that the project remain open source through any downstream modification.
- **GPLv3 over AGPLv3:** the AGPL's network clause only triggers when modified code is run as a hosted service. This is a client. The clause would never fire and would falsely signal a server project.
- **Phones before TV:** identical data layer, far faster iteration, and none of the D-pad focus-management cost. TV inherits `:core:*` unchanged.
- **No DRM:** M3U and Xtream providers overwhelmingly serve unencrypted streams. DRM is substantial engineering work serving a near-empty use case here.

## 4. Architectural invariants

These must hold at every commit. A change that breaks one is a design regression regardless of whether tests pass.

1. **No UI code in `:core:*`.** No Compose import, no Android `Context` dependency beyond what Room and DataStore require. TV and desktop frontends must be able to consume `:core` untouched.
2. **The source layer is abstracted.** `MediaSource` is an interface. `M3uSource` and `XtreamSource` are implementations. Adding Stalker, XMLTV, or any future protocol means adding one implementation and zero changes to feature modules.
3. **EPG is source-agnostic.** Even though only Xtream supplies programme data in v1, the EPG storage and query layer accepts programmes from any provider. Adding XMLTV later must not require a schema migration.
4. **Playback is behind an interface.** Feature code never touches `ExoPlayer` directly. It talks to a `PlayerController`. This is the seam where DRM slots in later.
5. **The app never phones home.** No analytics, no crash reporting SDK, no telemetry, and no server of ours. Outbound traffic goes to hosts the user configured, with one exception: a `GET` for the public release manifest on this project's GitHub releases page, once per launch, which sends nothing about the device or the viewer and can be switched off in Settings. See Amendment 13.
6. **Credentials never leave the device.** Xtream username/password are stored encrypted and are never written to logs, exports, or crash traces.

## 5. Glossary

- **M3U** — a plain-text playlist. Each entry carries a display name, optional attributes (`tvg-id`, `tvg-logo`, `group-title`), and a stream URL. Carries no programme schedule data.
- **Xtream Codes API** — a JSON HTTP API exposed by many IPTV panel providers. Authenticated via username/password against a base URL. Returns categorised live channels, VOD, series, and short-range EPG.
- **EPG** — Electronic Programme Guide. What is on now, what is on next.
- **Raw TS** — an unchunked, endless MPEG Transport Stream over HTTP. No adaptive bitrate, no seeking.
- **HLS** — chunked streaming with a `.m3u8` manifest. Supports adaptive bitrate.

## 6. Legal posture

The application is a general-purpose media player, in the same category as VLC or Jellyfin. It has no knowledge of what a user's playlist contains and exercises no editorial control over it. The README must state this plainly and must not link to, recommend, or describe how to obtain any playlist or provider.

## 7. Success condition for v1.0

A user installs the APK, adds either an M3U URL or Xtream credentials, browses categorised Live/VOD/Series content, marks favourites, plays a stream full-screen, and exports their configuration to a file — all offline-tolerant, with no account and no network call to any host they did not enter themselves.

Since Amendment 1, this must hold **on a phone and on a television**, with the television driven by a remote alone.

---

## Amendments

### Amendment 1 — Android TV and Google TV enter v1 (2026-08-03)

**Decision.** §2's "Not a TV app in v1" is withdrawn for Android TV and Google TV. A second
application, `:app-tv`, ships as part of v1.0. LG webOS, Tizen, Xbox and desktop are
unaffected and remain out of scope.

**Rationale.** The architectural invariants in §4 were written so a TV frontend would be
cheap, and that has now been demonstrated rather than assumed: every `:core:*` and
`:source:*` module is free of Compose, the ViewModels hold no UI types, and the existing
engine was confirmed running on the target television — a Google TV on Android 14 — before
this amendment was written. The TV app is a presentation layer and nothing more.

**What this costs.** v1.0 no longer ships when the phone app is ready. It ships when both
are, and the Definition of Done in `ACCEPTANCE.md` grows a television alongside the two
phones. The acceptance sweep roughly doubles. That is the trade being accepted, and it
should be re-read before anyone treats a green phone build as a release candidate.

**What does not change.** Every other non-goal in §2 stands — no backend, no accounts, no
DRM, no bundled content, no recording. The TV app is the same player with a different
frontend, not a different product. Plan: [`PLAN-TV.md`](PLAN-TV.md).

### Amendment 2 — DASH joins the supported formats (2026-08-04)

**Decision.** §3's format list gains DASH. `media3-exoplayer-dash` is on the player's
classpath alongside the HLS extractor.

**Rationale.** The parser is small and the omission was arbitrary rather than principled:
HLS, TS and progressive were chosen because that is what IPTV panels serve, and a provider
that happens to serve DASH would otherwise hit "format not supported" for no better reason
than a missing dependency.

**What this does not change.** Still no DRM. A DASH stream carrying Widevine or PlayReady
will fail at the licence step exactly as it did before, and that remains correct behaviour
for v1 rather than a bug to chase — see §2.

### Amendment 3 — the project is renamed to Quiblo (2026-08-04)

**Decision.** "Quiblo" replaces "Vibrato" everywhere: application ids `dev.quiblo.player` and
`dev.quiblo.tv`, the `dev.quiblo.*` namespace, the database, the launcher label and the
documentation.

**Rationale.** Vibrato is a musical term, but the first syllable carries an unfortunate
second reading, and a name a user is reluctant to say aloud is a bad name for a consumer
app regardless of its etymology. §1's reasoning about distancing the project from the
reseller namespace is unchanged and Quiblo satisfies it equally.

**Why now.** Android identifies an app by its application id, so changing it after a release
means existing installs cannot be upgraded — they see a different app. Nothing has been
released, which makes this the only free moment to do it.

**Consequences.** The database file is renamed with everything else. On any device carrying a
test build, the new build is a separate install with an empty database; sources must be added
again. That is a one-off cost of the rename and not a defect.

### Amendment 4 — the television gets the screens that make Amendment 1 true (2026-08-04)

**Decision.** `:app-tv` gains four things the frozen TV plan never included: a settings
screen, film and series detail screens, category selection in the Live list, and a
continue-watching row. v1.0.0 does not tag until they pass.

**Rationale.** Amendment 1 admitted the television into v1.0 on the argument that it is "the
same player with a different frontend, not a different product". A bug report on 2026-08-04
(`agile/001`) showed that claim did not hold. On a television a viewer could not open a film,
could not see a series' episodes, could not reach any setting — the gear was wired to
nothing *and* unreachable by remote — and could not pick a category in a list of 11,923
channels. That is not the same player with a different frontend; it is a frontend missing
most of the product.

So this amendment is less an expansion of scope than an admission that Amendment 1's scope
was never delivered. It is written down because `FREEZE.md` §1 requires scope to be explicit,
and because reasonable people could read these four screens as new work rather than as
completion — the honest thing is to date the decision either way.

**What this costs.** The acceptance sweep grows again: five new criteria (AC-TV-09…13) and
the television's own settings and detail screens to walk with a remote. v1.0.0 was already
gated on a sweep that had not been run; it is now gated on a slightly longer one.

**What does not change.** Every non-goal in §2 stands. No backend, no accounts, no DRM, no
bundled content, no recording. Nothing here adds a network call to a host the user did not
configure: the detail screens read the user's own panel and the optional metadata service
they supplied a key for, both of which already existed on the phone.

**One deliberate omission.** Theme mode and dynamic colour are *not* on the television, even
though §4 of this amendment says "the same settings". The television theme is always dark by
design (`QuibloTvTheme` documents why), and a television has no wallpaper for a dynamic
palette to be drawn from, so both controls would change nothing on screen. Shipping a control
that does nothing is the "hollow feature" shape this project has already had to delete nine
of; a documented absence is better than a switch that lies.

### Amendment 5 — the catalogue can be described in one go (2026-08-09)

**Decision.** The optional metadata feature gains a **scan**: one control in Settings that
looks up every film and series in the user's catalogue and fills the cache, rather than
filling it a poster at a time as somebody browses. One request per distinct title, paced,
resumable, and stoppable. It is off unless started, like the key it depends on.

**Rationale.** Search on the television (2026-08-09) can filter by genre, and the genre
filter is built from the metadata cache — so a viewer who has browsed four rows can filter by
the genres of four rows. The screen quotes its own coverage honestly, which turns out to be
the argument for this: a figure of 3% invites exactly one question, and until now the only
answer was "scroll past your entire catalogue".

**What it costs, stated plainly.** On the account this project is tested against it is tens
of thousands of requests against the user's own key, over the better part of an hour. That is
a great deal more than this app has ever asked of anything, so it is deliberate, visible,
started by hand, and never automatic. It also stops at the first refusal instead of pushing
through one.

**What it changes about how we ask.** Two things, both of which were latent defects rather
than new work:

1. `TmdbClient` returned `null` for every failure alike, and the cache wrote `null` down as
   "this title matches nothing" for a fortnight. Harmless a poster at a time; ruinous in
   bulk — a scan that met a rate limit half way would have recorded tens of thousands of
   false misses and left the search screen reporting a described catalogue with no genres in
   it. Failures are now typed, and only a genuine no-match is cached.
2. The token bucket that paces panel requests allowed the balance to stop at zero rather than
   go negative, so each wait accrued a token the next caller spent immediately: requests left
   in pairs, at **twice** the documented sustained rate. That guard exists because this
   project got a user's account blocked twice. It has been running at 5 requests a second
   while claiming 2.5 since the day it was written, and it is fixed here with a regression
   test that pins the rate rather than the concurrency.

**What does not change.** Every non-goal in §2 stands. No bundled key, no key of ours, no new
host: the scan asks the same service the detail screens already ask, with the same key the
user supplied, and asks for the *cheap* record — a search hit, whose genre ids are translated
by one call per catalogue — rather than the full one. Nothing is fetched for live channels.

### Amendment 6 — local profiles (2026-08-09)

**Decision.** The app asks who is watching. A profile owns **favourites and resume positions**
and nothing else; playlists, player settings, hidden categories and the metadata key stay
app-wide.

*Superseded in part.* Hidden, renamed and reordered categories moved to the profile in `0.25.0`,
and Amendment 12 moved every remaining setting except playlists, credentials, the metadata key,
the backup file and the launch update check.

Alongside the named profiles there is **Guest**, whose favourites and resume points
are deleted when the session ends. There is no PIN and nothing is hidden from anybody.

**Rationale.** `docs/PLAN.md` §6 parks "multiple profiles, parental PIN" in Phase 2, and this
is the first half of that item arriving early — deliberately without the second half. The
reason is that continue-watching is the feature most damaged by being shared: a household
using one television has been getting one list of half-watched films belonging to nobody in
particular, and it is precisely the row the app puts first on every catalogue screen.

**What is explicitly not in it.** No password, no PIN, no per-profile locking of categories or
of anything else. Those make this a parental-controls feature, which is a different promise
with different failure modes — a control that *appears* to restrict is worse than no control
— and it stays parked. Guest is not a weaker profile; it is a session, which is why its data
is deleted rather than merely hidden.

**How guest keeps its promise.** Guest is a row in `profiles` with the favourites and resume
tables carrying a foreign key onto it, so deleting the row deletes the data by cascade rather
than by a routine somebody has to remember to call. It is deleted when the guest leaves *and*
at every startup, because a television is switched off at the wall and a process the system
kills runs no tidy-up. A promise kept only on the happy path is not kept.

**What it costs on upgrade.** Schema 10 → 11 rebuilds both tables to put the profile in their
primary key, and **adopts everything already stored into a profile named "Default"** rather
than dropping it. Nobody upgrading loses a favourite. Backup keeps its existing format: a
file holds one person's favourites — whoever was watching when it was written, and whoever is
watching when it is read — because a format that carried profiles would have to answer what
happens when it lands on a device where those people do not exist.

### Amendment 7 — two criteria that describe an app we no longer have (2026-08-10)

**Ships in.** `1.0.0-beta.1`
**Release class.** Minor — nothing stored changes, no capability is withdrawn, and both halves
correct criteria rather than extend scope (§1).

**Decision.** Two acceptance criteria are restated. Neither changes what Quiblo is; both were
written accurately for a smaller version of it and have since been overtaken by work this
document already admitted.

#### AC-TV-03 — back walks a stack, and nothing on it is erased

The criterion read: *"Back from any screen returns to the category bar; back from the bar
exits the app."* It is now:

> **AC-TV-03** — Back pops exactly one step of the journey the viewer took, and never strands
> them. No step is discarded on the way. From a top-level screen, back exits.

**Rationale.** The old wording was written on 2026-08-03 for a frontend with two levels.
Amendment 4 added film and series detail screens the following day and did not re-read it, so
for a week the criterion has *demanded* the defect reported as `agile/012` #020: back from a
playing episode lands on the Series catalogue rather than on the series the viewer was
reading, and the episode they were on is gone. An app obeying AC-TV-03 was an app throwing
away a step every time back was pressed.

The property the criterion exists to protect — no screen that back cannot leave — is kept
word for word. What is dropped is "returns to the category bar", which was a description of a
two-level app rather than a promise to anybody.

**What this makes true in the code.** Navigation on the television stops being one current
screen that each new screen replaces, and becomes a stack that back pops. That is the
difference between the two readings, and it is why the fix cannot be a special case in the
player: a replace has no memory of what it replaced, so every screen would need to name its
own predecessor and they would disagree.

**What does not change.** Back from a top-level catalogue still walks to the first tab and
then leaves the app. A viewer can still never reach a screen that back will not leave, which
is the whole of what was ever being promised.

#### AC-NFR-04 — permissions a dependency contributes, named rather than denied

The criterion read: *"Permissions requested: INTERNET and network state only. No storage
permission (SAF instead), no location, no contacts."* It is now:

> **AC-NFR-04** — This project declares `INTERNET` and `ACCESS_NETWORK_STATE` and nothing
> else. The merged manifest of each application additionally contains `WAKE_LOCK`, contributed
> by Media3, and `<applicationId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, contributed by
> androidx.core — **those two and no others.** No storage permission (SAF instead), no
> location, no contacts, no camera, no microphone. A third permission arriving from any source
> fails this criterion until it is examined and named here.

**Rationale.** The criterion as written has never passed and never could: an application does
not choose what its dependencies merge into its manifest. Measured on both merged release
manifests on 2026-08-10, each contains exactly four entries — the two we declare, plus:

- **`android.permission.WAKE_LOCK`**, from Media3. It is what stops the device sleeping during
  playback. Removing it trades a documentation problem for a real defect, and on a television
  in particular, where nobody touches the remote for two hours.
- **`dev.quiblo.player.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`** (and `dev.quiblo.tv.…` for
  the television), from androidx.core. A signature-level permission scoped to our own
  application id, used to stop other apps delivering broadcasts to receivers we register at
  runtime. It is not user-visible and grants nothing to anybody else.

**Checked against our own principles, because permitting something is not the same as
excusing it.** Neither addition touches a §4 invariant: neither opens a network path, so §4.5
("the app never phones home") is untouched — `WAKE_LOCK` keeps a screen awake and grants no
access to anything; neither reads or writes user data, so §4.6 (credentials never leave the
device) is untouched; and neither is a permission a reasonable person would be surprised by in
a media player. The spirit the criterion was written to defend — no storage, no location, no
contacts, nothing that reaches the user's life outside this app — holds exactly as before.

**Checked against the licence, for the same reason.** Both come from Apache-2.0 libraries,
which §3 records as compatible with GPLv3 and is the stated reason for choosing GPLv3 over
GPLv2. A merged manifest entry is not a licensing event at all — it is build output from
dependencies we already link — so nothing here changes the attribution position, and both
libraries are already carried in the third-party licence list `AC-LEGAL-03` covers.

**Why name them rather than simply permit them.** An open permission clause is not a
criterion. Naming these two makes a third arrival fail the build's own check instead of
passing unnoticed under a rule that forgives anything a dependency does — which is the failure
mode this project has met before under a different name: a guard that is technically satisfied
while the thing it guards against is happening.

**What does not change.** Every non-goal in §2 stands. No storage permission is added, SAF
remains how files are read and written, and nothing here permits a permission this project
declares itself.

### Amendment 8 — this document points at the repository it lives in (2026-08-11)

**Ships in.** `1.0.0-beta.1`
**Release class.** None — nothing a viewer runs changes. This corrects a pointer, and it is
written as an amendment rather than edited quietly because the header of a frozen document is
the last place a silent change should be possible.

**Decision.** The **Repo / org** line read `quiblo-tv`. It is `quiblo-iptv/quiblo-app`.

**Rationale.** `quiblo-tv` was the org named in `PLAN.md`'s first task, before anything existed
to put in it. Two things then happened and neither came back to this line: the plain `quiblo`
org was unavailable, so the organisation is `quiblo-iptv`; and Amendment 3 renamed the project
without re-reading the header it was renaming.

That would be a footnote in any other file. **This document is the first thing handed to every
new contributor and every agent asked to work on this codebase** — §Purpose says so — and it has
been sending all of them to a repository that is not this one. A canonical description that is
wrong about where the code lives is wrong about the first thing a reader needs.

**What this makes true elsewhere.** `PLAN.md`'s first task is corrected in the same change, and
it now says *why* the org is not simply `quiblo`, so the next person to notice the mismatch
finds the answer instead of the discrepancy.

**What does not change.** The application IDs — `dev.quiblo.player` and `dev.quiblo.tv` — are
untouched, and they are the identifiers that actually bind: an application ID cannot be changed
after release without every install being replaced by hand. §1's naming note stands in full; the
distance from the reseller namespace was never about the org's name.

### Amendment 9 — the app says what it is before it says anything else (2026-08-11)

**Ships in.** `1.0.0-beta.1`
**Release class.** Minor — a screen is added, nothing stored changes, and no capability is
withdrawn.

**Decision.** On a fresh install, before the profile chooser, Quiblo shows **two screens**: what
this app is and is not, then what the person installing it is agreeing to. The second carries a
link to the full terms on the wiki and a button that starts the app. Acceptance is recorded per
install, with the version of the terms it was given for.

**Rationale.** The project's position on content is already written and already good — the
README says Quiblo supplies no playlists and no way to find any, and that the person configuring
a source is responsible for it. **A README is read by contributors and by nobody who downloads
an APK.** So the protection this project relies on has been living in a document its users never
see, which is the same shape as every other fault this codebase keeps finding: the thing exists,
and nobody can reach it.

`1.0.0-beta.1` is the first artefact a stranger installs. That is the moment the gap starts
costing something, and it is why this is scope rather than polish.

**What is on the screen, and what is behind the link.** The essential text is on the screen. The
wiki page is the full version. That order is not a style choice — a television has no browser
worth using, and a link that is the *only* way to read the terms is a term nobody on a
television can read. `006` gate 3 built the page first for the same reason.

**Five constraints, all of them decisions:**

1. **There is no decline path that closes the app.** If somebody will not accept the terms of a
   player they downloaded, they can read and leave. An app that force-quits on decline is
   theatre, and it teaches people to press the button without reading.
2. **Per install, not per profile.** Amendment 6 gives profiles favourites and resume positions
   and nothing else. Consent is not a viewing preference, and the Guest profile is not asked
   again.
3. **Fresh install only.** An upgrade must not show it. There is nothing to upgrade from today,
   which makes `1.0.0-beta.1` → `-beta.2` the first real test of that and an argument for
   building this early in the beta rather than at the end.
4. **The acceptance carries a version.** A materially changed policy can ask again; a corrected
   sentence cannot. Without the version the only options are asking nobody or asking everybody.
5. **It is driven by a remote as well as a finger.** Two screens with a link and a button is
   exactly the shape that becomes unreachable by D-pad, and this project has deleted nine
   features for that. It is tested by key events on the television, not by clicking a node.

**What does not change.** Every non-goal in §2 stands, no permission is added, nothing is sent
anywhere, and the app still works with no account of any kind. This screen states a position the
project already held; it does not create one.

---

### Amendment 10 — the television player gains controls, and a series gains an order (2026-08-13)

**Ships in.** `0.13.0`
**Release class.** Minor — nothing stored changes and no capability is withdrawn. One new
preference is added with a default that matches how the app already behaved for films.

**Decision.** Two things, and only the second is scope:

1. **The television player's controls become focusable buttons.** This corrects a design, it
   does not extend one. §3.4 of `PLAN-TV.md` specified a control layer driven entirely by the
   remote's own keys, which is right for the five things a remote has keys for and had no
   answer for anything else. Everything past those five was reaching the viewer through a key
   that already meant something — subtitles on a second press of Down, picture fit on Up, on a
   film, where zapping happened not to be using it. The keys all still work; the buttons are a
   second way in.
2. **A series carries its own order into the player**, so next and previous episode exist, and
   the end of an episode offers the next one on a countdown the viewer sets or turns off.

**Rationale.** The first is the same lesson as Amendment 7's: a specification written accurately
for a smaller version of the app, overtaken by work this document already admitted. Each feature
the television gained after §3.4 was written — aspect ratio, then audio and subtitles, now
episodes — arrived with nowhere to go, and the last one had nowhere left at all.

The second is a gap between the two apps rather than an addition to either. §7 requires v1.0 to
hold on a television driven by a remote alone, and a viewer watching a series had to leave the
player, walk back to the list and find the next row after every episode. Nothing about that was
a decision anybody made; it was what happened when the player was built before series were.

**Two constraints, both of them decisions:**

1. **The run does not wrap.** `Live.zappedBy` wraps deliberately — past the last channel is the
   first, as a television does it. A series is a thing that finishes, and rolling off the finale
   into the pilot from an unattended countdown, with nobody in the room, is the one outcome this
   must never produce.
2. **The countdown is a delay with an Off value, not a switch beside a delay.** "Do not do this"
   and "do it after ten seconds" are the same question asked once. Off still *offers* the next
   episode; what stops is the counting.

**Two new criteria**, added to `ACCEPTANCE.md` §AC-TV. Both are written against the symptom:

> **AC-TV-16** — Every control the player draws is reachable and operable with the D-pad, and
> pressing down twice reaches the second row. The remote's own keys continue to drive playback
> with nothing on screen, and focus returns to the screen when the controls time out.

> **AC-TV-17** — From inside the player, a series moves to the next and previous episode in the
> order the episodes were made, stopping at the first and the last. When an episode ends the
> next is offered; the offer is not made for a film, at the end of a series, or after a failure,
> and it starts nothing once the viewer has declined it or left.

**What does not change.** Every non-goal in §2 stands, no permission is added, nothing is sent
anywhere, and the phone player is untouched — it gets the same controls after the television
build has been watched on a panel, which is why the new preference is offered on the television's
settings screen only. A setting shown on an app it does not affect is the hollow-feature shape
this project has deleted nine of.

---

### Amendment 11 — three permissions, two of them consequences and one of them a decision (2026-08-17)

**Ships in.** `0.20.0`
**Release class.** Minor — nothing stored changes and no capability is withdrawn.

**Decision.** Three permissions appear in the merged manifests that AC-NFR-04 did not name.
They are examined here because the criterion says a third permission fails until it is, and
because two of them arrived without anybody deciding anything.

#### `FOREGROUND_SERVICE` and `RECEIVE_BOOT_COMPLETED` — contributed, both applications

Neither is declared by this project. Both are merged in by WorkManager, which round `024`
adopted for the four-day catalogue sync and the forty-hour popular check. They are what
`androidx.work` needs to survive a reboot and to run its longer jobs, and there is no way to
take the library's scheduling without taking them.

**They are named rather than argued with**, because the decision that produced them was the one
to schedule background work at all, and that was made and recorded in `agile/024`. What is worth
writing down is that **neither is used by anything Quiblo wrote**: no service of ours runs in the
foreground, and nothing of ours listens for boot. If that ever stops being true it is a new
decision and belongs in a new amendment.

**This should have been caught in `024` and was not**, because `024` was never pushed — the gate
that fails on an unnamed permission had never seen the branch. Three rounds of work sat behind a
check that had not run.

#### `REQUEST_INSTALL_PACKAGES` — declared, television only

This one is ours and it is a decision. Round `026` gives the television Settings a **Check for
updates** row: it reads this project's own GitHub releases page, downloads the newer
`quiblo-tv-` APK, verifies the published SHA-256, and hands the file to the system installer.
Without this permission the last step is refused before the viewer ever sees the installer's own
prompt.

**Why it is worth the cost.** Quiblo is distributed as an APK from a releases page and a
television has no store to update it from. An app that cannot say "you are three versions
behind" is an app that never gets updated — which on a player is a security position, not just a
convenience one.

**Four constraints, all of them decisions:**

1. **The phone does not get it.** The permission is declared in `app-tv` only, and the gate is
   scoped so that the same permission appearing in the phone's merged manifest still fails. A
   sideloaded phone has the same problem and does not yet have this answer; when it does, it is
   an amendment, not a copy.
2. **Nothing is checked unprompted.** No launch check, no schedule, no worker. The check runs on
   a button press and on nothing else, which is what keeps §4.5 true: the app contacts the hosts
   a viewer named, and its own releases page only while somebody is standing in front of it
   asking. *(Superseded for the launch check by Amendment 13, which adds one request per launch
   behind a switch. No schedule and no worker still stand.)*
3. **Nothing is installed unverified.** The `.sha256` the release lane publishes beside every APK
   is fetched first, and a file that does not match it is **deleted** rather than kept, renamed
   aside, or offered with a warning. A release publishing no checksum is refused outright: every
   release this lane has made carries one, so a release without one is a release something has
   gone wrong with, and "are you sure?" on a television is a button people press.
4. **The permission only lets Quiblo ask.** Android's own "allow installs from this source?"
   prompt is the consent that matters and cannot be skipped or pre-answered. Where a set refuses
   outright, the app says so and names the downloaded file rather than failing silently.

**The open question this leaves.** `REQUEST_INSTALL_PACKAGES` is store-restricted. Quiblo is not
in a store today; if it is ever submitted to one, this declaration needs a policy answer or the
television build needs a flavour without it. That is recorded here rather than discovered at
submission.

**AC-NFR-04 is restated** in `ACCEPTANCE.md` to name all five, and to say which application each
belongs to:

> **AC-NFR-04** — This project declares `INTERNET` and `ACCESS_NETWORK_STATE` on both
> applications, and `REQUEST_INSTALL_PACKAGES` on the television only. Each merged manifest
> additionally contains `WAKE_LOCK` (Media3), `<applicationId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`
> (androidx.core), and `FOREGROUND_SERVICE` and `RECEIVE_BOOT_COMPLETED` (WorkManager) — those
> four and no others. No storage permission (SAF instead), no location, no contacts, no camera,
> no microphone. `REQUEST_INSTALL_PACKAGES` in the phone's merged manifest fails this criterion.
> A permission from any source that is not on this list fails it until it is examined and named
> in `FREEZE.md`.

**What does not change.** Every non-goal in §2 stands, nothing is sent anywhere, and no
telemetry, account or server of ours is added by any of this.

### Amendment 12 — a setting belongs to whoever chose it (2026-08-24)

**Decision.** Every preference the app stores becomes **per profile**. Amendment 6 gave a profile
favourites and resume points "and nothing else", and named playlists, player settings, hidden
categories and the metadata key as app-wide; Amendment 6's list is narrowed here to **playlists,
credentials, the metadata key, the backup file and the launch update check**. Everything else a
person chooses — theme, dynamic colour, seek interval, buffering, bitrate cap, auto-next, subtitle
style, ambient player light, hidden writing systems, channel logos, merge settings, the visible
tabs, and the category edits Amendment 6 had already moved — follows the profile.

**Rationale.** The comments in `PlayerSettingsStore` argued the app-wide case once per setting and
were wrong in the same way each time: they reasoned from the catalogue being one catalogue, when a
theme, a seek interval and a list of shelves are statements about what one *viewer* wants to look
at. A household with two profiles had two sets of favourites and one shared everything else, and
nothing on screen said which was which. That ambiguity is the report; this is the answer.

**What stays on the device, and why each one.** A playlist and its credentials describe the
account behind the television, and a household made to type an Xtream password once per person
would rightly call that a bug. The metadata key is the same shape — one account, one rate limit —
and per-profile keys would multiply requests against a service this project does not own. The
backup file carries the device. The launch update check decides whether the *device* makes a
request, which is Amendment 13's business and not a taste.

**How it migrates.** Keys become `name@profileId`, with the old unscoped key as the **read
fallback**. Deliberately not a one-off copy: an install configured once keeps every setting for
every profile until somebody changes one, at which point only that profile moves. Nothing is lost,
nobody is asked to set the app up again, and there is no moment where a half-run migration has
written some keys and not others. No schema change and no `DataStore` migration step.

**What it fixes on the way.** Hiding a category has been a per-profile edit since Amendment 6 and
has never reached the catalogue: the browse queries carried no predicate against
`category_overrides`, so a hidden shelf's titles stayed in the grid, in the television's rows and
in Recently Added. `observeBrowse`, `pagedBrowse`, `observeCategoryRows`, `observeRecentlyAdded`
and `observeLastInListOrder` gain it. Favourites are exempt, on the rule the script filter already
follows: a list somebody built by hand is not the catalogue.

**What is explicitly not in it.** No password, no PIN, no per-profile locking of anything.
Hiding a tab or a shelf is a preference, not a restriction, and a control that *appears* to
restrict is worse than no control. `PLAN.md` §6 keeps parental controls parked.

**AC-PROF-03 is restated** in `ACCEPTANCE.md`, and AC-PROF-07 and AC-PROF-08 are added for the
settings that now switch and for the tabs.

### Amendment 13 — one check when the app opens (2026-08-24)

**Decision.** Both applications ask this project's own GitHub releases page, **once per launch**,
whether a newer version exists, and offer it if there is one. It is a setting, it is on by default,
and off means no request is made at all.

**What this amends.** Two things, and both are ours rather than a dependency's:

- **§4.5** says "no update check against a project-controlled server". A releases page on GitHub is
  not a server of ours — there is still no backend, no account and nothing sent — but the sentence
  was written to forbid exactly this shape and pretending otherwise would be reading it in bad
  faith. It becomes: *no analytics, no crash reporting SDK, no telemetry, and no server of ours.
  The one unprompted request the app makes is a `GET` for the public release manifest, which sends
  nothing about the device or the viewer and can be switched off.*
- **Amendment 11, constraint 2** — "Nothing is checked unprompted. No launch check, no schedule, no
  worker" — is superseded for the launch check only. **No schedule and no worker**: those stand.

**Rationale.** Quiblo is distributed as an APK from a releases page and neither app has a store to
update it from. `026` answered that with a button in Settings, and wrote the no-launch-check
constraint down as the thing that kept §4.5 true. A button nobody presses is a fix nobody installs
— which on a player is a security position, not a convenience one. The eight-month-old build is
the failure mode, and it is not hypothetical for an app installed by sideload.

**Four constraints, all of them decisions:**

1. **It is a setting, and off means silent.** Off makes no request at all rather than hiding the
   answer. It is app-wide rather than per profile — see Amendment 12 — because it decides whether
   the device speaks, and a household where that depended on who pressed a profile first could not
   answer "does this app phone out?" at all.
2. **One host, one document, nothing sent.** The public releases JSON, the same one the button
   fetches. No identifier, no version beacon, no payload; the installed version is compared on the
   device.
3. **Once per process**, so a profile switch or backing out to the shell does not ask again.
4. **Silence is silence.** Only "there is a newer one" is ever shown. Up to date, offline and
   unreachable are answers for the row in Settings, where somebody asked for them.

**The phone does not download.** It opens the releases page in a browser. `REQUEST_INSTALL_PACKAGES`
stays television-only, and **AC-NFR-04 is unchanged** — a phone build that acquires it still fails.
The television downloads through the verified-checksum path Amendment 11 already describes, sharing
one state machine with the settings row.

**The consent copy is amended rather than left standing.** `tv_consent_terms_body` promised that
nothing leaves the device except to the servers a viewer names; that is now false by one request,
so the screen names the exception and the switch that turns it off. A promise kept everywhere but
in the copy is not kept.

**What does not change.** Every non-goal in §2 stands. No telemetry, no account, no server of ours,
no background schedule, and nothing about the device or the viewer is ever sent.

### Amendment 14 — a television is set up from a phone (2026-12-24)

**Ships in.** The next release.
**Release class.** Minor — nothing stored changes and no capability is withdrawn.

**Decision.** The television can take a playlist, an account and a metadata key from a phone. It shows
a QR code. The phone opens it in its own browser, fills in a page, and presses Save. The page is
served by the television itself, by a server a few kilobytes long, which exists while the code is on
the screen and at no other time.

**Rationale.** An Xtream account on a television is a server address, a username and a password, typed
one letter at a time with four arrows, and a metadata key is thirty-two characters more. It is the
first thing this app asks of anybody and the worst minute it has. Every other player solves it with a
website: the television shows a number, and the viewer types their password into somebody's server.
Quiblo has no server and §2 says it never will, so the only machine left to ask is the one in the room.

**What this amends.**

- **§3, Network.** "Direct client-to-provider. No proxy, no relay, no intermediary." That was written
  about streams and stays true of them. What is new is that the television *answers* a connection,
  which nothing in this app had done. It does so for one page and one form.
- **AC-NFR-04** gains `ACCESS_LOCAL_NETWORK`, on the television only. Android 17 blocks every connection
  to or from the home network for an app built for it until the viewer allows it. It is asked for when
  somebody asks for the code, and refusing costs only the code.

**What does not change.** §4.6: credentials go from the viewer's phone to the viewer's television, are
stored encrypted where they always were, and are on no other machine at any time. §4.5: nothing is sent
anywhere, and there is no server of ours.

**Six constraints, all of them decisions:**

1. **It lives as long as the code is on the screen.** Leaving the page, pressing Home, or receiving one
   complete form closes it. Nothing schedules it, and only somebody asking for the code starts it again.
2. **It listens on the home network's own address**, never on every address the device has, and a
   television without such an address shows no code.
3. **The form is sealed on the phone**, with ChaCha20-Poly1305 and a key made for that code alone. The
   key is in the part of the link a browser never sends, so it passes from glass to camera and not over
   the network. A neighbour on the same Wi-Fi can neither read the password nor add a playlist.
4. **What that does not stop is said here rather than left to be found.** The page itself arrives over
   plain HTTP, because no browser accepts a certificate for a television's address. Somebody who
   controls the router and is changing pages as they pass could change this one.
5. **The page loads nothing from anywhere**, and says so to the browser as a policy.
6. **Typing with the remote stays**, on the same screen, for a home whose phone cannot reach the set.

AC-SETUP-01…05 are added to `ACCEPTANCE.md`.

### Amendment 15 — LG webOS, Samsung Tizen and the desktop enter scope (2026-12-24)

**Ships in.** The next release, beside the two Android apps.
**Release class.** Minor — the Android apps do not change.

**Decision.** §2's "LG webOS, Linux desktop, and Xbox remain phase 2 or later" is withdrawn for LG webOS and the
desktop, and Samsung Tizen joins them. One web app in `web/` serves the three: an `.ipk` for LG, a `.wgt` for
Samsung, and a Tauri program for Windows, macOS and Linux. Xbox stays out. Plan: [`PLAN-WEB.md`](PLAN-WEB.md).

**Rationale.** Most televisions sold are Samsungs and LGs, and neither runs Android. Both run web apps. Nobody is
asked to host one: the desktop program is the web app with a window around it, installed like any other.

**What this amends.**

- **§3, Language, UI and Player.** TypeScript, Preact and each set's own player, for these platforms only, because
  Kotlin for Android runs on none of them. `PLAN-WEB.md` §2 has the alternatives and why each was refused. No
  Kotlin is rewritten, and the Kotlin app stays the reference for every rule.
- **§3, Network.** A web view will not hand a page a stream from another host. The desktop program therefore
  fetches streams itself and hands them to its own window through a port on **this computer's loopback address**,
  behind a key made at each launch. The connection to the provider is still direct, from the viewer's machine. It
  is the same program on both ends of the port, and no other machine can reach it.
- **§3, Distribution.** The releases page carries more than APKs.
- **§7.** "On a phone and on a television" is unchanged: v1.0 waits for the Android apps and not for these.

**What does not change.** §2: no server, no accounts, no telemetry, no content. §4.2 to §4.5 hold in TypeScript as
they do in Kotlin. **§4.6** does too, with what the platform allows: a web app has no Android Keystore, so the
password is encrypted with a key that the engine keeps and will not hand out, even to the app. Somebody who can
run code inside the app can still use that key. That is weaker than Android and it is written here so that nobody
finds it out.

**What this costs.** A second codebase, held to the same rules by its own tests. And three platforms that nobody
on this project owns yet: **they are published as previews until each has been driven on a real set.**

AC-WEB-01…08 are added to `ACCEPTANCE.md`.

### Amendment 16 — a phone can be the remote (2026-12-24)

**Ships in.** The next release.
**Release class.** Minor.

**Decision.** Two ways, because no single one works everywhere.

1. **The desktop program shows a QR code**, and the phone that scans it becomes the remote in its own browser. This
   is Amendment 14's server with a different page, and it goes on until the viewer ends it. Each press is sealed
   with the key in the code.
2. **The Android phone app can be a Bluetooth remote and keyboard** for LG, Samsung, Android TV or any other set
   that takes a Bluetooth keyboard. Nothing is installed on the set and no network is used.

**Rationale.** A QR code opens a link, and an app on an LG or a Samsung cannot answer one. A server of ours in the
middle would, and §2 stands. A keyboard is something both sets already know how to use, it also does the one thing
a remote is worst at, and it goes on working outside Quiblo.

**What this amends.**

- **AC-NFR-04**, on the phone only: `BLUETOOTH_CONNECT` and `BLUETOOTH_ADVERTISE`, and on Android 11 alone
  `BLUETOOTH` and `BLUETOOTH_ADMIN`. They are asked for when somebody opens the remote and never before. There is no
  scan permission and no location permission: the phone waits to be found, and looks for nothing.

**What does not change.** No key press, name or address of a paired device is stored by the app or sent to anybody
but the set.

AC-REMOTE-01…06 are added to `ACCEPTANCE.md`.

### Amendment 17 — the phone may ask for the home network too (2026-12-24)

**Ships in.** The next release.
**Release class.** Patch (it fixes `BUG-115`).

**Decision.** `ACCESS_LOCAL_NETWORK` is on both applications. Amendment 14 put it on the television only.

**Rationale.** Amendment 14 took the permission for the QR code's sake and missed that a playlist in the viewer's
own home needs it as well. Android 17 refuses both apps that connection and does not say so. A phone without the
permission cannot open a playlist on the computer beside it, which v1.0 could always do.

**What this amends.** **AC-NFR-04**. It is asked for when a source at such an address is about to load, or when the
television shows its QR code, and never otherwise. A viewer whose playlists are on the internet does not see it.

### Amendment 18 — the desktop program may ask to open Windows' firewall for itself (2026-12-25)

**Ships in.** The next release.
**Release class.** Minor (`FEAT-050`).

**Decision.** On Windows the program may start itself once as an administrator, to add one rule to the firewall. It does
so only when somebody presses *Allow* where the QR code would be, and Windows asks them again.

**Rationale.** Amendments 14 and 16 give the desktop a page for a phone, and Windows keeps the phone out. Its own
question is easy to miss, is asked once, and turns into a no when it is closed. The other way is to send people into
the firewall's settings, where the easy thing to do is to turn all of it off.

**What this amends.** Amendment 15, under which the program had no use for an administrator. The rule is for Quiblo
alone, for TCP, and for devices on the same network.

**What does not change.** The program listens only while a code is on the screen or a phone is the remote. It never runs
as an administrator: what does is a second start that adds the rule and ends.

AC-REMOTE-07 is added to `ACCEPTANCE.md`.

### Amendment 19 — Quiblo Remote, a third Android app, and Quiblo's own Bluetooth receiver (2026-12-25)

**Ships in.** The next release.
**Release class.** Minor (`FEAT-052`).

**Decision.** `:app-remote` is a small phone app that is a remote and a keyboard and nothing else. It talks over Bluetooth
to a receiver inside Quiblo: on Android TV, and in the desktop program on Windows. Its APK is on the releases page
beside the other two, with the same version and the same key.

**Rationale.** Amendment 16's two ways each stop somewhere. The QR code needs a network that lets the phone through,
and not every home, browser or firewall does. The Bluetooth keyboard needs nothing, but a keyboard sends keys and not
letters: it cannot write Arabic, and it types into whatever is open, in Quiblo or not. A receiver of our own takes text
as text and gives it to Quiblo alone.

**What this amends.**

- **§3, Distribution.** Three APKs and three application ids.
- **§3, minSdk.** Android 12 for `:app-remote` alone. Before it, Android calls looking for a Bluetooth device
  *location* and asks for that. A remote that asks where you are is not one we want to publish. Quiblo itself stays on
  Android 11, on the phone and on the television.
- **AC-NFR-04.** The television gets the phone's Bluetooth permissions: `BLUETOOTH_CONNECT` and `BLUETOOTH_ADVERTISE`, and
  on Android 11 alone `BLUETOOTH` and `BLUETOOTH_ADMIN`. Quiblo Remote has `BLUETOOTH_SCAN`, marked as never used for
  location, beside the first two, and **nothing else: no `INTERNET`**. An app that holds what you type should not be able
  to send it anywhere, and Android sees to it that this one cannot.

**What does not change.** §2: no server, no account, nothing measured. Nothing about the television or the computer is
paired in the system's own settings. The QR code stays, for iPhones and for Linux and macOS, and so does the keyboard,
for LG and Samsung.

**Four constraints, all of them decisions:**

1. **A phone is let in by a number on both screens**, and by a yes on both. Neither side can choose the number, so a third
   device between them shows another one.
2. **Every press is sealed** with a key that only the two of them have, and one that was heard and sent again does nothing.
3. **The radio is on only while Quiblo is open**, and then only once a phone is known or the page for a new one is open.
4. **What is typed is kept nowhere.** The phone's keyboard is asked not to learn from the field either.

AC-REMOTE-08…12 are added to `ACCEPTANCE.md`.

### Amendment 20 — Quiblo Remote speaks to an LG over the network at home (2026-12-25)

**Ships in.** The next release, with Amendment 19.
**Release class.** Minor (`FEAT-053`).

**Decision.** Quiblo on LG has a receiver for Quiblo Remote, and the two talk over the home network instead of Bluetooth.
Quiblo Remote gets `INTERNET`, `ACCESS_NETWORK_STATE` and `ACCESS_LOCAL_NETWORK` for it.

**Rationale.** Amendments 16 and 19 left LG to the Bluetooth keyboard. On the first LG this was tried on (webOS TV 6) that
does not work: the set hides phones from its list, and once paired from the phone it takes no key from it. LG lets an app
use Bluetooth itself only from webOS TV 24 on. The network is what is left, and it takes more than a workaround would:
a small service packed with the app may listen, on a set that was never opened up.

**What this amends.**

- **AC-NFR-04**, and Amendment 19's *nothing else: no `INTERNET`*. Android has no permission for the home network alone, so
  the system no longer guarantees that this app cannot send what is typed anywhere. **That is a real loss.** What stands in
  its place is constraint 1 below, in one function with a test of its own, and in code anyone can read.
- **Amendment 16's QR code on LG stays out.** A page opened by a phone's browser would need more than this does.

**What does not change.** §2: no server of ours, no account, nothing measured. Android TV and Windows stay on Bluetooth
alone. The number on both screens, the sealed presses and the rule about typed text are Amendment 19's, unchanged, and so
is the conversation: it is the same one, with a length before each message.

**Four constraints, all of them decisions:**

1. **The phone calls only an address of the house**, one that no router carries further, and only one that answered as a
   Quiblo there. The television answers only such an address.
2. **The television listens only while Quiblo is in front.** Behind another app, or closed, both ports are shut.
3. **The service holds no key and decides nothing.** It passes sealed bytes to the app and back.
4. **Permission is asked for once**, with Bluetooth's: Android 17 counts both as *nearby devices*.

AC-REMOTE-13…15 are added to `ACCEPTANCE.md`.

### Amendment 21 — the app may propose something, out of what the viewer brought (2027-01-01)

**Ships in.** The next release.
**Release class.** Minor (`FEAT-054`, `FEAT-055`).

**Decision.** Home gets *Pick for me*, which shows one title after another until the viewer has found something, and the app
keeps a list of what each viewer has seen.

**Rationale.** §2 rules out a "discover content" feature, and a screen that proposes films could be read as one. It is not
what that line is about. §2 keeps the project from ever saying where content comes from. This only looks through what the
viewer's own playlist has, as *You may like* on Home has done for a long time.

**What this amends.**

- **§2, "no *discover content* feature".** It means content that the viewer did not bring. Choosing among what they did bring is
  in scope.

**What does not change.** §2 and §4.5: no server, no account, nothing measured. Everything in both features is worked out on
the device and stays on it.

**Three constraints, all of them decisions:**

1. **Nothing is proposed that is not in the viewer's own catalogue**, and never a title, a provider or a playlist they do not
   have.
2. **A "not now" is for one evening.** It is held in memory, written nowhere and teaches the suggestions nothing. Only what
   somebody says on purpose does that: the heart, the thumbs, the eye, and watching it.
3. **What was seen belongs to one profile**, goes with it, and is never sent anywhere.

AC-LIST-01…06 and AC-PICK-01…06 are added to `ACCEPTANCE.md`.
