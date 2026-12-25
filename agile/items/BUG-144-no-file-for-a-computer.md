# BUG-144: a release has no file for a computer

Reported by the owner on 2026-12-25, after 0.39.1 came out with the Back button that was made for Windows and without
the program that has it.

## Problem & Motivation

The computers are on the list of what Quiblo runs on, and somebody who opens the newest release finds nothing there for
one. The program does not mention such a release either, because it looks for its own file.

## Environment

- 0.39.0, until the installers were made for it, and 0.39.1

## Root cause

`desktop.yml` waited for somebody to start it by hand. That was to save three machines ten minutes, the reason stood
only in the file, and the owner was never asked.

## Scope

- Every release builds the installers for Windows, macOS and Linux and adds them.

## Explicit Non-Scope

- 0.39.1, which is the same program for everything else and is followed by this one.
- Signing them.

## Acceptance Criteria

- A release that nobody touched has a file for each of the three.
