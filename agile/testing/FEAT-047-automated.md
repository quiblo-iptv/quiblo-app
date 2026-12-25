# FEAT-047 Automated Tests

- `cargo test --workspace` in `web/desktop/src-tauri`: 28 tests, among them a copied key press, a foreign origin, a
  relay asked without its key, and a form that ends the server. **PASSED** on 2026-12-25.
- `cargo clippy` with every warning an error, and `cargo fmt --check`: **PASSED**.
- `web/test/platform/desktop.test.ts`: the page's half, against a made-up Tauri.
- `web/test/platform/crates.test.ts`: nothing is asked for that the settings do not name.
- `web/test/ui/sources.test.tsx`: a phone's text in a field that is selected, and in one that is open.
- `web/test/ui/update.test.tsx`: a release with no installer in it is not offered.
