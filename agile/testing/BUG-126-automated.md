# BUG-126 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvSettingsOpensWithTheRemoteTest` | Settings open on *Profile*, or on *Manage* after the playlists; the playlists open on *Add one from your phone* |

## Run result

2026-12-25: `:app-tv` in full and detekt **PASSED**; the three new tests fail without the change. Seen on the Android
TV 16 emulator before and after.
