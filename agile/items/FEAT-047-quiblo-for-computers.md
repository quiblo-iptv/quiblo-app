# FEAT-047: Quiblo for Windows, macOS and Linux

Asked for by the owner on 2026-12-24: the web app as a Tauri program, so that nobody has to host it.

## Problem & Motivation

A page in a browser may not read what a provider answers, nor play its streams. A program may, and it is installed like
any other.

## Scope

- A window with the web app (FEAT-045) in it, an installer for each system, and the icon.
- What a page cannot do, in Rust: requests to the provider, and a relay on this computer's own address for streams and
  pictures, behind a key made at each start.
- The page a phone opens from the QR code, to set the program up (FEAT-044's page) and to be its remote (the rest of
  FEAT-046).
- F11 for the whole screen.

## Explicit Non-Scope

- A signature that Windows and macOS know. It costs money every year.
- Dolby sound. No web view has it, and the program says so.
- Updating itself. It says when there is a newer version and opens the releases page.

## Acceptance Criteria

- AC-WEB-04 to AC-WEB-06, AC-REMOTE-01 to AC-REMOTE-03.
