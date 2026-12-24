# BUG-098 Implementation Plan

## Approach

Hold a `TextFieldValue` inside the editor, which carries the cursor, and start it at the end. The text is
still the caller's: what is drawn is `edited.copy(text = value)`, which is what the plain-string field does
inside itself, so a field emptied from outside behaves as it did.

## Files Touched

- `app-tv/.../common/TvTextField.kt`
- `app-tv/.../common/TvTextFieldCursorTest.kt` (new)
- `agile/items|plans|testing/BUG-098-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
