<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->

# Releasing

## The signing key

**The keystore is the single irreplaceable artefact in this project.** Android identifies
an app by its signing key; lose it and no existing install can ever be upgraded again. The
only remedy is a new application id, which is a new app to every user.

Back it up somewhere that survives losing this machine, and keep the passwords with it but
not in the same file.

Create one once:

```bash
keytool -genkeypair -v \
  -keystore quiblo-release.jks \
  -alias quiblo \
  -keyalg RSA -keysize 4096 -validity 10000
```

`-validity 10000` is about 27 years. A key that expires during the app's life cannot sign
an upgrade, so this is deliberately long.

## Building a signed release locally

Create `keystore.properties` in the repository root — it is gitignored, along with `*.jks`
and `*.keystore`:

```properties
storeFile=/absolute/path/to/quiblo-release.jks
storePassword=…
keyAlias=quiblo
keyPassword=…
```

Then:

```bash
./gradlew :app:assembleRelease :app-tv:assembleRelease :app-remote:assembleRelease
```

**A release is three APKs, and previews beside them.** `:app` is the phone app (`dev.quiblo.player`), `:app-tv` is the
television app (`dev.quiblo.tv`), `:app-remote` is Quiblo Remote (`dev.quiblo.remote`). They are separate application
ids, not flavours: separate installs, separate data, and a user may well have all of them. They are signed with the
same key — losing it loses the upgrade path for every one.

Without those values the build still succeeds and produces `app-release-unsigned.apk`. It
is never signed with the debug key as a fallback: an APK silently signed with a throwaway
key cannot be upgraded over a real install, and the failure would only surface for users.

## Releasing through CI

**A merge to main is a release.** `.github/workflows/release-on-main.yml` runs on every push
to `main` and does four things in order, each gated on the one before it:

1. **Plan.** Reads every commit since the last tag and decides whether this merge releases at
   all, and as what — `feat:` is a minor, `fix:` is a patch, anything else releases nothing, and
   a `versionName` set by hand is a release request in its own right. Seconds, and it runs first
   **so that nothing expensive happens for a merge that will publish nothing.**
2. **Gate.** The same job a pull request has to pass, reused from `ci.yml` rather than
   copied: assemble, unit tests, detekt, parser coverage, the licence check and Android Lint.

   **It is skipped only when nothing will be published *and* the merge changed nothing but
   prose.** Those are two conditions and both are load-bearing. A merge that will publish always
   runs the gate, even if that merge was itself a typo fix — because the release class is read
   from every commit since the last tag, so a `feat:` whose own run was cancelled can be
   published by the next merge along. Skipping on "this push was prose" alone would put an APK
   out that no gate had ever seen.
3. **Version.** Reads `versionName`/`versionCode` from `app/build.gradle.kts`, bumps the
   patch and the code, writes both into **both** build files, commits that to `main` as
   `chore(release): <version> [skip ci]` and tags it `v<version>`. It refuses to go on if
   the two application ids disagree about where they are starting from, or if the tag
   already exists. The push is made with `GITHUB_TOKEN`, which by design starts no further
   workflow run, so this cannot loop.
4. **Publish.** Calls `release.yml` with the new tag.

So the version to be released is decided by the workflow, not by you, and the numbers in the
build files are the record of what has already shipped. To release something other than the
next patch — a minor, a major, or a pre-release — set the version in both build files in the
pull request itself and the bump moves on from there. **It publishes one step past what it
finds**, so write the version *before* the one you want: `1.0.0-beta.0` to release
`1.0.0-beta.1`.

`versionName` accepts `X.Y.Z` and `X.Y.Z-<alpha|beta|rc>.N` and nothing else; anything else
stops the lane with a message rather than being truncated to three numbers. A pre-release
advances its own counter — `-beta.1` → `-beta.2` — whatever the commits contain, and is
published with `prerelease: true` so it never stands on the releases page as the current
version. Moving from beta to rc, or rc to final, is a deliberate edit in a pull request.
[`RELEASE-MANAGEMENT.md`](RELEASE-MANAGEMENT.md) §3–§6 says what each stage claims.

Nothing needs to be tagged by hand. Tagging `v*` still runs `release.yml` directly, and so
does running it from the Actions tab with a tag as input — both remain for a release that has
to be cut from somewhere other than the head of `main`. Those two paths run the full gate
first; the merge path does not, because it has just run it on the same tree.

`release.yml` builds, assembles the three signed releases, enforces the 25 MB budget (AC-NFR-02)
on each, attaches all six files, and **publishes** the release. Two more jobs then build `web/`: one
adds the packages for LG and Samsung, and one calls `desktop.yml` for the computers. They cannot hold the APKs back: by
then they are out.

