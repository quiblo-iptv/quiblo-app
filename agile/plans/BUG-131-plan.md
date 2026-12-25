# BUG-131 Implementation Plan

## Approach

`Modifier.onBackKey(closes, close)` takes the key when there is something here to close, and closes it when the key
comes up. An up that was cancelled is one Android has already acted on, and is let go.

## Files Touched

- `app-tv/src/main/kotlin/dev/quiblo/tv/ui/common/TvBackKey.kt` (new)
- `app-tv/src/main/kotlin/dev/quiblo/tv/ui/common/TvTextField.kt`
- `app-tv/src/main/kotlin/dev/quiblo/tv/ui/player/TvPlayerScreen.kt`, `TvPlayerBackKeys.kt`
- `app-tv/src/test/kotlin/dev/quiblo/tv/ui/player/TvBackIsOneStepTest.kt` (new)
- `agile/items|plans|testing/BUG-131-*`, `CHANGELOG.md`

## Risks & Rollback

- A remote that sent only the first half of a press would do nothing. None is known, and Android's own Back needs both.
- Rollback: revert the commit.
