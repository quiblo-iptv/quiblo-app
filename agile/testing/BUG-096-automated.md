# BUG-096 Automated Tests

None that would fail without the fix. The gate is private and draws the whole app, with its database, its
stores and its network behind it, and the fault is a race between a frame and a write. A test of a copy
of the arrangement would prove Compose's own rule about scopes and nothing about this file.

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` in full, which includes `TvBackToExitTest`
on what Back means. The fix itself is for the sweep.
