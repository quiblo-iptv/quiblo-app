# FEAT-044: set the television up from a phone

Asked for by the owner on 2026-12-24: typing a username, a server address, a password and a Movie Database key
with a television remote is miserable, so let the viewer scan a QR code instead. And not the way everybody
else does it, through a server outside: a microscopic one inside the television app, which opens a page in the
phone's browser, takes what is saved, stores it, closes, and never runs again.

## Problem & Motivation

The first launch asks for an address, a name, a password and a key. With four arrows and an on-screen keyboard
that is several minutes, in front of whoever is in the room, before the app has shown anything at all.

## Scope

- **The first launch's playlist page** offers *Use your phone* first, then *Type it here* and *Skip for later*.
- **Settings, Playlists and accounts** offers *Add one from your phone* above the form.
- **The code's page on the television**: the QR code, three steps in words, and *Type it here instead*.
- **The phone's page**: address, username, password, name, and a Movie Database key with the link to get one.
- **After Save** the television loads the playlist and says how it went, as it does for the form. A key that
  the service accepts means the first launch does not ask for one again.
- With no home network, or with Android 17's permission refused, the screen says which and offers the form.

## Explicit Non-Scope

- The phone app. The page opens in any phone's browser, with nothing to install.
- Editing an account from a phone.
- Restoring a backup this way.
- A code that can be typed. The key in it is forty-three characters, which is what this is meant to end.

## Acceptance Criteria

- AC-SETUP-01 to AC-SETUP-05.
