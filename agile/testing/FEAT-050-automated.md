# FEAT-050 Automated Tests

- `bridge/src/firewall.rs`: four tests. The program's own rule is enough, one that blocks wins, a yes for one kind of
  network is not one for the other, and rules for another program, direction, protocol, port or address say nothing.
- `web/test/platform/desktop.test.ts`: the page asks the program, and no answer is a no.
- `web/test/ui/sources.test.tsx`: nothing listens before *Allow*, a no is said and can be tried again, the focus goes
  on when the button goes away, and nothing is asked where the phone is let in already.
- `cargo test --workspace`, `cargo clippy` with every warning an error, `cargo fmt --check`, `npm run check`:
  **PASSED** on 2026-12-25, 32 tests in Rust and 718 in the page.
