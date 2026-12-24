# BUG-120 Implementation Plan

## Approach

1. `nameFromAddress` cuts at the `?` first. It is a function of its own file scope now, so that it can be tested.
2. The parser drops the directive by its length.

## Files Touched

- `feature/sources/.../SourcesViewModel.kt`, `NameFromAddressTest` (new)
- `source/m3u/.../M3uParser.kt`, `M3uParserTest`, `extgrp-directive.m3u`
- `agile/items|plans|testing/BUG-120-*`, `CHANGELOG.md`

## Risks & Rollback

- None known. Rollback: revert the commit.
