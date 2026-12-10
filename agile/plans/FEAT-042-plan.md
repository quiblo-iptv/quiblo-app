# FEAT-042 Implementation Plan

## Approach

1. `GeneratedFacePicker.kt` in `:feature:designsystem` (replacing `AvatarFacePicker.kt`):
   `OFFERED_FACE_COUNT`, `offeredFaceSeed`, `offeredFaceKey`, and a picker of twelve `BoringAvatar`s
   in a `FlowRow` four to a line, the chosen one ringed in the primary colour, each a radio button
   for TalkBack ("Face 3 of 12").
2. `TvProfileScreen`: `avatarSeed` and `AVATAR_CHOICES` come from (1).
3. `ProfileGate`: `ProfileChooser` keeps the ViewModel and the editor; `ProfileChooserContent` draws
   — the heading, a `FlowRow` of round tiles that sink a little when pressed, and `AddProfile`.
4. `EditProfileDialog`: `GeneratedFacePicker` with nothing chosen, a preview of the face Save keeps,
   and a scrolling body.

## Files Touched

- `feature/designsystem/.../GeneratedFacePicker.kt` (new), `AvatarFacePicker.kt` (removed),
  `AvatarFace.kt` (comment)
- `app/.../ui/ProfileGate.kt`, `app/src/main/res/values/strings.xml`, `app/build.gradle.kts`
  (Robolectric and Compose UI test, as `:app-tv` has)
- `feature/settings/.../ManageProfiles.kt`, its `strings.xml`
- `app-tv/.../profiles/TvProfileScreen.kt`
- Test: `ProfileChooserTest`
- `agile/items|plans|testing/FEAT-042-*`, `CHANGELOG.md`

## Risks & Rollback

- Risk: somebody who liked a symbol cannot pick it again. They keep it until they change it.
- Rollback: revert the branch commit.
