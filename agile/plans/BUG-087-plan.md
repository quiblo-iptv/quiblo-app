# BUG-087 Implementation Plan

## Approach

The opening and the recovery move out of `EncryptedCredentialStore` into `EncryptedPreferencesFile`, with
their notes, and `TmdbKeyStore` uses it. File names, keys and encryption are unchanged.

## Files Touched

- `core/datastore/.../EncryptedPreferencesFile.kt` (new), `…/EncryptedCredentialStore.kt`,
  `…/TmdbKeyStore.kt`, `…/TmdbKeyStoreTest.kt` (new)
- `agile/items|plans|testing/BUG-087-*`, `CHANGELOG.md`

## Risks & Rollback

- The code that opens a viewer's password moved. It moved whole, and the test drives that same code.
- Rollback: revert the commit. What is stored is in the same format.
