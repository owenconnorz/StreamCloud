---
name: Continue Watching source cache
description: Rules for reusing the last movie or episode stream during resume.
---

Reuse the last resolved movie or episode link on normal Play and Continue Watching unless the user disables reuse or manually opens the source picker. Keep the cache local, excluded from device backup, and scoped to the active account/profile. Expire links after 24 hours, clear rejected links, and resolve providers in the background for fresh alternatives.

**Why:** The user asked StreamCloud to match Nuvio’s remembered-link flow. Provider URLs and request headers can expire or belong to a specific profile.

**How to apply:** Save a selected source before playback starts. Reuse it only for ordinary playback entry, preserve explicit manual source selection, and keep account/profile isolation, expiry, rejection invalidation, and background fallback.
