# BUG-078 Implementation Plan

## Approach

1. `PanelBlockStore` takes the panel as an argument. `DataStorePanelBlockStore` keeps one key for each,
   and drops the keys whose time has passed whenever it writes.
2. `XtreamSource` keeps a map by the normalised base URL. The gate moves below the line that works that
   URL out, in each of the five calls that have it.
3. `GuideRepository` keeps a map by source id.

## Files Touched

- `source/api/.../PanelBlockStore.kt`, `source/xtream/.../XtreamSource.kt`
- `core/datastore/.../DataStorePanelBlockStore.kt`, `core/data/.../GuideRepository.kt`
- `XtreamAccountHealthTest.kt`, `GuideRepositoryTest.kt`, and the fakes in the module's other tests
- `agile/items|plans|testing/BUG-078-*`, `CHANGELOG.md`

## Risks & Rollback

- A block in force at the moment of the update is forgotten once, so that provider is asked one time
  more. Its answer starts the wait again.
- The file now holds a provider's address while it is refusing. The database already holds it, for the
  same source, in the same private storage.
- Rollback: revert the commit.
