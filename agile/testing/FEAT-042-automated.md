# FEAT-042 Automated Tests

`ProfileChooserTest`, Robolectric at `w360dp` in native graphics mode, drawing `ProfileChooserContent`
without a ViewModel.

| Test | Asserts |
| --- | --- |
| `everybody, then Add profile, then Guest, each a tile with its name on one line` | the four tiles shown, each label 1 line; *Who is watching?* |
| `a first run says welcome, and still offers Add profile and Guest` | no profiles → *Welcome to Quiblo*, both tiles |
| `tapping a tile chooses that profile, and Guest starts a session` | `onSelect(Alex)`, one guest |
| `holding a profile opens its editor` | `onEdit(Sam)`, nothing selected |
| `adding offers the television's twelve faces, and saves the one tapped` | 12 faces; *Robin*, face 3 → `offeredFaceKey("Robin", 2)` |
| `a profile with no name cannot be saved, and cancel goes back to the tiles` | Save disabled; Cancel → tiles |

`ManageProfilesTest` still covers rename and delete through `EditProfileDialog`.

## Run result

2026-12-10: all six **PASSED**, with `ManageProfilesTest` (four, its delete taps now scrolling to the
button inside the dialog's scrolling body) and the television's 142 unit tests.
