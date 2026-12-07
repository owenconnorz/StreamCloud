---
name: YouTube InnerTube preference
description: The user's chosen approach for StreamCloud's YouTube feature integrations and GitHub commit wording.
---

For StreamCloud YouTube features, use the independently implemented private InnerTube request approach the user selected, rather than switching to the official YouTube Data API. Do not copy source code from upstream projects. Never mention Nuvio in GitHub commit messages.

**Why:** The user asked to use the same approach as MeeTube and repeatedly instructed that Nuvio must not appear in GitHub commit messages.

**How to apply:** Extend StreamCloud's existing YouTube session, feed, and playback code with narrowly scoped InnerTube endpoints. Treat the protocol as undocumented and subject to change; explain that limitation when relevant.
