# BUG-144 Automated Tests

- GitHub's own reader of workflow files (`@actions/workflow-parser`) finds nothing wrong in the five of them, sees
  `release.yml` call `desktop.yml`, and refuses it when the tag is spelled wrong: **PASSED** on 2026-12-25.