| Asset | What it is |
|---|---|
| `quiblo-<tag>.apk` | Phone and tablet, `dev.quiblo.player` |
| `quiblo-tv-<tag>.apk` | Android TV / Google TV, `dev.quiblo.tv` |
| `quiblo-remote-<tag>.apk` | Quiblo Remote for phones, `dev.quiblo.remote` |
| `quiblo-webos-<tag>.ipk` | LG televisions, a preview |
| `quiblo-tizen-<tag>-unsigned.wgt` | Samsung televisions, a preview. Whoever installs it signs it |
| `quiblo-desktop-<tag>-…` | Windows, macOS and Linux, a preview. About ten minutes after the rest |
| `….sha256` | One per file |

### The desktop program

Its installers are made with every release, on three machines at once. When one of them fails, the others are still
added and the run is red: *Re-run failed jobs* is enough. For a release that has none:

```bash
gh workflow run desktop.yml -f tag=v1.2.3
```

They are added to that release. Nothing is signed: a certificate that Windows and Apple know costs money every year.
`web/package.json` holds the version of everything in `web/`. The bump above writes it with the Android apps', and a
test fails when they differ.

The names differ because the artefacts are not interchangeable, and the failure is quiet:
the phone APK installs happily on a television and then never appears in its launcher,
because only `:app-tv` declares `LEANBACK_LAUNCHER`.

Required repository secrets:

| Secret | What it holds |
|---|---|
| `QUIBLO_KEYSTORE_BASE64` | The `.jks`, base64-encoded (`base64 -w0 quiblo-release.jks`) |
| `QUIBLO_KEYSTORE_PASSWORD` | Keystore password |
| `QUIBLO_KEY_ALIAS` | Key alias |
| `QUIBLO_KEY_PASSWORD` | Key password |

The decoded keystore is written to the runner's temp directory, outside the workspace, and
deleted in an `always()` step so it is removed even when a build fails.

## What a pull request actually runs

`ci.yml` reports the same checks on every pull request, and how long they take depends on what
was touched:

| Job | When | Roughly |
| :---- | :---- | :---- |
| **What changed** | Always | Seconds. Reads the diff against the base branch and decides whether this is prose |
| **Guards** | Always | Under a minute. The leaked-playlist and forbidden-brand greps, the GPLv3 headers, the enum-name rule, and a parse of every workflow file. No JDK, no Android SDK — every one of them is a grep |
| **Build, test and analyse** | Only when something other than prose and `web/` changed | Ten to eighteen minutes |
| **Web app and packages** | Only when `web/` changed, or something in the Android apps that it is made from | A few minutes. The types, the tests, both television packages, the desktop program's Rust without its window, and its licences |
| **Gate** | Always | The one to require in a branch rule |

**Prose means `*.md` at the root, `docs/*.md`, `agile/*.md` and `LICENSE`.** Two exceptions are
deliberate and worth knowing:

- **`docs/LICENSES.md` and `docs/LICENSES-DESKTOP.md` are not prose.** The first is generated from the release runtime classpath and
  `licenceCheck` compares the two, so editing it by hand is precisely the change that needs the
  build that would catch it.
- **`.github/**` is not prose.** A workflow change is the one kind of change whose entire risk is
  that it does not work, and this repository has already published nothing while looking green
  because a workflow could not be parsed.

**Anything not named is code.** A new directory nobody thought about gets the full build, and the
cost of a wrong guess is a slow pull request rather than an unbuilt one.

**Require `Gate` in a branch rule, never `Build, test and analyse`.** A required check that does
not run is not a pass — it is a pull request that can never be merged, and `Build` is skipped by
design on a prose change. `Gate` always reports: it fails if a needed job failed, and passes if a
needed job was skipped.

## Checklist before merging to main

Since a merge publishes, this is a checklist for the pull request rather than for a tag.
Steps 1 and 2 of the old list are now the workflow's job — the gate proves the build, and the
bump is automatic — which leaves the ones no runner can do:

1. The signed release APKs have been installed **over** a previous release and launched —
   R8 breaks reflection at runtime, not at build time, so a green build proves nothing
   about whether the app starts. `:app-tv` depends on the `:feature:*` modules for their
   ViewModels only, so it is the build most likely to have been shrunk too far.
2. Smoke test on a real device: add a source, play something, export and re-import. Then
   the same on the television, with the remote as the only input device.
3. `docs/ACCEPTANCE-SWEEP.md` §5 and §6 are clear, including the AC-TV-\* rows.
4. Confirm the size checks passed rather than assuming it.
5. **Open a screen the change touches, on a device or an emulator.** A green gate is not a
   running app: Koin resolves a module's dependencies only when something first asks for
   one, so a mis-wired `single { … }` compiles, passes detekt, passes lint, passes every
   unit test, and then takes the app down on the screen that needed it. That is exactly how
   `0.2.0` shipped a Live tab that crashed on being opened.
