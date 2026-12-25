# BUG-140 Implementation Plan

## Approach

One string of the television app, `tv_setup_page_blocked`, under the line about privacy. `npm run strings` brings it to
the web app, which shows it with the setup's code and with the remote's until a phone is connected.

## Files Touched

- `app-tv/src/main/res/values/strings.xml`, `TvPhoneSetup.kt`, `TvPhoneSetupTest.kt`
- `web/src/ui/phone.tsx`, `strings.android.ts`, `web/test/ui/sources.test.tsx`
- `agile/items|plans|testing/BUG-140-*`, `CHANGELOG.md`

## Risks & Rollback

- Two more lines on a screen that has to fit in 540 dp. Rollback: revert the commit.
