# BUG-071 Automated Tests

| Test | Asserts |
| --- | --- |
| `XtreamUnreadListsTest` `a panel that stumbles over its films has not said it has none` | a 504 and a cut-off body each load live and series, with films unread |
| `XtreamUnreadListsTest` `the same goes for series` | a 502 marks series unread |
| `XtreamUnreadListsTest` `a panel that has no film list at all is an answer` | a 404 marks nothing unread |
| `XtreamUnreadListsTest` `an account of films alone that fails to send them reports the failure, not an empty account` | `HttpStatus(502)`, not `EmptyPlaylist` |
| `HttpContentFetcherTest` `a body whose connection dropped is a failure however quietly the stream ended` | `UnreachableHost`, with the reader having seen an ordinary end of file |
| `CatalogueMergeTest` `nothing is removed of a kind the provider failed to answer about` | stored films keep their rows and ids through a merge |
| `CatalogueMergeTest` `and neither does a refresh somebody pressed` | the same through a replace, while live is replaced |
| `CatalogueMergeTest` `a refresh that read everything replaces everything` | a replace with nothing unread clears the rest |
| `SourceEditTest` `kinds the panel did not answer about are left as they are stored` | both store paths are given the unread kinds |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:source:xtream`, `:core:network`, `:core:data`
in full, and `:core:database` except the 14 cases of `MigrationTest`, which cannot run on Windows:
Room's test helper compares a file name against a path split on `/`. They pass on CI's Linux.

The dropped-connection test was also run against the code as it was before the change, and failed.
