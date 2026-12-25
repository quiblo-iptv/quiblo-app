# BUG-080 Automated Tests

| Test | Asserts |
| --- | --- |
| `MergedTitlesQueryTest` `a title whose first listing is in a hidden category is shown by its next one` | browse, the television's rows, search and Recently Added |
| … `a favourite is found though it is not the title's first listing` | Favourites |
| … `a search that only a later listing answers finds it` | search, and the search box in browse |
| … `a title whose first listing is in a hidden script is shown by its next one` | the script filter |
| … `a hidden category's titles are counted where they are shown, and it keeps its own` | the counts, before and after hiding |
| `PagedBrowseMatchesUnpagedTest` `merging gives the same answer when a filter takes the first listing` | the two copies of the browse query agree, for every filter |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED**, but for the 14 `MigrationTest` cases that fail on
Windows before this change too, and pass on CI. `:core:data` in full.

Timed on this machine with 40,000 films of four listings each, five of sixty categories hidden, second
run onwards: the television's rows 76 ms before and 87 ms after, the category counts 30 ms and 43 ms, a
search for a quality 20 ms (finding nothing) and under 1 ms. No television was timed.
