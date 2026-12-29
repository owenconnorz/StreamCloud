---
name: StreamCloud Music base sources
description: Source synchronization and lifecycle fixes for StreamCloud Music in partial review checkouts.
---

Before changing StreamCloud Music lifecycle behavior, compare the local mobile source tree with the current GitHub main tree. The review checkout may omit the base Activity and mini-player sources even though CI builds them from main.

**Why:** The local checkout lacked those base sources while the failing CI run compiled them from the main branch. Patching only the Activity wrapper would risk skipping parent teardown instead of correcting Glide cleanup.

**How to apply:** Restore the current main-branch source into the workspace when necessary, then fix the lifecycle cleanup at its source rather than catching teardown exceptions in the Activity wrapper.
