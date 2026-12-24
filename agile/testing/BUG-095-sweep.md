# BUG-095 Manual Sweep

On a television and on a phone, with two profiles.

1. As the first, search for a title, open the filters, pick a genre, switch **Include hidden** on.
2. Change to the second profile and open Search. **Expect:** an empty field, filters closed. Open them.
   **Expect:** nothing chosen and **Include hidden** off. **Fail if** the first term or its results show.
3. Search for something, open a result, press Back. **Expect:** the search still there.
