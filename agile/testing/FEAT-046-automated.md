# FEAT-046 Automated Tests

| Test | Asserts |
| --- | --- |
| `HidReportsTest` | every printable character has a key of its own; shift; keys come up again; other alphabets are refused whole; the reports are as long as the descriptor says |
| `RemoteViewModelTest` | a sent text leaves the field, a text that cannot be typed stays and says why; the order of the keys |
| `RemoteScreenTest` | what the permission is for is read before it is asked for; the way back from a refusal; a known set; Bluetooth off; each key of the pad; headphones are not offered as a television |

## Run result

2026-12-25, Windows 11, JDK 21, SDK 37: **PASSED** — `:feature:remote` in full, `:app` and `:feature:settings` in
full, with detekt and `:app` lint.

On an Android 16 emulator: the permission was asked for by the button and not before; Android registered the keyboard
when it was given, and unregistered it when the screen was left; the question to be visible came up.

**Not run:** a real phone with a real television. No key has been received by anything yet. That is the first thing
to try.
