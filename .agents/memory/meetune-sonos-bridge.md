---
name: MeeTube Sonos bridge
description: Module-boundary rules for sending MeeTune playback to StreamCloud's Sonos service.
---

Keep the MeeTube-specific `Video` model inside the mobile module. Pass the current song's ID, title, and MeeTune classification to the app module through a small track-info DTO; the app service may pass the Media3 player to the existing Sonos queue observer.

**Why:** The app module's Kotlin compilation cannot access MeeTube's `Video` type through the mobile module's published dependency surface, even though the mobile module can compile against it.

**How to apply:** Put all `Video` reads and MeeTune classification in the mobile module's bridge helper. Keep the Messenger payload and DTO limited to plain metadata, and use the live player only for queue-transition observation.
