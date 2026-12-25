# BUG-088: when the logo list cannot be downloaded, every channel on screen downloads it again

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

With *Fill in missing channel logos* on, and the list out of reach, opening Live asks for it once for each
channel without a logo, one after another, and again for each one scrolled to. It is a file of several
megabytes, and the host is a free public one.

## Environment

- Platform: both
- Setting: missing channel logos, which is off unless it is turned on
- Symptom: data used and a slow Live screen for as long as the list is out of reach

## Root cause

A lock made the rows of a screen share one download, by having the rest find it done. When it failed
there was nothing to find, so each row took its turn and started it over.

## Scope

- A download that failed is not started again for a quarter of an hour, unless the setting is turned on
  again.
- A download cut short because the viewer left is not one that failed.

## Explicit Non-Scope

- Showing the failure. A channel without a logo keeps its placeholder, as before.

## Acceptance Criteria

- One request for the list, however many channels ask.
