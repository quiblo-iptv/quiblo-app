# BUG-117: Down, then OK, throws a filled form away

Found on 2026-12-25 on an Android TV 16 emulator, while comparing the web app with this one.

## Problem & Motivation

On the first launch a viewer types an address, a username and a password with a remote, which takes minutes. The
keyboard closes, they press Down and then OK. The form is gone, and nothing was saved.

## Environment

- Platform: TV
- Screen: adding a playlist or account, changing one, a profile, the film database's key
- Symptom: the remote lands on *Not now*, *Cancel*, *Delete* or *Get a key*, and not on *Save*

## Root cause

Down goes to the control nearest to the middle of the one it leaves. A field is as wide as the form, so its
middle is over the second button.

## Scope

- Down into a form's row of buttons lands on *Save*, in all five forms.

## Explicit Non-Scope

- Asking before a filled form is thrown away. *Cancel* is still one press.
- Left and right between the buttons, and Up from them, which were right.

## Acceptance Criteria

- From the last field, Down and OK sends the form.
- Right from *Save* is still the button beside it.
