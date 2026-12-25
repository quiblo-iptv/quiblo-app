# FEAT-051 Implementation Plan

## Approach

The window is made in `main.rs` in place of by the configuration, without the system's decorations except on macOS.
Tauri keeps the shadow, the round corners and the edges to resize by. Two commands: `window_size` says whether it is
normal, maximised or in full screen, and nothing where the system draws the frame; `frame` does what was pressed.

`frame.tsx` draws it. It lies over the app and takes no room, so `units.ts` and every layout stay as they are. The
buttons are in pixels because they are the desk's, with a limit in dp so that they never reach the face in the bar.

## Files Touched

- `web/desktop/src-tauri/src/main.rs`, `build.rs`, `capabilities/main.json`, `tauri.conf.json`
- `web/src/ui/frame.tsx`, `app.tsx`, `styles.css`, `strings.ts`, `web/src/platform/platform.ts`, `desktop.ts`
- `web/test/ui/frame.test.tsx`, `web/test/platform/desktop.test.ts`
- `agile/items|plans|testing/FEAT-051-*`, `CHANGELOG.md`

## Risks & Rollback

- A page that does not load leaves a window without buttons. Alt+F4 closes it, and so does the taskbar.
- Rollback: revert the commit.
