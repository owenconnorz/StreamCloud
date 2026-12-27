# Embedded phone YouTube client

StreamCloud's phone YouTube tab is [MeeTube](https://github.com/yashoncode/meetube) by yashoncode,
licensed under GPL-3.0 (see the LICENSE files here and THIRD_PARTY_NOTICES.md).
MeeTube builds on SmartTube by yuliskov.

Vendored from upstream commit `a32ad659bd354188d0df0692dade8221f0442579`, tests excluded.

## Changes from upstream

- The phone app is a library; its two manifests are merged and every component runs in the
  `:youtube` process. TV builds do not include it.
- Versions lowered to StreamCloud's build tools (compileSdk 36, Kotlin 2.0, OkHttp 4.12, Glide 4.16).
  OkHttp's `fastFallback` is not available in 4.12.
- StreamCloud Music, adapted from upstream MeeTune; launcher shortcuts, widgets, and Android Auto
  service, link handling and self-updater are off.
- MeeTube's background jobs (new-upload notifications, automatic downloads, scheduled backups,
  remote control) do not run yet.
- Source edits are marked `STREAMCLOUD`.
- Visible MeeTube names, logo, About credits, donation, report and add-on entries are removed.
  Licence and credit files stay, and Settings > About links to them.
- YouTube screens share StreamCloud's task (one window, one card in recents). MeeTube's opening
  animation and recents icon are off, and Back from its home screen returns to StreamCloud.
  `MainActivity` is `singleTop` on phones, so intents that target it need `CLEAR_TOP or SINGLE_TOP`.
