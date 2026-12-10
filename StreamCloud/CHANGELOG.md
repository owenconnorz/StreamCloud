## Quick fix — Android TV HLS playback crash

### Android TV and Fire TV
- **Safer HLS stream fallback** — updated Media3 to address an out-of-bounds crash when HLS playback falls back across a subset of available tracks.

### Validation
- Android CI passed for mobile, Android TV, and Wear OS; mobile unit tests passed.

## Release update — Changes since V2711

### YouTube
- **Get alerts for new channel uploads** — choose All, Personalised, or None from a channel’s bell menu, or unsubscribe; alert preferences are saved and checked in the background.
- **Search more easily on mobile and TV** — refreshed mobile search and improved TV search, remote navigation, and playback resume behavior.
- **Use clearer mobile video controls** — refined the watch page and its navigation while keeping playback state available when returning to a video.

### Mobile navigation and playback
- **The mini-player now docks above the bottom navigation** — it stays clear of the system bottom inset and provides quick access to playback, album art, and player actions.
- **Refined the docked player interaction** — improved sizing, artwork controls, and play feedback animation.
- **Updated mobile navigation controls** — adjusted the Adult entry and screen controls to fit the refreshed layout.

### CloudStream
- **CloudStream pages and Sources follow the Movies color palette** — the selected appearance colors now carry through provider browsing and source selection.
- **Plugin settings work with the app’s Compose runtime** — aligned the plugin settings UI with the host app to prevent runtime method errors.

### Validation
- Added YouTube upload-alert regression tests and included them in Android CI.
- Android CI passed for the mobile, TV, and Wear builds.

