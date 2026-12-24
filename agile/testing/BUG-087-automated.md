# BUG-087 Automated Tests

All in `TmdbKeyStoreTest`.

| Test | Asserts |
| --- | --- |
| `a stored key is read` | the ordinary case, and that nothing is deleted |
| `a file that will not open is replaced, and a new key can be stored` | the recovery |
| `a keystore that gives nothing is a feature that is off` | no second file can be opened either |
| `a value that will not decrypt is no key` | the file opens and the value does not |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:core:datastore` in full. The last three failed with
the exception before the change. The keystore is replaced by a mock here: a real one that has lost its
key needs a device, and is the sweep.
