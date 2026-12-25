# FEAT-044 Implementation Plan

`docs/FREEZE.md` Amendment 14 is the decision, with what it costs.

## Approach

1. **`SetupServer`** listens on the home address and a free port, and `receive()` returns the first complete
   form with the server already closed. It knows two requests. Written here and not taken from a library:
   Ktor's server would be the largest thing in the app, for one page.
2. **`SetupKey`** is thirty-two random bytes for one code. The link is `http://address:port/#key`, and what is
   after the `#` never leaves the phone. The page seals the form with it.
3. **The cipher in the page is written by hand**, because browsers give their own only to pages with a
   certificate. It is checked against another implementation.
4. **`SetupPage`** fills the page's words in from `strings.xml`.
5. **`TvPhoneSetup`** owns the server's life: it runs in the composition and only while the app is in front.
6. **The QR code** is encoded by ZXing's core, Apache 2.0, and drawn on a canvas.

## Files Touched

- `app-tv/.../setup/`, `app-tv/src/main/res/raw/tv_setup_page.html`
- `app-tv/.../ui/sources/TvPhoneSetup.kt`, `TvSourcesScreen.kt`, `.../ui/consent/TvConsentScreen.kt`, `strings.xml`
- `app-tv/src/main/AndroidManifest.xml`, `.github/workflows/ci.yml` (the permission list)
- `gradle/libs.versions.toml`, `app-tv/build.gradle.kts`, `ThirdPartyLicense.kt`, `docs/LICENSES.md`
- `docs/FREEZE.md`, `docs/ACCEPTANCE.md`, `README.md`
- `agile/items|plans|testing/FEAT-044-*`, `CHANGELOG.md`

## Risks & Rollback

- A guest network that keeps devices apart, or a phone on mobile data, cannot reach the set. The screen says
  what is needed and the form is one press away.
- Rollback: revert the commit. Nothing it stores is new.
