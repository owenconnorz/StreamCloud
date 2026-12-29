---
name: Spotify mobile plugin login
description: Product direction for sharing the Music settings Spotify login with the bundled mobile Spotify integration.
---

The user's Spotify plugin comes from a separate repo they own, but it is built into StreamCloud rather than CloudStream. Reuse the Spotify login in Music settings for that bundled plugin instead of treating it as a CloudStream extension.

**Why:** The user clarified the plugin's origin and asked to reuse the existing Music login.

**How to apply:** Keep authentication sharing scoped to the bundled mobile plugin; do not assume CloudStream plugin APIs.
