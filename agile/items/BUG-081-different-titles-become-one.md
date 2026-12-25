# BUG-081: titles that have nothing in common are taken for one

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

With *merge duplicate titles* on, a catalogue with forty Arabic series in their second season shows one of
them. *BAD BOYS* and *THE BOYS*, written in capitals, are one film with one poster. Liking one Arabic
series likes all of them, whatever the setting.

## Environment

- Platform: both
- Source kind: any, and worst for a catalogue with Arabic titles
- Symptom: titles missing, wrong posters and descriptions, wrong channel logos, opinions nobody gave

## Root cause

Titles are compared by a cleaned form, and different titles cleaned to the same thing:

- **Only Latin letters are kept.** `مسلسل الاختيار 2` became `2`, as did every other second season.
- **Any two or three capitals in front were taken for a language.** `BAD`, `THE`, `BBC` and `CNN` were
  removed, as `AR` is.
- **A title that cleans to nothing had the blank key.** Everything else treats that as *do not compare*.
  Opinions used it as a key.
- **The same rule for channel logos** reduced `قناة 2` to `2`.

Channels were merged as well as films. A film's other copies are offered on its own screen, and a channel
has none, so its HD copy could not be reached at all.

## Scope

- What is left of a title in another script counts only if it holds a word: not a number, a language, or
  *Season*.
- The language in front of a title is one of a list. Those that are also English words (*IT*, *NO*, *MY*)
  count only before a title that is not itself in capitals. Between pipes, any code still does.
- A title with no key goes by its own name for opinions and for search suggestions.
- Channel names keep the letters of every script when looking for a logo.
- Channels are never merged.

## Explicit Non-Scope

- Merging Arabic titles with one another. They are not compared, and each is shown.
- Accents and years, which are `BUG-082`.

## Acceptance Criteria

- Two titles a viewer would call different are never one, in lists, posters, logos or opinions.
- A film listed in four qualities is still one.
