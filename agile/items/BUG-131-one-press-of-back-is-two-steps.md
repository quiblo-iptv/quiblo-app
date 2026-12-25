# BUG-131: On Android 16 one press of Back takes two steps

Found on 2026-12-25 on an Android 16 television emulator.

## Problem & Motivation

- In the player, Back with the controls up is to hide them and stay (AC-TV-06). It left the film.
- In a form, Back is to put down the field that is being typed in. It left the form, and everything typed into it was
  gone: an address, a user name and a password that took minutes with a remote.

## Environment

- Platform: TV, from Android 16. On older ones each press was one step, and still is.
- Symptom: as above

## Root cause

`BUG-032` answers Back both as a key and as a call from the back dispatcher, because some remotes only ever send the key.
It acted when the key went down, and counted on Android not calling the dispatcher for a key that was taken.

That is no longer so. An app made for Android 16 gets a press both ways: down to the view, and on its way up to the
dispatcher, whatever the view did with it. The key hid the controls, and the dispatcher found nothing to hide and left.
The text field had the key only, so the same press went on to the screen it is on.

## Scope

- Back as a key acts when it comes up, in one place both use (`TvBackKey.kt`). Of the view and the dispatcher only one
  ever sees that.
- The text field listens to the dispatcher too.

## Explicit Non-Scope

- What Back does at each step, which is `tvPlayerBackAction` and unchanged.
- The phone, which only ever used the dispatcher.

## Acceptance Criteria

- One press of Back takes one step in the player and in a field, on Android 16 and before it.
