# BUG-088 Manual Sweep

Needs a way to block one host, such as a DNS filter, and a playlist whose channels have no logos.

1. Block `iptv-org.github.io`. Turn on missing channel logos.
2. Open Live and scroll through a few screens. **Expect:** one request to that host in the filter's log.
3. Unblock it, and turn the setting off and on. **Expect:** logos.
4. **Fail if** the log shows a request for each row.
