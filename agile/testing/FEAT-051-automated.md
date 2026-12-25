# FEAT-051 Automated Tests

- `web/test/ui/frame.test.tsx`: each button, the middle one both ways, the edge against a button and another button of
  the mouse, the arrows, the mouse at rest, and full screen.
- `web/test/platform/desktop.test.ts`: no frame where the system draws one, how the window is after each change, and
  what the program is asked.
- `npm run check`, `cargo test --workspace`, `cargo clippy` with every warning an error: **PASSED** on 2026-12-25.
