# FEAT-052 Automated Tests

- `core/remote`: the whole conversation from both ends, a wrong number, a third device in between, a press that is heard
  and sent again, a phone that was forgotten, and the recorded conversation.
- `web/desktop/src-tauri/bridge/src/remote.rs`: the same in Rust, with the same recording.
- `app-tv`: `TvReceiverTest`, `ActivityHandsTest`, `RemoteMemoryTest`, `TvTypingTest`, `TvRemoteScreenTest`.
- `core/datastore`: `EncryptedRecordTest`.
- `web/test/ui/remote-app.test.tsx`, `web/test/platform/desktop.test.ts`.
- `app-remote`: `RemoteLinkTest` against a real receiver behind a made-up radio, `TypingTest`, `QuibloMemoryTest`, and the
  pages: `FindPageTest`, `ComparePageTest`, `PadPageTest`.
- The permission gate of `ci.yml`, run here on the three apps, and once with `BLUETOOTH_SCAN` taken off its list, to see
  it fail: **PASSED**.
- `./gradlew test detektAll coverageAll licenceCheck lint` and the three release builds on 2026-12-25: **PASSED**, but for
  `MigrationTest`, 14 tests that cannot run on Windows and do on GitHub. `npm run check` and 738 web tests: **PASSED**.
