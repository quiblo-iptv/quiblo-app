# FEAT-053 Automated Tests

- `web/test/core/remote.test.ts`: the recorded conversation, a wrong number, a press that is sent again, and a phone that
  was forgotten.
- `web/test/platform/webos-service.test.ts`: the service over real sockets: the question, a call, messages in pieces,
  silence, a stranger from outside the house, and closing. `webos-remote.test.ts`: the page's side of it.
- `web/test/platform/packages.test.ts`: the service is in the package. `test/ui`: the words, the row and the typing.
- `core/remote`: `HomeProtocolTest`, with the same bytes as the service's test, and which addresses are of the house.
- `app-remote`: `HomeQuibloRadioTest` over real sockets, `RemoteLinkTest` with two radios, `FindPageTest`.
- `npm run check`, with 770 tests, on 2026-12-25: **PASSED**.
- `./gradlew test detektAll coverageAll licenceCheck lint` and the three release builds on 2026-12-25: **PASSED**, but for
  `MigrationTest`, 14 tests that cannot run on Windows and do on GitHub.
- The permission gate of `ci.yml`, run here on the three apps: **PASSED**.
