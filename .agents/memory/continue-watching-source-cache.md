---
name: Continue Watching source cache
description: Rules for reusing the last movie or episode stream during resume.
---

Only reuse recent resolved playback links for Continue Watching. Keep the cache local, exclude it from device backup, and scope it to the active account/profile. Expire links after 24 hours, clear a cached link when playback rejects it, and resolve providers in the background so fresh alternatives can take over.

**Why:** Provider URLs and request headers can expire or belong to a specific profile. Waiting for preference reads before provider scans also delayed normal source selection.

**How to apply:** Keep cache lookup out of normal source-picker startup. When changing the cache, preserve its account/profile isolation, expiry, rejection invalidation, and background fallback.
