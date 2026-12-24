# BUG-098: editing a filled field starts before its first letter

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

On the television, open an account to correct the end of its address. The cursor is in front of the first
letter, so what is typed goes there, and the remote has to walk past every letter to reach the end. The
delete key does nothing at all from where the cursor starts.

## Environment

- Platform: TV
- Screen: any field that already holds something (an account, a profile's name, the search)
- Symptom: new text goes in front of the old

## Root cause

A field handed a plain string starts with its cursor at 0. On a phone a finger puts it where it belongs.
Here the field is opened by a press of the remote and nothing else ever places it.

## Scope

- The cursor starts after the last letter.

## Explicit Non-Scope

- The cursor keys, which walk the text as before.

## Acceptance Criteria

- What is typed into a filled field is added at its end.
