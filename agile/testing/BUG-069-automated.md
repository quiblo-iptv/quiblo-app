# BUG-069 Automated Tests

| Test | Asserts |
| --- | --- |
| `LaunchSyncTest` `every source is asked, and merged rather than replaced` | `refresh(id, merge = true)` once per source, never a replace |
| `LaunchSyncTest` `a provider that is down does not cost the one after it` | the second source is still refreshed |
| `LaunchSyncTest` `a sync that throws neither stops the others nor reaches the splash` | `check()` returns; the second source is refreshed |
| `LaunchSyncTest` `with no sources there is nothing to ask and nothing to wait for` | no refresh |
| `LaunchSyncTest` `two callers at once are one sync` | one refresh for two concurrent `check()` |
| `LaunchSyncTest` `the next launch asks again` | two refreshes for two launches in one process |
| `LaunchSyncTest` `a splash that stops waiting does not stop the sync` | the caller cancelled, the refresh still completes |
| `LaunchSyncTest` `coming back to an app left open asks again` | a refresh on `checkOnReturn()` three hours later |
| `LaunchSyncTest` `coming back moments after the last answer asks nothing` | no refresh a minute later |
| `LaunchSyncTest` `a launch asks however recently the last one did` | `check()` refreshes a minute after a return did |
| `LaunchSyncTest` `a clock that went backwards counts as stale` | a refresh when the clock moved back three hours |
| `CatalogueMergeTest` `a provider with nothing new costs no write at all` | the merge returns 0 |
| `CatalogueMergeTest` `one new title costs one row` | returns 1; three rows stored |
| `CatalogueMergeTest` `a title the provider has re-dated is written, and only that one` | returns 1; the new date stored |
| `CatalogueMergeTest` `a key the provider lists twice settles on the later listing and then stays put` | the later name on the original id; a second merge returns 0 |

The seven existing `CatalogueMergeTest` cases cover what the merge kept doing: ids, first-seen
dates, the provider's date, dropped titles, favourites and resume points.

## Run result

2026-12-12, in a container with SDK 37. Maven Central answered most of the build's downloads with
`429 Too Many Requests`, so only part of this could be run there:

- `LaunchSyncTest`: all eleven **PASSED**.
- `:core:database` main and test sources **compiled**, Room's processor included, so the new query
  and the merge are type- and SQL-checked.
- `CatalogueMergeTest`: **not run** — Robolectric's runtime could not be downloaded.
- `:app` and `:app-tv`: **not compiled** — their dependencies could not be downloaded. The edits to
  `MainActivity`, `QuibloApp` and `TvApp` are unverified by a compiler.
- `detektAll`, `lint`: **not run**.

CI is the first full run.
