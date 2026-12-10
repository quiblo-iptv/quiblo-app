# BUG-068 Automated Tests

Robolectric, at `w360dp`, in **native graphics** mode. Lines are counted from the text's own layout,
so "one line" is asserted rather than a width in pixels. The legacy graphics mode measures every
string as having no width, and in it these tests passed against the very row they were written for.

| Test | Asserts |
| --- | --- |
| `NarrowSettingsButtonsTest` `the film information buttons are each one line on a narrow phone` | *Save and check*, *Turn off*, *Get a key* → 1 line each |
| `NarrowSettingsButtonsTest` `the film information buttons stay one line at a large font size` | the same, at font scale 1.3 |
| `NarrowSettingsButtonsTest` `the profile buttons stay one line at a large font size` | *Switch profile*, *Manage profiles* → 1 line each |
| `PlayerTopBarTest` `on a portrait phone the title has the width of the bar and at most two lines` | *Dandadan - Dandadan S01E01*: 1–2 lines, wider than 200dp |
| `PlayerTopBarTest` `on a portrait phone the buttons sit on a line below the title` | first button's top ≥ the foot of Back |
| `PlayerTopBarTest` `on a landscape phone the title stays beside the buttons, on one line` | `w800dp`: 1 line; first button level with Back |
| `PlayerTopBarTest` `with the lock parked on the right, the last button keeps clear of it` | last button ends ≥ 56dp from the right edge |

## Run result

2026-12-10, in a container with SDK 37 and Robolectric's Android 14 image:

- Against the fixed code: all seven **PASSED**.
- Against the old Film information row (`MetadataSettingsCard.kt` from `0.36.0`): both film
  information tests **FAILED** — *Get a key* laid out in more than one line.
- With the player's bar forced back to a single row: both portrait tests **FAILED**.
- The full unit suites of `:feature:designsystem`, `:feature:settings`, `:feature:player`,
  `:feature:series`, `:app` and `:app-tv` (257 tests): **PASSED**. `detektAll`: no issues.
  `lintDebug` on both apps: no errors, and no warning in a line this change wrote.
