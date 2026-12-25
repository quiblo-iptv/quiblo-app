# BUG-119 Automated Tests

| Test | Asserts |
| --- | --- |
| `RecommenderTest` | four copies of a film are offered once, and leave room for another film |
| `RecommendationRepositoryTest` | the last time is found under the cleaned title |

The second used to assert the provider's title. It was written from the same mistake.

## Run result

2026-12-25: `:core:data` in full and detekt **PASSED**.
