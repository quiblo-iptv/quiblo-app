# BUG-086: a closed account is asked again and again in the background

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

An account expires, or its provider blocks it for asking too often. The scheduled sync asks it again after
half a minute, then a minute, and so on up to every five hours, and never stops. A provider that blocks
for asking sees it still being asked. Every other source is downloaded again each time too.

## Environment

- Platform: both
- Source kind: any
- Symptom: a provider's block that does not lift; data and battery used while the app is closed

## Root cause

`CatalogueSyncWorker` answered *retry* to any failure of any source. WorkManager puts no limit on
retries, so the four days the sync is meant to wait never began.

## Scope

- Only failures that may pass are retried: no network, a timeout, a host that does not answer, a server
  error of 500 and up, and an unknown one.
- Seven attempts, about half an hour, and then the next interval.

## Explicit Non-Scope

- Which sources a retry loads. It is still all of them, as the comment in the worker explains.
- `PopularTitlesWorker`. What it retries is a failure on the device, not an answer from outside.

## Acceptance Criteria

- A closed or blocked account is asked once every four days, and when the app is opened.
