# BUG-140: the phone's own browser is kept off the home network, and nothing says so

Reported by the owner on 2026-12-25: the page of the QR code does not open on the phone, with the firewall of the
computer switched off too.

## Problem & Motivation

The phone was on the same Wi-Fi, reached the computer, and got the page when something other than the browser asked for
it. Firefox said *Unable to connect*, which reads as if Quiblo were at fault.

## Environment

- Platform: a phone with Android 17, Firefox Nightly 164. Chrome on the same phone is not affected.
- Symptom: as above

## Root cause

Android 17 lets no app reach the home network without *Nearby devices*, and Firefox had been refused it once. Android
does not ask again, and the browser gets the same answer as for a computer that is off. iPhones have the same rule for
every browser but Safari, under the name *Local Network*. `BUG-115` was this in our own apps.

## Scope

- Where a code is shown, on the television and on the desktop, one quiet line says which permission to look at, and that
  another browser may do.

## Explicit Non-Scope

- Finding out by ourselves. A phone that is kept out sends nothing, so there is nothing to notice.

## Acceptance Criteria

- AC-SETUP-05 and AC-REMOTE-01, for a phone whose browser was refused: the screen says what to do.
