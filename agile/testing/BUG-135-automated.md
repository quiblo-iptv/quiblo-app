# BUG-135 Automated Tests

- `CatalogueIndexTest`: found with and without the date, and not taken for the film without the year.
- `web/test/core/home.test.ts`: the same, on the row.

The first fails without the change. `:core:data:testDebugUnitTest`, `:core:data:detekt` and `npm run check`: **PASSED** on
2026-12-25.
