# BUG-124 Automated Tests

| Test | Asserts |
| --- | --- |
| `TvGuidePanelTest` | *On now* is still shown after the listing is stored again; Up, Down and Left stay in the panel; an empty one holds the focus |
| `TvLongListReturnTest` | closing a channel's listing puts the focus on that channel |

## Run result

2026-12-25: `:app-tv` in full and detekt **PASSED**; the four new tests fail without the change. Seen on the Android
TV 16 emulator before and after.
