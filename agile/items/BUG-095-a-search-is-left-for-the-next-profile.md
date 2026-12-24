# BUG-095: one profile's search is left on screen for the next

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

Search for something, change profile, and open Search. The last person's words are still in the field and
their results are under it. The filters stay too, and so does **Include hidden**: whoever is watching now
is searching the categories their own profile hides, because somebody else asked to.

## Environment

- Platform: TV and phone
- Screen: Search, after changing profile without closing the app
- Symptom: another person's search, with hidden titles in it

## Root cause

The search's view model belongs to the activity, and the profile chooser is drawn over that same activity.
Nothing told the view model that the person had changed.

## Scope

- Changing who is watching clears the term, the genre, the year and both switches, and closes the filters.

## Explicit Non-Scope

- The category chosen on a browse screen, which also stays. That is `BUG-107`.

## Acceptance Criteria

- Search opens empty, with its switches off, for whoever comes next.
- Renaming the active profile or changing its face leaves the search alone.
