# BUG-115 Implementation Plan

1. `HomeNetwork` in `:core:data`: decides whether an address is in the home, and holds a load until the question
   has been answered. It knows nothing about screens; it only says that it is asking.
2. `SourceRepository` gets its sources wrapped by it, so there is one place that every load goes through.
3. `AskForHomeNetwork` in `:feature:sources`, once around each app, shows Android's question.
4. The manifest, CI's list and AC-NFR-04.

Risks: a question that nobody answers would hold a refresh for ever, so it is given up after a minute. With no
screen up, nothing waits for more than two seconds.

Rollback: revert. No stored data changes.
