# BUG-135: A popular film with a year in its name is shown as not available

Found on 2026-12-25, reading how the popular rows are matched with the catalogue.

## Problem & Motivation

*Wonder Woman 1984* is among the popular films, the provider has it as `Wonder Woman 1984`, and the row says that it does
not.

## Environment

- Platform: phone, TV and web
- Symptom: as above

## Root cause

A provider's title that ends in a year is read as a title and a date, which is right for `Interstellar 2014`. This film's
row is then `wonder woman`, from 1984. The service's title is looked for as it stands, and nothing is called that.

## Scope

- A title that is not found as it stands is looked for without its year, among those from that year.

## Explicit Non-Scope

- How titles are cleaned and stored. It is right far more often than not, and changing it would forget opinions.

## Acceptance Criteria

- The film is found whether the provider gives the date it was made or not.
- *Wonder Woman* is not taken for it.
