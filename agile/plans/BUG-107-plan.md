# BUG-107 Implementation Plan

## Approach

1. The feed clears the chosen category when the list of categories arrives without it. The one value is
   cleared, because the paged list reads it too.
2. The feed is built for a source **and** a profile. When the profile changes, the old feed is stopped first,
   then what it held is cleared, and then the new one starts. The order matters: an old feed that sees an
   empty slider fills it from its own rows.

## Files Touched

- `feature/browse/.../BrowseViewModel.kt`, `.../di/BrowseModule.kt`, `.../BrowseViewModelTest.kt`
- `agile/items|plans|testing/BUG-107-*`, `CHANGELOG.md`

## Risks & Rollback

- Switching profile shows a spinner for a moment where the last person's rows used to be.
- Rollback: revert the commit.
