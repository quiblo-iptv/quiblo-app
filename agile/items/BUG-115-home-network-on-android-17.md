# BUG-115: on Android 17, a playlist in the home cannot be reached

Found on 2026-12-24 by reading, while building FEAT-044. No report behind it: Android 17 is new.

## Problem & Motivation

A playlist on a computer, a NAS or a box in the same home stops loading on Android 17, in both apps, and the app
says that the server cannot be reached. Nothing says that Android is what stands between them.

## Environment

- Platform: phone and TV, Android 17
- Source: any at an address of the home network. One on the internet is not affected
- Symptom: *could not reach the server*, for a server that every other device reaches

## Root cause

Both apps are built for Android 17, which refuses such an app every connection to or from the home network until
the viewer has allowed it. The app has to ask, and neither did. The phone did not declare the permission at all.

## Scope

- Both apps ask, once while they run, when a source at an address in the home is about to be loaded: added,
  changed, refreshed or brought up to date at launch. The load waits for the answer.
- A name is looked up first, so `http://nas` and `http://nas.local` count as well as `192.168.…`.
- The phone declares `ACCESS_LOCAL_NETWORK`, as the television does (`FREEZE.md` Amendment 17).

## Explicit Non-Scope

- A message of its own after a refusal. The source says it cannot be reached, as before.
- A stream in the home that a playlist on the internet points to. Nothing is asked for before it plays.
- The permission for the scheduled sync, when no screen is up to ask from.

## Acceptance Criteria

- A viewer whose sources are all on the internet is never asked.
- A viewer with one in the home is asked before it loads, and it loads when they say yes.
- A refusal is not argued with while the app runs.
