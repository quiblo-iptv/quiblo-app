# BUG-089 Manual Sweep

1. Edit a working source, and change its address to one that does not answer, such as `http://10.255.255.1`.
2. Save, and press back while the spinner is on screen.
3. Open the source's edit form. **Expect:** the old address.
4. Refresh it. **Expect:** it refreshes. **Fail if** the new address is there.
5. Do the same on the television.
