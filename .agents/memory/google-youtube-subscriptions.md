---
name: Google YouTube subscriptions
description: StreamCloud's YouTube subscription feed should reflect the signed-in Google account.
---

Use the signed-in Google/YouTube account as the source of truth for YouTube subscriptions. Do not replace it with a parallel Flow-style local channel list or QR/LAN sync.

**Why:** The user explicitly chose their Google subscriptions as the desired model.

**How to apply:** Query and reflect the authenticated YouTube account feed and subscription state. Keep app-specific local sync separate, and add it only if requested.
