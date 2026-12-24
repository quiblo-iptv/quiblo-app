# BUG-084 Manual Sweep

1. With a provider whose guide is plain text, open the guide of a few channels. **Expect:** every title
   readable, one-word ones too.
2. With a provider that encodes it, do the same. **Fail if** any title is a run of letters and digits with
   no meaning.
