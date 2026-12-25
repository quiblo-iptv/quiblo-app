# BUG-136: A backup brings back one of two accounts with the same provider

Found on 2026-12-25, reading the export.

## Problem & Motivation

Two accounts with one provider have the same address. Exported and brought back on a new phone, there was one, and the
favourites of both were in it. The live format that was chosen for an account was not in the file at all.

## Environment

- Platform: phone and TV
- Symptom: as above

## Root cause

The file tells sources apart by their address. A user name is not in it, on purpose (AC-DATA-03).

## Scope

- Sources with one address are told apart by their order in the file.
- The live format is in the file.

## Explicit Non-Scope

- Settings and more than one profile's favourites. The file has never had them.
- User names in the file. Two accounts on one panel have the names the viewer gave them.

## Acceptance Criteria

- Two accounts on one panel come back as two, each with its own favourites and format.
- A file from an older version is read as before, and an older version reads a new file as it did.
- Bringing back the same file twice adds nothing.
