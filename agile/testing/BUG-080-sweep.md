# BUG-080 Manual Sweep

With *merge duplicate titles* on, and a source that lists films in several qualities, each in its own
category.

1. Note a film whose first listing is in one category. Hide that category. **Expect:** the film is now in
   the category of its next listing.
2. Compare the number beside a few categories with their tiles. **Expect:** the same.
3. Open a film's other version and favourite it. **Expect:** it is in Favourites.
4. Search for a quality the provider writes in its titles, such as *4K*. **Expect:** results.
5. Open the settings that hide categories. **Fail if** the one hidden in step 1 is not there.
