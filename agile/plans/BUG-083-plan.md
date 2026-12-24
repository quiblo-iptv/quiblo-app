# BUG-083 Implementation Plan

## Approach

`XtreamUrl.asPathSegment` encodes every byte outside the set RFC 3986 allows in a segment, and the four
places that build a stream's URL use it. The Java encoder is for forms: it writes a space as `+`.

## Files Touched

- `source/xtream/.../XtreamUrl.kt`, `source/xtream/.../XtreamUrlTest.kt`
- `agile/items|plans|testing/BUG-083-*`, `CHANGELOG.md`

## Risks & Rollback

- An account that has none of these symbols gets the URL it always got, byte for byte.
- Rollback: revert the commit. Nothing stored holds a URL with credentials (`BUG-041`).
