# BUG-068 Automated Tests

Robolectric, at `w360dp`. Lines are counted from the text's own layout, so "one line" is asserted
rather than a width in pixels.

| Test | Asserts |
| --- | --- |
| `NarrowSettingsButtonsTest` `the film information buttons are each one line on a narrow phone` | *Save and check*, *Turn off*, *Get a key* → 1 line each |
| `NarrowSettingsButtonsTest` `the film information buttons stay one line at a large font size` | the same, at font scale 1.3 |
| `NarrowSettingsButtonsTest` `the profile buttons stay one line at a large font size` | *Switch profile*, *Manage profiles* → 1 line each |
| `PlayerTopBarTest` `on a portrait phone the title has the width of the bar and at most two lines` | *Dandadan - Dandadan S01E01*: 1–2 lines, wider than 200dp |
| `PlayerTopBarTest` `on a portrait phone the buttons sit on a line below the title` | first button's top ≥ the foot of Back |
| `PlayerTopBarTest` `on a landscape phone the title stays beside the buttons, on one line` | `w800dp`: 1 line; first button level with Back |
| `PlayerTopBarTest` `with the lock parked on the right, the last button keeps clear of it` | last button ends ≥ 56dp from the right edge |
