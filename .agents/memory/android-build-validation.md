---
name: Android build validation
description: Environment constraint affecting how StreamCloud Android changes are compiled and validated.
---

Use the repository's GitHub Actions Android workflow as the authoritative compile check when working in this Repl. Local Gradle compilation currently fails before compiling because the installed GraalVM reports Java as `25.0.5.1`, which the Kotlin compiler's Java-version parser rejects; the environment also lacks a configured Android SDK. ABI-split APK packaging with large native libraries can exceed the 5 GB Gradle heap when packaging workers overlap, so keep Gradle worker concurrency constrained.

**Why:** Local Gradle has failed before source compilation, first during SDK discovery and now while Kotlin parses the unsupported local Java version. A mobile release CI run later exhausted Java heap in `PackageAndroidArtifact$IncrementalSplitterRunnable` while packaging ABI splits.

**How to apply:** Keep Android source changes under `StreamCloud/`, run local source checks where possible, and use the existing build-only GitHub workflow for Android compilation. Keep Gradle workers limited for CI packaging. Do not turn that validation into a GitHub Release or in-app update without explicit user approval.