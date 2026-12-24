# BUG-087: the app closes on every start after the device loses its keys

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A phone is restored from a backup onto another one, or a television's update replaces its keystore. The app
opens and closes at once, every time, until its data is cleared.

## Environment

- Platform: both
- Symptom: a crash on every start, on a device where the app has worked

## Root cause

The Movie Database key is stored encrypted, and reading it throws when the device's key is gone. The
provider's password is stored the same way and that file has a way back: it is deleted and started again.
`TmdbKeyStore` had none, and it is read as the browse screen opens, where nothing catches it. It is read
whether or not a key was ever entered.

## Scope

- Both files open through one class, with the recovery the credentials already had.
- A value that cannot be decrypted in a file that opens is read as nothing, in both.

## Explicit Non-Scope

- Replacing the deprecated library. `EncryptedCredentialStore` says why that is separate work.
- Saving the old key. It cannot be read by anything any more.

## Acceptance Criteria

- The app opens with the key gone, posters are off, and entering the key again turns them on.
