# BUG-145: suggestions that are bad, or already seen

Found on reading the suggestion algorithm again, which the owner asked for.

## Problem & Motivation

*You may like* offered titles that had been watched, and titles that nobody who watched the named one would want. It also
stayed the same for months.

## Root causes

1. **It remembered only the last twenty things watched.** What was finished before those was suggested again.
2. **The same title under another name was another title.** A film seen on its 4K listing was suggested on the plain one, and
   two listings of one film could both be in the row.
3. **The year and the language could be enough.** A film in English from the same decade was "because you watched" with no
   subject in common at all.
4. **The share of genres was divided by the candidate's alone**, so it could go past one and outweigh everything else.
5. **Films and series have their genres under different names** at The Movie Database. *Sci-Fi & Fantasy* never met *Science
   Fiction*.
6. **Titles that nothing describes were never suggested**, and could never cause a suggestion. In many Arabic playlists that
   is most of them.
7. **The score was worth three per cent**, so a film that most people thought was bad was offered like any other.
8. **A star or a thumb on something that was never played here counted for nothing.**
9. **The row never changed.** Twenty suggestions stayed until one of them was watched.
10. **Somebody thirty episodes into a series had "watched three per cent of it"**, when the newest episode had just begun.

## Scope

- All of what was watched counts, and what was seen or refused is out, whatever its listing is called.
- A suggestion has to share a subject with the title it names. Under five out of ten it is not offered.
- Genres of films and series are put in one vocabulary. Titles without a description are matched by their category, with
  others that have none.
- Stars, thumbs and the eye (`FEAT-054`) count without the title having been played.
- After a fortnight a suggestion gives its place to a new one, when there is one.

## Explicit Non-Scope

- Asking anybody else. It is the same arithmetic on the same device, and nothing leaves it.
- A row for somebody who has watched fewer than five titles. It stays empty and says nothing it does not know.

## Acceptance Criteria

- Nothing in *You may like* has been watched, marked as seen or turned down, on any of its listings.
- Each title in it shares a genre, a subject or, when neither is known, a category with the one it names.
- A title that was suggested and ignored for a fortnight makes room for a new one.
