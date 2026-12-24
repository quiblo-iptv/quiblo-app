# BUG-082 Implementation Plan

## Approach

1. `:core:common` gains `releaseYear` and `withoutReleaseYear`, and takes `withoutLanguageTag`, written for
   `BUG-081`, from `:source:tmdb`: a year after nothing but a language is the title.
2. `TitleCleanup` uses them, removes accents, and keeps every Latin letter.
3. `cleanedForDisplay` uses `withoutReleaseYear`, and falls back to less cleaning when nothing is left.

`:source:tmdb` now depends on `:core:common`, as `:source:xtream` does. That module is plain Kotlin so
that sources can.

## Files Touched

- `core/common/.../ReleaseYear.kt`, `…/LanguageTag.kt` (new), `…/TitleScript.kt`
- `source/tmdb/.../TitleCleanup.kt`, `source/tmdb/build.gradle.kts`
- `TitleScriptTest`, `TmdbTest`, `TitleIdentityTest`
- `agile/items|plans|testing/BUG-082-*`, `CHANGELOG.md`

## Risks & Rollback

- As with `BUG-081`, a title whose cleaned form changed is stored again at the next refresh of its source.
- Cleaning a title takes longer. Measured: see the test record.
- Rollback: revert the commit, and refresh.
