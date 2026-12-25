# BUG-144 Implementation Plan

## Approach

`release.yml` calls `desktop.yml` once the Android apps are out, beside the job for LG and Samsung. However a release is
started, it goes through there. By hand it still works, for a release that has none.

## Files Touched

- `.github/workflows/release.yml`, `desktop.yml`, `docs/RELEASING.md`
- `agile/items|plans|testing/BUG-144-*`, `CHANGELOG.md`

## Risks & Rollback

- A machine that GitHub does not give makes the run red, with the release out and the other files on it. The failed job
  can be run again alone. Rollback: revert the commit.
