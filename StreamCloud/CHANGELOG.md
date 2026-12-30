## Release update — Changes since V2881

### Movies and TV playback
- **Resume saved progress** — Continue Watching offers Resume when a movie or episode has saved progress, and playback returns to that position.
- **Reuse the last source** — remember the most recently selected movie or episode source for the next playback.
- **Visible buffering progress** — show buffering status and progress without covering the player with the “You’re watching” poster.
- **Updated Preview screen** — redesigned the in-player Preview view and aligned mobile preview cards with TV; mobile seek previews also match the TV presentation.

### Nuvio
- **QR sign-in on TV** — a phone already signed in to Nuvio can scan the TV's generated QR code to approve sign-in.
- **Profile-based playback progress** — save movie and cast playback progress to the active profile for later resumption.

### Music
- **MeeTune mobile Music** — route phone Music to the bundled mobile experience and keep **YT Music** as the source-picker label for that mobile source.
- **Shared Spotify login** — let the bundled Spotify plugin use the account connected from Music settings.
- **Shared YouTube sign-in** — keep the phone's Google account consistent between embedded YouTube and Music.
- **Updated Music playback and casting** — add the TV Music experience and improve remote controls, Sonos playback, and phone/watch handoff.
- **Compose Music Home pilot** — move the mobile Music Home screen into a Compose-hosted screen while retaining the current playback flow.

### Android TV
- **Clearer hero and navigation layout** — centre the profile and navigation controls while keeping the clock visible, and move featured-title details clear of the top bar.

### Validation
- The release is published only after the mobile build and unit tests, Android TV build, and Wear OS build succeed.

## Release update — Changes since V2878

### Android TV
- **Centred top navigation** — the profile icon and glass navigation capsule now sit together at the centre, while the clock stays on the right.
- **Uncovered hero titles** — moved the featured hero details lower so they are no longer hidden by the navigation bar.

### Validation
- Mobile release and unit tests, Android TV release, and Wear OS release builds passed.

## Release update — Changes since V2869

### Phone
- **YouTube on the navigation bar** — moved from the source menu to its own tab, which can be hidden or reordered.
- **Translucent navigation bar** — on by default with a lighter blur and a glow under the selected tab. A saved "off" setting is kept.
- **Four visible tabs** — up to four tabs fit before the bar scrolls.

### Android TV
- **New top bar** — profile, a glass capsule with search and tabs, and the time and date, following the YouTube TV layout.

### Fixes
- **Profile remembered** — the chosen profile is kept when Android rebuilds the app; a fresh start still asks.
- **YouTube task** — opening YouTube on a phone stays in StreamCloud's task.

### Internal
- Renamed the bundled YouTube source folders to streamcloudYT and streamcloudYTTV.

### Validation
- GitHub builds passed for mobile release and unit tests, Android TV, and Wear OS. The new layouts have not been checked on a device.

## Release update — Changes since V2841

### YouTube
- **Expanded mobile browsing** — added video search filters and settings, channel and playlist pages, and a dedicated video API.
- **YouTube on Android TV** — added a StreamCloud-branded browsing and playback experience inside the TV app.
- **Clearer sign-in and source selection** — sign-in errors give more useful guidance, and YouTube opens the same source picker as Music.

### Movies and TV playback
- **Flexible source priorities** — configure extractor preferences across supported providers and choose from observed source links.
- **More reliable source switching** — refresh links in the source menu and resume playback when switching away from a failed link.
- **Lower seek overhead** — limit seek-preview work and clear stale episode state.

### TV and app
- **Accent-matched focus** — focused TV home cards use the selected appearance color.
- **Updated About link** — refreshed the donation destination.

### Validation
- Android CI passed for mobile release and unit tests, Android TV, and Wear OS.

## Release update — Changes since V2833

### Playback
- **Start from the first eligible source** — Fastest source first starts playback as soon as a filtered provider result is ready, while discovery continues to find fallback links. Turn it off to use the configured provider-priority order.
- **Correct movie and TV auto-play routing** — fixed route detection so automatic source selection starts for the intended title type.

### Validation
- Android CI passed for mobile and unit tests, Android TV, and Wear OS.

## Release update — Changes since V2825

### Movies & TV
- **Sync watched status from details pages** — movies and TV series now read and write watched state in the active account/profile library, so detail-page changes are included in that profile's Nuvio sync.

### Validation
- Mobile and unit tests, Android TV, and Wear OS builds passed for the watched-state fix.

## Release update — Changes since V2818

### Playback stability
- **Adaptive movie and TV buffering** — adjust video buffering to device memory and use a smaller decoded-artwork cache on 256 MiB heaps to balance rebuffering and out-of-memory risk.

### YouTube player
- **Double-tap to seek and pinch to zoom** — double-tap the left or right side to seek 10 seconds; pinch in to zoom and pinch out to restore the full view.
- **Open add-ons from Integrations** — the shortcut now opens Plugins & Add-ons.

### Continue Watching
- **More reliable progress and resume** — refresh playback progress while watching and resume saved episodes before season metadata finishes loading.

### Validation
- Mobile release build and unit tests passed.
- Android TV release build passed.
- Wear OS release build passed.

## Previously released in V2818 — Changes since V2809

### Playback stability
- **Lower memory use during playback** — reduced the video-buffer budget on TV and low-RAM devices, and lowered the thumbnail-cache budget on devices with a 256 MiB heap to help prevent out-of-memory crashes.
- **Faster provider autoplay fallback** — a ready alternate link can be used while the preferred extractor is still resolving.
- **Keep the chosen provider link** — autoplay no longer overwrites the link preference you selected manually.

### TV details
- **Prevent duplicate episode-key crashes** — repeated entries for the same season and episode are removed before the episode carousel and grid render.

## Release update — Changes since V2803

### Movie and TV search
- **Reference-matched Android TV search** — redesigned the TV search screen with an on-screen keyboard, category filters, top results, and additional results.
- **Quick access to other sections** — added direct routes from search to Live TV and Radio.
- **Reliable result pagination** — fixed loading more movies and shows in combined TV search results.

### Music playback
- **More reliable next-track prefetch** — rejected signed stream URLs are refreshed, and transient range failures are retried.

### Validation
- Mobile release build and unit tests passed.
- Android TV release build passed.
- Wear OS release build passed.

## Release update — Changes since V2801

### Android TV details fix
- **Prevent accidental autoplay on entry** — disabled Continue Watching auto-play and automatic source-picker opening on Android TV detail routes. Opening a title now stays on details until the user chooses Play, Resume, or an episode.
- **Make episode cards activate reliably** — removed duplicate focus targets from clickable TV detail controls and ignored episode playback events during the entry transition.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2795

### Android TV details page
- **CloudStream / StreamPlay TV details** — wired the redesigned golden-accent TV details view into `CloudStreamDetailScreen` with live TMDB metadata enrichment (title logos, certifications, Networks, season posters, episode stills/ratings/air dates/runtimes, Cast & Crew, Trailers, More Like This) and direct plugin playback.
- **Full-bleed TV detail hero** — hid the persistent TV top navigation bar on movie, TV, CloudStream, and Stremio detail routes so it no longer overlaps hero artwork.
- **TV focus & episode carousel polish** — focused the golden Resume/Play pill automatically on entry and added left/right scroll arrows to the episodes row.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2792

### Android TV details page
- **Cinematic hero & resume bar** — redesigned the TV details hero with top-bar circular actions, golden rating/metadata row, Resume/Restart/My List pill buttons, and an inline golden resume progress bar showing remaining minutes.
- **Tab bar, Seasons rail & rich Episode cards** — added the pill tab bar, landscape Seasons banner cards with golden active highlights, and detailed Episode cards with S# E# badges, IMDb ratings, air dates, runtimes, and View All Episodes.
- **Networks + More Like This row** — paired the Networks logo card alongside landscape More Like This backdrop cards, followed by Cast & Crew and Trailers.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2790

### Android TV updater
- **In-place TV update modal** — replaced the TV startup update dialog with the dark purple-wave modal overlay right over the TV home screen so updates download and install directly without navigating to Settings.
- **Live download telemetry** — added real-time progress percentage, downloaded/total MB, MB/s speed, estimated remaining time, and instant download cancellation.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2788

### Android TV movie player
- **Cleaner neon glow** — replaced hardware drop shadows on TV player buttons and cards with centered radial/outer neon glows to eliminate the downward smudge under Play/Pause.
- **Streamlined bottom controls** — removed the 10-second rewind/fast-forward buttons and the TV Restart popup dialog, adding a dedicated circular Restart icon next to Play/Pause.
- **Tabs below progress bar and scrollable chapters** — moved Chapters, Recommended, and Stats tabs beneath the seek bar and made the chapter thumbnails horizontally scrollable without left/right arrows.
- **Redesigned TV Sources picker** — matched the dark blue/purple neon theme with a "You're Watching" left column, rounded source cards, and automatic pause when opening Sources.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2786

### Android TV movie player
- **Exact TV player layout** — replaced the hard-edged bottom backdrop box with a smooth full-screen gradient scrim and moved Chapters, Recommended, and Stats tabs (with icons) directly above the movie title and source metadata.
- **Glowing seek bar and chapter strip** — replaced the Material 3 vertical-thumb slider on TV with a glowing purple pill track and circular thumb, paired with a 5-card chapter thumbnail strip featuring `<`/`>` navigation buttons and in-card timestamps.
- **Bottom transport bar** — removed the center-screen TV playback buttons and placed a glowing circular Play/Pause button alongside circular 10-second seek buttons and dark glass action buttons in the bottom row.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2784

### Android TV updates
- **Previous TV updater UI restored** — Android TV uses the classic TV updater row in About and the startup update screen, while mobile keeps the new Updates page.
- **Fixed TV APK signature verification** — added legacy `GET_SIGNATURES` fallback for Android 9 / Fire OS archive verification when `GET_SIGNING_CERTIFICATES` returns empty signing info.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

## Release update — Changes since V2774

### Android TV player
- **Remote-friendly seeking** — a prominent seek bar now has a horizontally scrollable thumbnail strip and stronger focus indicators.
- **Clearer playback controls** — larger, spaced controls sit over a cinematic blurred backdrop.
- **Timed restart prompt** — the TV prompt now has a violet restart button and a seven-second countdown.

### Continue Watching
- **Series stay available after an episode ends** — the next episode remains reachable from Continue Watching.
- **More accurate TV resume status** — cards and search results identify the correct episode and resume state.

### CloudStream
- **Rejected streams retry cleanly** — plugin playback can refresh a rejected stream before giving up.

### App updates
- **Refreshed update settings** — the update page has a clearer layout, and About no longer repeats its update action.

### Validation
- Mobile and Android TV release builds passed.
- Mobile unit tests passed.
- Wear OS release build passed.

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

## Previously released in V2711 — Changes since V2679

### YouTube
- **Browse signed-in YouTube feeds** — Home and Subscriptions use the signed-in Google account, with an account page and clearer feed-loading errors.
- **Watch and manage videos** — added video detail pages, comments, creator and subscription actions, likes and dislikes, Watch Later, and video downloads.
- **Find more to watch** — added Shorts, feed previews, a mini-player with recommendations, and modern YouTube feed cards.
- **More reliable YouTube playback and account actions** — refreshed client versions and improved stream selection, comments, and subscription detection.
- **YouTube is available in Music Extensions** — album-art colors continue through the music experience.

### Android TV
- **YouTube has a TV-style browsing layout** — a left navigation rail, horizontal thumbnail shelves, and visible D-pad focus make browsing easier with a remote.
- **A dedicated TV player keeps controls on screen** — full-screen playback includes seeking, video actions, the description, and an Up Next row.

### Movies and playback reliability
- **Language and quality filters match source details more accurately** — filtering is more consistent when English is selected or 360p streams are excluded.
- **Prioritized providers are checked sooner** — stream discovery follows the configured provider order.
- **Reduced memory pressure during playback** — TVs and low-memory devices use bounded movie buffers and smaller thumbnail memory caches.

### App updates
- **Temporary update APKs are cleaned up** — completed installer downloads are removed, and abandoned files are cleared on a later app start.
- Added regression coverage for source filters, updater cleanup, playback memory limits, and YouTube feeds and actions.

## TV update — Movie and TV detail screens

### Android TV
- **Detail pages use the full screen** — the navigation rail is hidden while a movie or series is open.
- **Black & White applies to detail pages when selected** — the interface follows the chosen palette while title artwork stays in color.
- **Playback actions share one row** — Continue/Play, Restart, and Trailer are aligned horizontally.

### Included APKs
- Android TV universal, ARM64, and ARMv7 APKs.
- Android mobile APK.

## Android TV — Prime-style home refresh

### Android TV
- **Navigation uses a compact left icon rail** — Search, profile, and the app’s destinations stay reachable across TV screens.
- **The featured hero ends above a solid-black shelf area** — the artwork no longer continues behind the lower home shelves.
- **Top 10 uses ranked landscape cards** — the highlighted title updates the hero artwork and details, and D-pad focus enters the shelf from the hero.

### Included APKs
- Android TV universal, ARM64, and ARMv7 APKs.
- Android mobile APK.

## TV update — Prime-style home layout

### Android TV
- **Top navigation buttons are smaller** — compact text tabs and the white selection indicator match the supplied Prime Video reference more closely.
- **Added a left shortcut rail** — Search, Browse, Library, and Live TV are reachable from the vertical icon navigation.
- **Expanded the featured hero** — use title-logo artwork when available, show the synopsis, and provide Watch now plus More details with a D-pad path through both actions to the first shelf.

## TV update — Prime-style navigation and Movies home

### Android TV
- **The top navigation now sits directly over the hero** — removed the enclosing black bar and changed the destinations to horizontal text tabs.
- **Remote focus activates destinations immediately** — left/right moves the highlighted tab and opens its page without requiring Select; the white selection pill slides to the focused tab.
- **Movies home now has a cinematic featured hero** — artwork fills the background under the navigation with the title, type, year, rating, synopsis, a single Watch now action, and carousel dots.
- **Up/Down follows the actual focus chain** — navigation Down reaches the hero action, then the first shelf; Up returns from the first shelf to the hero and then the navigation.
- **Stale shelf focus no longer drives vertical jumps** — the Movies handler only moves from the row that currently owns focus.

## TV update — Search and top bar refinement

### Android TV
- **Search now sits with the centered navigation icons** — it is separated from the right-side Settings action.
- **The top navigation is a compact, inset rounded black bar** — the tall edge-to-edge banner is removed while profile and Settings remain in place.
- **Movies home Up/Down follows adjacent shelves** — remote key presses are handled before native lazy-list focus traversal can skip highlighted rows.

## TV update — Movie and series details

### Android TV
- **Movie and series details share the same hero layout** — title, media type, metadata, synopsis, and stacked playback actions use a consistent arrangement.
- **Existing details remain below the hero** — cast, creators, seasons, episodes, trailers, and related titles are preserved.

## TV update — Navigation and search

### Android TV
- **TV navigation stays available at the top of every screen** — the old side drawer is replaced by the persistent navigation bar.
- **The top bar is now a black, icon-only strip** — the hero content begins directly beneath it.
- **Home heroes show readable title details without action buttons** — title, type, year, rating, and synopsis stay visible over the artwork.
- **Remote focus moves between navigation and page content** — Down enters the first home shelf, search keyboard, detail action, or screen content; Up returns to the top navigation.
- **The search keyboard fits on screen** — the compact layout keeps the space, delete, clear, and search controls visible.
- **Search results use a vertical three-column poster grid** — results scroll down instead of being split into wide horizontal rows.

### Included APKs
- Android TV universal, ARM64, and ARMv7 APKs.
- Android mobile APK.

## TV update — Home, search, and profiles

### Android TV
- **Home shelves use cinematic landscape cards** — the hero follows the focused movie or show, including Continue Watching when artwork is available.
- **Search updates while typing** — the D-pad keyboard now shows suggestions and refreshes results without requiring a separate submit action.
- **Navigation and profiles follow the updated TV layout** — the active section stays selected across related screens, and the profile action reflects the chosen profile.

## V2475 — Android TV interface update

### Android TV
- **Updated the TV browsing layout** — Movies home, category browsing, profile selection, search, and title details use the new TV design.
- **Added a side-panel search keyboard** — D-pad users can enter a query and move between the keyboard and search results.
- **Fixed TV search focus callbacks** — the focus-request code now matches the Compose API and the TV release build passes.

### Included APKs
- Android TV universal, ARM64, and ARMv7 APKs.
- Android mobile APK.

## Hotfix — TV Movies home focus stability

### Android TV
- **Normal one-step focus movement gets first priority** — Movies home no longer intercepts every Up/Down press before the TV focus system can select an adjacent card.
- **Custom shelf recovery is a fallback** — it runs only when native focus leaves the key unhandled, helping prevent shelf jumps and a missing selection highlight.

## Spotify — Download status and playlist controls

### Spotify
- **Downloaded songs are marked consistently** — completed Spotify-track downloads now show a green check beside the song across home, search, library, artist, album, and playlist views.
- **Playlist tracks load as you scroll** — nearing the end of the loaded songs fetches the next page automatically, with retry available if a request fails.
- **Long playlists are quicker to navigate** — the playlist scrollbar thumb can be dragged to jump through the list.

## Hotfix — TV Movies home Up focus

### Android TV
- **Up restores the previous shelf's highlighted card** — if the selected card was recycled offscreen, the row reveals it before requesting focus; Genres now targets the Continue Watching card rather than its non-highlighted row container.

## Hotfix — TV Movies home focus retention

### Android TV
- **Continue Watching regains its highlight after returning from the hero** — the first card now has an explicit focus confirmation instead of relying on stale row focus.
- **Movies shelves keep a visible selection after scrolling into view** — focus waits for the first card to attach and never falls back to an invisible row container.

## Hotfix — TV Movies home navigation

### Android TV
- **Down moves through every home section** — Play Now lands on Continue Watching when available, and later presses reach Genres and movie shelves without skipping the first card.
- **Focus stays on visible content** — D-pad repeats cannot trigger an extra shelf jump, and detached lazy-row targets no longer fall through to native focus search.

## Hotfix — TV Movies home focus

### Android TV
- **Up returns to the previous movie shelf** — focus now reveals the nearest earlier shelf and restores its selected card when it has scrolled out of view.

## Hotfix — TV home focus

### Android TV Movies home
- **Up from Continue Watching returns to Play Now** — the hero action remains available while a Continue Watching card is focused, then hides again after focus leaves and you scroll down.

## Hotfix — Changes since V2419

### Android TV navigation
- **Menu close restores one saved focus target** — use the page’s nested focus restoration instead of a competing delayed request on Movies home.

## Hotfix — Changes since V2411

### Android TV Movies home focus
- **Up and Down follow the next visible shelf** — moving up from Genres returns to Continue Watching, and moving down from Continue Watching lands on the first genre instead of skipping to Drama.
- **Closing the navigation drawer restores the selected shelf** — the TV home keeps focus on the content you left rather than losing the poster highlight.
- **The highlight returns to the selected card** — each shelf remembers its focused item, so focus restores to the same poster instead of only the row.

## Hotfix — Changes since V2409

### Android TV Movies home remote
- **Up and Down work one press at a time** — focus advances on a single press, and held repeats move in controlled steps instead of scrolling the page underneath the selected card.
- **Focus stays visible between shelves** — when spatial navigation cannot leave a row, focus is restored to the nearest shelf; at the top it returns to the hero, and the page scrolls only when the next shelf is offscreen.

## Hotfix — Changes since V2407

### Android TV home navigation
- **D-pad Down from the hero lands on the first home card** — focus moves to the first Continue Watching item, or the first genre card when Continue Watching is empty, and retries while lazy content attaches so the highlight stays visible.
- **Small “View all” headings no longer steal remote focus** — D-pad navigation targets content cards; TV users can still open tabbed shelves from the trailing View All card.

## Hotfix — Changes since V2402

### Android TV and build reliability
- **Focus recovery compiles on Mobile and TV** — corrected the Compose focus request API while preserving return-to-page focus restoration.

## Hotfix — Changes since V2399

### Android TV home
- **Focus returns to the selected poster after scrolling** — closing the drawer restores the card you left on the scrolled Movies page.
- **Clock restored in the TV home header** — the top-right clock updates every minute.

## Hotfix — Changes since V2397

### Android TV navigation
- **Return to the exact movie card** — pressing Left to open the navigation drawer and Right to close it restores focus to the poster you left, not just its rail.

## Quick fix — Changes since V2395

### Android TV navigation
- **Cleaner TV drawer** — removed the white outlines around the panel and menu rows, plus the divider beneath the profile.
- **Right returns to the same page item** — save the focused item before opening the drawer so D-pad Right restores its highlight when you close it.

## Changes since V2390

### Android TV navigation
- **The TV drawer works across browsing pages** — open navigation from Movies, Search, title details, Library, Music, and Settings rather than only top-level pages.
- **Remote selection activates destinations** — D-pad Center/Select opens Home, Search, Library, Music, and Settings.
- **The drawer better matches the reference** — updated the Home label, panel height and translucency, profile spacing, and inactive-row outlines; the selected pill still follows the chosen theme color.
- **Focus returns to Movies after closing the drawer** — restores the previous content target and retries with a Movies-home fallback when content is not ready.
- **Playback controls stay in charge during video** — the drawer does not intercept the video player’s remote controls.

## Changes since V2378

### Movies home and Android TV
- **Compact TV hero actions are back** — the TV hero shows a short description, Play Now, and More Info just above Continue Watching; Play Now opens source selection, and More Info opens the title details.
- **Mobile hero details remain unchanged** — the existing View Details action stays in place without adding a second details button.
- **Portrait poster focus stays steady** — remote focus moves between posters without shifting the selected card to the start of its row.
- **TV navigation follows the selected palette** — the active navigation pill uses the configured theme color, and Down from the navigation reaches the hero Play Now action when the hero is visible.

### Genres and Stremio
- **Genre cards recover missing artwork** — home genres try alternate TMDB artwork, and adult Stremio genres can use catalog backgrounds or posters.
- **18+ appears as soon as Adult is enabled** — the genre is visible while catalogs load, retains the age gate, and explains when no adult Stremio catalogs are configured.
- **Stremio shelves identify their media type** — catalog labels distinguish Movies, TV Shows, and Live TV when an add-on uses the same name for multiple types.
- **Added regression coverage** for Stremio catalog media labels.

## Latest — Changes since V2362

### Movies home and startup
- **See the Movies home sooner after a cold start** — the primary movie shelves are prioritized while nonessential provider work runs later.
- **18+ discovery includes Stremio add-ons** — the genre can show adult catalogues from enabled Stremio add-ons, not only the XXX Club source, and those shelves are made available earlier.
- **Mobile Movies has matching TMDB genre cards** — browse genre rows on mobile as well as TV.
- **Home layout choices apply consistently** — portrait, landscape, and expanding-card preferences now cover Stremio and CloudStream home rows.

### Playback and TV navigation
- **Fixed playback for saved adult videos** — saved titles return through their provider-aware playback route.
- **More reliable remote navigation** — focus can move between the TV navigation bar and Movies content while the first shelf is loading; the 18+ genre row fits its tiles.
- **Fixed the TV release compilation error** — the focus-navigation extension is imported in the main app.

### Torrent playback and APK updates
- **Torrent playback now uses Nuvio Engine** instead of the previous TorrServer integration.
- **TV APK downloads are available by device architecture** — universal, ARM64, and ARMv7 builds are produced for compatible devices.
- **Removed the unused Coil video decoder dependency** to trim unnecessary app contents.

### Account reliability
- **Google profile photos stay saved** — account-menu photo thumbnails are parsed directly, refreshed during account checks, and a blank login result no longer clears an existing photo.

## Hotfix — Changes since V2360

### Android TV
- **Fixed remote navigation between the top bar and Movies** — focus now hands back to the first Movies item reliably, including while content is still becoming ready.
- **Fixed the 18+ genre being cut off** — the TV genre row now sizes itself to include all six tiles when Adult is enabled.

## Latest — Changes since V2357

### Movies home and personalization
- **Choose the home card layout** — select Portrait, Landscape, or Expanding in Settings → Home Layout; the choice applies to TMDB, Stremio, and CloudStream home rows.
- **Genre cards use TMDB artwork** — Action, Comedy, Drama, Horror, and Sci-Fi use matching artwork, cached locally and refreshed after the initial screen appears.
- **18+ shortcut follows Adult settings** — the Movies home shows an adult-sources entry only when Adult is enabled.

### Android TV navigation
- **Down from the navigation returns to Movies** — focus retries until the first Movies content target is ready.
- **Selected navigation pill fits its item** — the animated highlight now matches the selected icon-and-label bounds.
- **Smaller TV update downloads** — publish ARM64 and ARMv7 APKs and select the matching one automatically; keep the universal TV APK for older updaters.

## Latest — Changes since V2354

### Android TV Movies home
- **Pinned the hero and top navigation while browsing** — the banner stays in place while lower content scrolls, with the TV viewport sized for two visible shelves.
- **Replaced the shortcut row with genre discovery** — Action, Comedy, Drama, Horror, and Sci-Fi cards replace the Movies, TV Shows, Anime, Trending, and New Releases tiles; Comedy and Drama catalogues are now available.

## Latest — Changes since V2350

### Android TV
- **Navigation follows the app's real sections** — Movies, Library, Music, Live TV, and Adult are available from the top bar; Adult appears only when enabled in settings. TV Shows, Anime, and Categories remain in the Movies home shortcuts.
- **Branded TV header** — added the blue StreamCloud cloud mark and purple-blue wordmark.
- **More room for featured and continuing titles** — the Movies hero is taller and Continue Watching cards are wider, while the Movies, TV Shows, Anime, Adult, Trending, and New Releases shortcuts remain available.
- **Clearer remote focus** — a cyan focus outline now matches the rounded shape of the purple-blue selected tab.

## Changes since V2347

### Android TV
- **Refined the TV Movies home to match the supplied reference** — updated the wide-screen navigation and dark background while keeping the live movie content and TV focus behavior.

## Latest — Changes since V2324

### Music and Android Auto
- **Spotify search and discovery** — added a dedicated search and discovery experience, with broader browsing across Spotify content.
- **Spotify playlists are easier to manage** — add tracks, edit playlist details, sort tracks, and use playlist actions from StreamCloud.
- **Android Auto follows the selected music source** — source selection and playlist or artist queues stay consistent when browsing and playing in the car.

### Casting
- **More reliable Sonos track changes** — improved stream checks and cast-session handling to reduce disconnects between songs.

### Adult sources
- **XNXX now uses native playback** — browse and play through StreamCloud, with sign-in sessions retained on the device and provider verification preserved.
- **Refreshed adult-provider home feeds** — improved the mobile and TV browsing layouts for the supported adult sources.

### Startup, TV, and navigation
- **Fixed startup black screens on older Fire TV devices** — startup now avoids display handling that can leave older devices blank.
- **Matching branded startup screens** — mobile and TV now use the new StreamCloud splash screen.
- **Redesigned the TV Movies home and navigation** — updated the home layout and added animated navigation movement.
- **Faster cold-start readiness** — prioritize showing the first screen instead of starting all nonessential loading at once.
- **Smoother returns between pages** — reduced crossfading and preserved the selected source and page state while navigating back.

### Plugins and add-ons
- **Improved the CloudStream source picker** — added clearer source browsing and category filters.
- **Repository browsing and installation** — browse repositories, filter available plugins, and install from their repository pages.
- **Consistent plugin management across platforms** — refreshed CloudStream, Nuvio, and Stremio management pages and add-repository dialogs for mobile and TV.

## Latest — Changes since V2320

### Android TV display
- **Resolution and refresh rate are detected automatically** — keep the current resolution when it is 1080p or higher, then use the fastest reported mode up to 120 Hz (including 60 Hz when that is the best option); if the current mode is below 1080p, choose the highest supported 1080p-or-better mode.
- **Safer TV startup** — removed the manual refresh-rate setting and avoid requesting unsupported resolutions or arbitrary refresh rates above 120 Hz.

## Latest — Changes since V2245

### Music
- **Choose your music source** — switch between Spotify, YouTube Music, and offline downloads; source order and Spotify’s grid/list library layout now persist.
- **Spotify has full browsing and search pages** — explore Home, playlists, albums, and artists; search updates as you type, with listening history and request cooldowns.
- **Manage Spotify playlists from StreamCloud** — create playlists and add tracks from search and track menus using the connected account.
- **Offline music downloads are clearer** — YouTube Music download progress refreshes reliably.

### Adult video
- **Added PornMz and Beeg** — browse their catalogues and play videos in StreamCloud’s native player.
- **Added XHamster browsing and playback** — sign-in, category browsing, feed orientation, and native playback are supported.
- **Improved XFree sign-in and playback handoff** — verification sessions and callbacks are preserved through account setup and playback.
- **Improved Pornhub discovery** — search pagination and home categories now load more reliably.
- **More consistent adult video details** — providers use the shared detail and playback flow where supported.

### Movies and Android TV
- **Faster Movies home refreshes** — saved rows stay visible while updated content loads.
- **Smoother page changes** — transitions are applied across the app.
- **Higher-refresh TV support and sharper artwork** — improved display-mode handling and image clarity on compatible TVs.

### Casting and in-car playback
- **Sonos rooms appear grouped immediately** — saved room groups show while discovery refreshes, and incomplete scans no longer replace known groups with separate speakers.
- **Android Auto queues are more reliable** — playlist and artist browsing keeps the expected tracks in the queue.

## Latest — Changes since V2242

### Episode playback
- **One next-episode dialog** — The separate “Up next” chip is removed; the thumbnail, countdown, Play next, and Not now actions stay together in the dialog.
- **A 30-second decision window** — The dialog appears during the final 30 seconds, with its countdown following playback. Autoplay still waits until the current episode actually ends.
- **Timing regression coverage** — Added checks for the new 30-second countdown and visibility boundary.

## Latest — Changes since V2237

### Continue Watching
- **Landscape artwork on mobile cards** — Continue Watching cards now use wide backdrop artwork instead of portrait posters, keeping titles and watch progress together in the compact card. The saved poster remains available when no landscape image can be resolved.

### Episode playback
- **See the next episode before the current one ends** — A prompt now appears during the final 20 seconds, with the next episode’s thumbnail and a countdown tied to playback position.
- **Autoplay waits for the current episode to finish** — Reaching zero does not cut off playback; the next episode starts after the current one ends. Dismissing the prompt still prevents automatic advance, and streams without a known duration keep the existing post-end prompt.

### Release reliability
- **Fixed the TV release build error** — The next-episode prompt now uses its supplied playback-end state, so the TV release compiles.

## Latest — Changes since V2233

### Selected palette consistency
- **Movies home glow follows the selected palette** — the hero banner highlight uses the configured accent instead of artwork-derived colors.
- **Movie and music libraries keep separate themes** — the selected palette applies to Movie Library; Music Library retains its dynamic artwork theme.
- **Movie playback pop-ups follow the palette** — Continue Watching actions, source selection, episode/up-next panels, and playback errors use palette-aware surfaces, text, and focus colors.
- **Watch Party player panel follows the palette** — its dialog surface now uses the same selected app colors.

## Latest — Changes since V2229

### Movies home, Library, and Settings appearance
- **Reference palette colors match the supplied designs** — Modern Blue, Purple Aurora, Sunset Orange, Forest Green, and Light Clean use the specified background, surface, navigation-highlight, primary-text, and secondary-text colors.
- **Palette scope is limited to the requested screens** — Movies home, Library, and Settings use the selected palette; Music and movie/TV details keep their existing artwork-based styling.
- **Banner-derived color washes are removed from Movies home** — the page and hero no longer shift tint with the current artwork.
- **Palette values have regression tests** — added coverage for the reference color roles and legacy palette normalization.
## Latest — Changes since V2225

### Appearance and color palettes
- **Five app-wide palettes** — Choose Modern Blue, Purple Aurora, Sunset Orange, Forest Green, or Light Clean.
- **Consistent color across screens** — The selected palette now carries through the app theme, Library, and Settings instead of reverting to static colors.
- **Palette-aware controls** — Buttons, accents, and supporting surfaces follow the chosen color scheme.
- **Palette definitions are tested** — Added unit tests for palette values and legacy palette normalization.

## Latest — Changes since V2219

### Android TV Continue Watching
- **Wide landscape cards** — TV Continue Watching cards now use wide artwork instead of portrait posters, with title and episode/movie progress information kept readable. Backdrop artwork is used when available, with the saved poster as a fallback; the mobile layout is unchanged.

### Fire TV and Android TV idle recommendations
- **A title appears after two minutes without remote input** — On the TV Movies home, a full-screen recommendation shows artwork, title, release information, rating, overview, and the current clock/date. The featured artwork rotates periodically.
- **Remote controls work as expected** — OK opens the recommended title’s details; other remote input dismisses the idle screen. It is limited to the Movies home and is suppressed while search, dialogs, or the mini-player are active. The display is kept on only while the in-app idle screen is visible.
- **Remote-key handling is fixed** — The idle-screen controls now compile and respond correctly on both Android TV and mobile build variants.

## Latest — Changes since V2215

### Android TV
- **Clock and quick controls in the top bar** — Search and Settings now sit on the right beside a live local-time clock, while the main destinations stay centered.
- **Navigation stays out of the way while browsing** — The Movies top bar hides as you scroll down and returns when you scroll upward, reach the top, or restore remote focus.
- **Smoother poster-row browsing** — Focused TV posters move into place with a short tween instead of spring-like overshoot.
- **Release-build fix** — Corrected the duplicate Movies list-state declaration; the mobile and TV release builds and mobile unit tests pass.

## Latest — Changes since V2210

### Movies home
- **Faster startup and fresher sections** — Previously loaded movie rows are reused while stale results refresh, and CloudStream extractors initialize in the background instead of delaying app startup.
- **Amazon Prime-style TV browsing** — The selected poster stays in the first slot while the row scrolls beneath it across Continue Watching, TMDB, Stremio, and CloudStream rows.

### Android TV settings
- **Clearer sidebar icons** — Settings category icons are white while the purple selected-tab fill and outline remain.

## Latest — Changes since V2205

### Fire TV launcher
- **Branded artwork fits the Fire TV home row** — added a 16:9 StreamCloud banner with the app name at Android TV densities and set it directly on the TV launcher activity.
- **Updated adaptive launcher icon** — the cloud-and-play artwork now matches the Fire TV branding.

### TV settings
- **Cleaner remote focus** — navigating the settings sidebar keeps the purple fill on the selected section while focus-only rows show an outline without an inner fill.

## Latest — Changes since V2199

### Library
- **Clearer Library hold actions** — Existing mobile long-press and TV remote hold actions now show enlarged artwork over a blurred background, with the available item actions easier to see.

### Adult browsing and settings
- **App navigation appears only on adult-provider home screens** — It remains available on Pornhub and Eporner home screens, and stays hidden on Pornhub Shorts, Reddit, and RedGifs.
- **Adult sign-ins and controls have a dedicated settings page** — Reddit and Pornhub sign-in, Safe search, and the Adult tab PIN lock are grouped under Adult on phone and TV.

### Search and playback
- **Search is retained after viewing details** — Returning keeps the query and results, and TV search results have a stronger focus outline.
- **Portrait cards no longer get duplicate title-logo overlays** — Landscape and expanded TV cards retain their title artwork.
- **Resume-button styling is consistent** — Continue episode uses the same dark tint as Restart and Trailer.

## Latest — Changes since V2194

### Nuvio library sync
- **TV library removals sync across devices** — Deletions use the active Nuvio account and profile, and remain queued until the remote removal can be confirmed.

### Library actions
- **Manage saved titles with a hold** — Mobile long-press and TV remote hold open per-title actions, including Remove from library and Mark as watched.

### Home, search, and settings
- **TV home rows follow the configured order** — Provider and catalog ordering now matches the Layout settings.
- **Search is preserved when returning from a title** — The query and results stay available, and the search field has more room for its text.
- **TV Settings Back stays in the redesigned settings** — Back no longer returns to the legacy settings hub.

## Latest — Changes since V2183

### Nuvio playback sync
- **TV episode progress syncs more reliably across devices** — Episode identities, payload aliases, and progress acknowledgements are handled consistently so phone and TV Continue Watching can stay aligned.

### Android TV reliability
- **Fixed a focus-restoration crash** — TV focus recovery no longer releases the same Compose focus node twice during layout and navigation changes.

### Watch Party
- **Watch together with StreamCloud invite codes** — Independent StreamCloud rooms synchronize playback while participants can choose their own available sources.
- **Improved party and source panels** — Updated Watch Party controls and panels for clearer remote navigation.

### Settings and video player
- **Settings are easier to use with a TV remote** — TV settings use a category rail with a focused detail panel and TV-specific Account layout.
- **Cleaner TV playback controls** — The video player groups title, progress, elapsed/remaining time, and compact subtitle, audio, source, episode, and Watch Party actions along the bottom.

### Search results and icons
- **New TV source searches stay current** — Late results from an older search no longer replace or hide results from a newer one.
- **Updated app icons** — Google Material Symbols Rounded artwork is bundled for offline use.

## Latest — Changes since V2175

### Nuvio playback sync
- **Progress updates queue reliably across devices** — Nuvio playback progress is now queued with the correct app context so Continue Watching can catch up consistently on TV and mobile.

### Subtitles
- **Nuvio subtitles are available in movie playback** — subtitle tracks returned by Nuvio can now be surfaced and selected in the player when provided.

### Android TV playback
- **More playback compatibility controls** — TV settings now offer decoder fallback, tunneled playback, and display refresh-rate matching.
- **Settings are easier to navigate with a remote** — TV settings are organized by category with a focused detail panel.

## Latest — Changes since V2166

### Nuvio sync and Continue Watching
- **More reliable cross-device progress** — Nuvio playback positions and durations are normalized across units, and Continue Watching displays progress consistently.
- **TV episode progress is protected** — incomplete series identities no longer overwrite valid episode progress; episode numbers are recovered from series titles when available, and sync handles Nuvio series types and user profiles more consistently.

### Android TV and movies home
- **Movies is the TV library default** — Android TV opens the Movies section by default while mobile keeps its existing Music default.
- **More stable TV focus** — a focused Continue Watching card remains available while sync updates the row.
- **Cleaner catalog rows** — removed the “from Streaming Catalogs” subtitle on TV and mobile without removing the rows.

### Movie and TV details
- **Actor filmographies** — cast members open pages of their movie and TV credits, with links to each title.

## Latest — Changes since V2161

### Android TV and playback sync
- **Faster Android TV Movies home** — Removed a redundant Stremio catalog refresh after discovery and stopped reshuffling hero items on each refresh.
- **Continue Watching catches up across devices** — The active mobile Movies home requests Nuvio playback progress every two minutes; duplicate progress requests are throttled to once per minute, and polling pauses while the app is backgrounded or search is open.

## V2161 — Changes since V2156

### Nuvio sync
- TV episode continue-watching progress now syncs correctly when Nuvio omits separate season and episode fields; episode IDs preserve the right episode across account sync.
- Progress and watched episodes send both season/episode field formats for better compatibility with Nuvio.

### Movies home
- Phone and tablet use the normal app background instead of a colour wash sampled from the hero banner.
- Android TV limits the banner tint to the hero area and fades it to black just below the banner.

## Latest — Improvements since V2133

### Sync and library
- Bulk library deletions now sync to Nuvio, and TV watch-progress cleanup waits for the correct playback state.

### Movies and TV
- Added Skip Intro support using IntroDB.
- Added a shortcut to Android battery settings for background-playback troubleshooting.

### Music
- Applied dynamic music theming to Library, playback menus, queue/cast sheets, mini-player actions, and navigation.
- Added word-by-word timed lyrics.
- Playlist details now show an editable description, total runtime, and owner name/profile image; playlist descriptions sync with YouTube Music.
- Updated mobile Music Search with bottom-positioned search and voice controls, full-screen song recognition, keyboard-aware placement, matching dynamic themes, and cleaner search results without the mini-player overlay or stray borders.

### Sonos and casting
- Improved Sonos cast stability, audio compatibility, pause handling, and cast/queue sheet theming.
- Samsung/system volume controls can target Sonos while StreamCloud is backgrounded; volume changes are serialized and checked against the speaker.
- Added an in-app Sonos volume slider on Now Playing and automatic queue advancement when a track finishes, while keeping phone audio paused.

### Maintenance
- Removed inactive advertising scaffolding.

## V2133 — Watch progress sync and Android TV focus crash fixes

### Playback sync
- **Final watch position syncs reliably** — playback saves the final position and queues a follow-up Nuvio sync so it is not lost behind an in-flight progress update.

### Android TV
- **Safer remote navigation** — removed focus destinations that could point to a requester not attached to the current page, preventing the reported `FocusRequester is not initialized` crash.

## V2129 — Android TV focus styling hotfix

### Android TV
- **Cleaner remote focus styling** — removed the extra dark outlines while keeping the light-blue highlight on navigation, press-and-hold menus, and settings pages.
- **Manage Profiles fits its pill** — adjusted the profile-picker action so its label is no longer clipped.

## V2125 — Restart movies and episodes from details

### Playback
- **Restart from the beginning** — Movie and series details show a Restart action when playback progress exists. For series, it restarts the latest in-progress episode; choosing a source resets saved resume progress before playback begins.

## V2093 — Change Android system brightness from the player

### Video player
- **Brightness gestures now change device brightness** — writes Android's saved screen brightness across apps after the user grants system-settings access; the player restores its window to follow the device setting when it closes.

## V2089 — Continue Watching for streams without a reported duration

### Movies and TV
- **Partial playback stays available to resume across providers** — saves, shows, and restores progress even without a reported stream duration; the card uses a resume label rather than showing a false percentage. Known-duration completion handling is unchanged.

## V2087 — Android TV Movies focus traversal

### Android TV
- **Down from Movies navigation uses an explicit focus path** — navigation controls now direct focus to page content and leave the D-pad event available to Compose; the existing bounded retry remains a fallback.

## V2086 — Android TV Movies D-pad handoff

### Android TV
- **Down from Movies navigation works reliably** — the top bar now participates in focus tracking, and its Down handoff retries until page content receives focus before using spatial fallback.

## V2084 — Android TV Movies focus return

### Android TV
- **Reliable Movies hero return** — the top navigation immediately restores the Movies banner, and Down targets Play before falling back to nearby content.

## V2081 — Android TV Movies navigation fix

### Android TV
- **Movies banner focus returns reliably** — D-pad Down from the top navigation scrolls to the banner and focuses Play; D-pad Up returns focus to the navigation bar.

## V2078 — Continue Watching, Music, and TV navigation fixes

### Android TV navigation
- Focus returns to screen content after navigation, with a fallback when the destination is not ready.

### Music
- Paused-player controls are clearer, and Music navigation works more reliably with a remote.

### Continue Watching
- Deleted items stay removed after Nuvio sync; deletion markers remain queued until the remote record is confirmed gone.

## V2070 — TV detail title and artwork improvements

### Movie and TV details
- **More balanced TV title logos** — Logo artwork is sized more comfortably within the detail hero.
- **Sharper detail backdrops** — Movie and TV pages use higher-resolution TMDB artwork.

## V2067 — Android TV focused cards and detail logo fix

### Android TV Movies home
- Focused portrait cards now transition to a landscape layout and prefer backdrop artwork; the selected Poster style remains in effect when cards are unfocused.
- TMDB and Stremio rows show the available title/logo treatment on focused landscape cards.

### Movie and TV details
- The TV detail hero reserves only a modest top-navigation clearance and uses the remaining viewport to keep the title logo and Play controls visible when focused.

## V2064 — Android TV poster and detail logo fix

### Android TV Movies home
- Portrait, Landscape, and Auto card styles now remain consistent while a card is focused.
- Portrait cards keep their poster thumbnails with title/logo art instead of being forced into landscape.

### Movie and TV details
- The detail hero now fits the available TV viewport, keeping the title logo visible when Play receives focus.

## Latest — Android TV detail, artwork, and focus fixes

### Movie and TV details
- TV detail title logos fit within the hero without clipping.

### Movies home
- Android TV cards prefer landscape or backdrop artwork and show title/logo overlays; visible CloudStream cards request matching artwork before focus and display text while logos load.

### Navigation
- Pressing Back restores focus to screen content instead of the navigation bar across Android TV screens.

## Latest — TV detail title logo and backdrop seam fix

### Movie and TV details
- TV hero height now fits the available space below the top inset, keeping the title logo visible when Play receives focus.
- TV uses one continuous backdrop treatment so no hard horizontal edge crosses the title; mobile layout is unchanged.

## Latest — Full-screen trailers and larger title logos

### Movie and TV details
- The Trailer button now opens a dedicated full-screen player, with loading and unavailable states, a close control, and Android TV Back support.
- Full-screen trailers do not loop.
- TMDB title logos are larger and left-aligned on Android TV detail pages.

## Latest — TV detail banners fill the top inset

### Movie and TV details
- TV detail artwork now continues from the display top through the hero, while titles and playback controls remain below the top chrome.

## Latest — Android TV detail artwork width

### Movie and TV details
- TV detail backdrops now fill the hero area instead of appearing narrow and centered; mobile artwork and poster-only detail pages retain fit-to-area scaling.

## Latest — TV detail banner focus fix

### Movie and TV details
- TV detail artwork now stays below the top edge when the Play button receives focus; phone spacing is unchanged.

## Latest — Movie detail banner top clearance

### Movie and TV details
- Detail banners now start lower on mobile and Android TV to keep the artwork clear of the top edge.

## Latest — Home, artwork, and Continue Watching fixes

### Continue Watching
- Deleted items disappear immediately and stay hidden while sync completes; Nuvio tombstones remain queued until deletion is confirmed.

### Movies home
- TMDB home rows load from a persisted cache before refresh, with bounded collection and title-logo requests.
- Banner tint is sampled from the active artwork and drawn over the image; TMDB title logos appear on hero and poster surfaces.
- TV Play and More Info actions use pill-shaped buttons.

### Details and TV navigation
- Detail artwork preserves the full banner, scales to mobile width, and carries its extracted color around the image and down both sides before fading to black.
- Android TV remote focus handoffs now honor request results and fall back or retry when a target is not ready.

## Latest — Nuvio progress sync and movie-detail trailers

### Nuvio sync
- **Watch progress stays accurate across devices** — imported Nuvio progress preserves its original remote IDs, converts seconds and epoch-second timestamps to milliseconds, repairs older imports, and does not overwrite newer local playback.
- **Progress deletion syncs against the right Nuvio record** — account- and profile-scoped tombstones retain the original remote keys, serialize with other syncs, and remain queued until a linked profile confirms the delete. The app reports when the profile needs linking or the account needs reconnecting.

### Movie and TV details
- **Trailer playback is optional on detail pages** — TMDB title logos appear over the artwork hero, with a toggle to switch between the trailer and static artwork.
- **Trailer resolution uses available visual streams** — muxed or suitable adaptive YouTube video is selected, while the artwork remains available when no preview can be resolved.

## Latest — Movie home cards, profiles, and Continue Watching

    ### Movie home
    - **Expanded cards keep static artwork and titles** — TMDB, Stremio, and CloudStream home cards retain their artwork and title/logo treatment instead of playing trailer previews. Detail-page previews and the home hero preview are unchanged.

    ### Profiles and launch
    - **42 Nuvio catalog avatars** — The profile chooser adds the Nuvio avatar collection while keeping older saved avatar selections compatible.
    - **Choose a profile at launch** — The profile chooser opens before the home screen, and the splash-screen logo is removed.

    ### Continue Watching
    - **Watched episodes stay out of Continue Watching** — Episodes already marked watched no longer reappear as in-progress cards.

# StreamCloud

## Latest — Changes since V2161

### Android TV and playback sync
- **Faster Android TV Movies home** — Removed a redundant Stremio catalog refresh after discovery and stopped reshuffling hero items on each refresh.
- **Continue Watching catches up across devices** — The active mobile Movies home requests Nuvio playback progress every two minutes; duplicate progress requests are throttled to once per minute, and polling pauses while the app is backgrounded or search is open.

## Previous — Player navigation and TV up next

### Movie and TV playback
- **Back returns to details after playback** — Returning from movie or show playback no longer reopens the source picker or starts playback again.
- **Nuvio-style TV up next** — A compact chip appears during the final minute for TMDB-backed episodes. When playback ends, a dialog offers the next episode and a 10-second countdown when Autoplay next is enabled.

## Previous — Android TV home and streaming improvements

    ### Android TV home
    - **Focused catalog cards expand reliably** — moving focus to TMDB and Stremio cards opens their details.
    - **Artwork-matched hero gradient** — the top of the home banner uses the dominant color extracted from its artwork.

    ### Movie and TV playback
    - **Faster provider-priority auto-play** — playback starts when the first eligible provider in the configured priority order returns a stream, without waiting for all providers.

    ## Previous — Continue Watching and MoviePlayer improvements

### TV playback
- **Continue Watching follows the latest in-progress episode** — home cards stay aligned with the episode page, even when synced progress is under 1%.

### MoviePlayer
- **Clearer progress-bar focus** — the bar briefly scales up instead of showing the purple border.
- **Hold Left or Right to seek repeatedly** — rewind or skip forward while controls are hidden or the progress bar is focused.

## Previous — Fix a music playback thread crash

### Music playback
- **Liked-song refresh no longer crashes playback** — Media3 player state is read on the main thread, and results are ignored if playback has moved to another track.

## Previous — Continue Watching follows the current episode

### TV playback
- **Continue Watching shows the latest in-progress episode for each series** — Home cards use the same progress threshold as episode details, so a short synced position no longer leaves an older episode on the card.

## Previous — Android Auto music discovery and playback recovery

### Android Auto
- **Personalised Home shortcuts** — Speed Dial and Quick Picks surface tracks from recent, liked, and most-played music.
- **Better voice search** — Android Auto searches local tracks and YouTube Music, plays the best match, and distinguishes no results from an unavailable provider.
- **More reliable playback resumption** — saved queues preserve the active track, position, repeat, and shuffle settings; remote streams are resolved again after a service restart.
- **Current browse shelves** — relevant Android Auto sections refresh when the music library changes, and liked tracks are de-duplicated.

## Previous — Prioritise stream providers and auto-play

### Movie and TV playback
- **Choose which providers try first** — installed Stremio add-ons, Nuvio providers, and CloudStream plugins can be reordered in Settings.
- **Skip the source picker when desired** — auto-play starts with the first provider that returns a stream, with remaining provider results kept as playback fallbacks.
- **Auto-play works from direct source pages too** — while preferred providers are checked, StreamCloud shows progress instead of the source picker; downloads still require an explicit source.

## Previous — Continue series playback from the right episode

### TV playback
- **Resume or play the next episode** — the main button continues an episode from its saved position or starts the next unwatched episode, and follows the selected season.

## Previous — Title logos on mobile home thumbnails

### Movie and series cards
- **Titles appear over the artwork** — mobile home thumbnails show TMDB title-logo art when available, with readable text fallback when no logo exists. Android TV card behavior is unchanged.

## Previous — Faster, more reliable Movies home loading

### Movies home
- **Cached sections stay visible during refresh** — the home screen keeps showing existing movie rows while updated results load.
- **Categories appear as they finish loading** — each section can update without waiting for every TMDB request to complete.
- **Refreshes avoid duplicate work** — settings changes are combined, in-flight requests are deduplicated, and stale results refresh when you return after 15 minutes.

## Previous — Continue Watching crash and TV error text fix

### Continue Watching
- **Scrolling no longer crashes on shows with multiple saved episodes** — Each progress card uses the show's, season's, and episode's identity, so separate episode entries keep distinct keys.

### Android TV diagnostics
- **Crash details are easier to read on TV** — The previous-crash dialog title and report text use white for better contrast; mobile styling is unchanged.

## Previous — Android TV poster and loading quick fix

### Android TV
- **Focused movie and series cards expand again** — TMDB and Stremio catalog posters now open their focused details on Android TV.
- **Trailer previews return on focused cards** — TMDB-backed previews start for focused posters when a playable trailer is available.

### Home loading
- **Fewer title lookups at startup** — Landscape card titles render locally instead of requesting remote logos for every composed card; Stremio TMDB matching waits until a card remains focused.

## Previous — Watched episodes stay in sync across devices

### Playback sync
- **Reliable episode completion** — TV completion updates queue a guaranteed Nuvio sync, so frequent playback-position updates cannot replace the watched-state change.
- **Mobile catches up on return** — Nuvio refreshes when the mobile app returns to the foreground, so TV-watched episodes appear on mobile without switching profiles.

## Previous — Add Nuvio-style trailer audio

### Trailer previews
- **Adaptive YouTube trailers can play sound** — StreamCloud now pairs adaptive video and audio tracks when YouTube does not provide a muxed stream, with HLS, muxed MP4, and silent video as fallbacks.

## Previous — Keep Android TV trailers loading

### Trailer previews
- **Trailer previews stay available when YouTube has no audio-backed format** — The resolver now searches all supported clients for muxed audio/video first, then uses video-only adaptive playback only as a fallback.

## Previous — Android TV trailer audio fix

### Trailer previews
- **Trailer audio is restored on Android TV** — Preview resolution now requires an audio-backed stream instead of choosing a silent video-only adaptive track.

## Previous — Android TV playback, trailers, and episode progress

### Playback & navigation
- **More reliable Android TV source navigation** — Reopening Sources for a saved item returns to its movie or episode, while Back and long-press actions follow the remote's intent.
- **Trailer previews support adaptive video** — Previews can use video-only streams when needed and remain silent when no audio track is available.

### Watched episodes & resume
- **Episode-level watch history** — Completed episodes are tracked individually by show, season, and episode rather than marking the entire series watched.
- **Nuvio episode watch state syncs correctly** — Episode identifiers and metadata remain attached to the correct show during account synchronization.
- **Episode resumes preserve their identity** — Explicit progress keys are kept; episode-specific fallback keys are generated only when needed.

## Previous — Android TV hero and trailer autoplay

### Android TV
- **Navigation-safe, artwork-matched hero** — The rounded home banner now sits below the top navigation and uses a gradient tinted with its sampled artwork.
- **Trailer autoplay** — TMDB-backed home slides start audio-backed previews after two seconds; movie-detail previews start immediately.
- **Trailer recovery** — Empty TMDB video results trigger a fresh lookup; stream-resolution and playback failures retry once.

## Previous — Android TV and CloudStream improvements

### Android TV
- **More reliable trailer previews** — TV previews refresh a failed stream URL once to recover from transient playback errors.
- **Rounded home hero** — The Android TV banner is inset and uses rounded corners.
- **Horizontal profile picker** — TV profiles appear in a single row; the mobile profile grid is unchanged.

### CloudStream / CS3
- **Cleaner repository settings** — Removed the unused plugin search field while keeping repository and plugin management controls.
## Previous — Full-bleed Android TV hero and trailer audio

### Android TV
- **Full-bleed home banner** — movie artwork now reaches the screen edges, with carousel markers inside the banner and a top fade for navigation contrast.

### Trailer previews
- **Audio-backed previews** — trailer resolution skips video-only streams and uses muxed audio/video fallback streams, avoiding silent playback.

## Previous — Android TV movie detail and trailer hotfix

### Android TV
- **Inset widescreen home hero** — the movie billboard uses a rounded, inset layout.
- **Focused poster highlight** — the focus border stays on the expanded image instead of framing the title below it.
- **Side-by-side detail hero** — TV movie details place the title and playback actions beside the artwork and trailer.

### Trailer previews
- **Trailer audio is enabled** — movie-detail previews now play audible, looping trailers.

## Previous — Episode-first series details and trailer autoplay

### Series details
- **Episodes come first on mobile and Android TV** — the shared TMDB/Nuvio page now places season and episode browsing before secondary series information.
- **CloudStream and Stremio series pages** — episode lists appear before secondary metadata; selecting a Stremio episode requests that episode’s streams, while addons without episode lists retain their series-level stream fallback.
- **TV episode provider check** — CloudStream plugins are recognized when starting an episode from shared TMDB details.

### Trailer previews
- **TMDB movie and series banners** — available YouTube trailers autoplay muted and looped, with artwork retained if no playable trailer is available.
- **Home-card previews** — the existing focus delay remains unchanged.

## Previous — Stremio collection controls

### Stremio
- **No automatic collection imports** — adding an addon or opening Plugins no longer creates collections automatically; use an addon's Refresh action to import its catalogs on demand.
- **Local collection cleanup** — the upgrade removes collections marked as Stremio-generated while preserving manual and Nuvio-owned collections.

## Previous — Major Nuvio, music, and playback update

### Nuvio
- **Profile-scoped account sync** — Nuvio accounts, installed providers, saved repositories, and imported media now stay isolated per StreamCloud profile.
- **Automatic Nuvio synchronization** — profile changes and account updates refresh the correct Nuvio data without touching unrelated CloudStream plugin repositories.
- **More reliable Nuvio media imports** — imported movies and shows keep their metadata, artwork, provider identity, and Continue Watching context.
- **Provider request compatibility** — TMDB `/series` requests are corrected to `/tv`, and the common `api_kev` query typo is repaired before provider fetches.
- **Updated Nuvio login flow** — account setup follows the current Nuvio server and keeps profile navigation scoped correctly.

### Music
- **Personalized DJ radio** — DJ sessions can use listener preferences to build more relevant radio journeys while keeping preference signals on-device.
- **Smoother DJ transitions** — crossfade, transition announcements, narration timing, and voice tuning work together without pausing the music.
- **YouTube Music account menu** — account details and profile artwork are available from the music experience.
- **Dynamic music theming** — music surfaces follow the active appearance palette more consistently.

### Playback and navigation
- **Pornhub playback recovery** — playback can fail over between available qualities instead of stopping at the first rejected stream.
- **Live TV and Local Files tabs** — both content areas are available from the main navigation alongside the existing movie and music sections.
- **Expanded navigation** — the five-item navigation layout and profile-aware navigation graph keep section switching consistent.

### Music
- **Album songs stay audio-first** — ordinary songs now open with album artwork and audio controls instead of loading a visual music-video player.
- **Automatic music-video surfaces** — explicitly classified music videos use the visual player automatically, without a manual video/music switch.
- **Wide Listen together cards** — station cards now use a wide 16:9 banner layout on both playlist and song-based home rails.
- **More reliable home-feed playback metadata** — the YouTube Music models and home parser now stay aligned with the player’s song-versus-video classification.

### Release packaging
- Mobile and Android TV release APKs are published as separate assets.

## Android TV mini-player and Library layout

### Android TV
- **Library header makes room for playback** — removed the duplicate Library heading and StreamCloud branding on the TV Library page so the mini-player fits without crowding the centered search and tabs.
- **Compact mini-player metadata** — long track titles and artist names now scroll automatically, while the distracting playback bars have been removed.

## V1821 — Android TV search button hotfix

### Android TV
- **Round search control** — the top navigation search button now matches the circular Music action buttons below it while staying in the same position.
- **Consistent focus styling** — the search control uses the same filled surface and circular remote-focus border as the surrounding TV actions.

## V1817 — Android TV music focus and search hotfix

### Android TV
- **Music D-pad navigation works again** — pressing Down from the TV navigation now lands on the Music actions and continues into the content rails.
- **Music Search opens ready to use** — the search field is visible and focused immediately on TV, without an extra search-icon press.
- **Dynamic search styling** — the TV Music Search screen now follows the active app theme accent and uses matching focus treatment.
- **Cleaner search header** — removed the redundant TV back button while retaining remote Back navigation.

## V1813 — Android TV music navigation hotfix

### Android TV
- **Music navigation is clearer** — removed the duplicate Music search action and route the single top-navigation search button to Music Search or Movie Search based on the active section.
- **Mini-player stays docked** — starting music no longer opens Now Playing automatically; the top-left mini-player remains available for remote access to the full player.
- **Compact Speed dial** — music shortcuts now use a horizontal TV-friendly rail instead of oversized 3×3 cards.
- **Remote focus is visible** — playback controls, progress seeking, toggles, and action chips now use stronger focus borders and filled pills.

## V1809 — Android TV music player redesign

### Music
- **Spotify-style TV Now Playing** — artwork-led backdrop, prominent track metadata, wide progress controls, and clearer playback actions make music easier to use from a TV remote.
- **Quick return to playback** — a compact, focusable mini-player appears in the top-left of TV home screens whenever music is active and opens the full player without stopping playback.
- **Artist access from the TV player** — the new “About the artist” section provides a direct route to the artist search page.
- **Casting controls retained** — play/pause, seeking, skip, disconnect, shuffle, repeat, and like actions continue to use the existing playback and receiver state.

## V1792 — Android TV movie player and navigation improvements

### Movie player
- **Remaining time counts down correctly** — the right-hand playback timestamp now shows the time left in the film instead of repeating the full duration.
- **Cleaner TV controls** — the Portrait/Landscape control is hidden from the Android TV movie player because TV playback is already landscape-focused.
- **Source picker keeps remote focus** — opening the source picker moves the remote focus into the source panel and keeps it there until Back is pressed.
- **Player focus restores cleanly** — closing the source picker returns focus to the movie-player controls.

### Navigation
- **TV movie search navigation** — remote Down from the search field moves to the first real recent search or result.
- **Separated Music actions** — the Music screen’s Search, DJ, History, and Trending buttons now have clear spacing.

## V1781 — Android TV search and settings improvements

### Android TV
- **Theme-colored search focus** — the search field and movie or series result cards now use the selected Movies theme for their visible focus border and pill treatment.
- **Keyboard and remote Back behave consistently** — submitting with the TV keyboard Search action or pressing remote Back while the search field is focused closes the keyboard, refreshes the query, and moves focus to the first result.
- **Cleaner TV navigation** — the redundant top-left back button is hidden on Android TV while remaining available on mobile and tablet layouts.
- **TV-focused settings** — mobile-only settings such as Android Auto, Backup and restore, App logs, Picture in Picture, gesture controls, Discord Rich Presence, and external-browser options are hidden from the TV settings interface.

## V1772 — Android TV colored focus pills

### Android TV
- **Nuvio-style controller focus** — focused navigation items, settings rows, controls, and content targets now use the selected theme color with a filled pill background and animated border.
- **Theme-controlled focus color** — the Appearance → Color Theme selection now controls the TV controller focus color across the app.
- **Remote-friendly settings** — theme swatches, the settings back control, updater install button, and other previously plain controls now expose the same visible focus treatment.
- **Updater release notes** — available update notes are shown directly in the settings updater panel with a scrollable “What’s new” section.

## V1771 — Fire TV Cube installation compatibility

### Android TV
- **First-generation Fire TV Cube support** — the TV APK now includes both 64-bit ARM and 32-bit ARM native libraries.
- **Broader TV compatibility** — older Fire TV devices with a 32-bit Android userspace can install the TV APK while x86 architectures remain excluded.

## V1769 — Android TV movie search focus fix

### Android TV
- **D-pad Down now highlights results** — completed searches move focus directly to the first real movie or series card instead of an invisible list anchor.
- **Search/Enter works reliably** — after submitting a query with the Android TV keyboard, focus is restored to the first available result once it loads.
- **Nested result rows remain navigable** — the first-card handoff leaves normal left/right and row-to-row D-pad navigation intact.

## V1764 — Separate mobile and Android TV APKs

### Release packaging
- **Separate device APKs** — mobile and Android TV builds are now published as distinct release assets.
- **Smaller TV updates** — the Android TV APK targets ARM64 devices and excludes unused native architectures, reducing the download and install size substantially.
- **Safer automatic updates** — the in-app updater selects the TV APK on television devices and the mobile APK on phones and tablets.
- **Update compatibility preserved** — both variants keep the existing StreamCloud package ID and release signing configuration.

### Android TV
- **Search navigation works with a remote** — pressing D-pad Down from the search field now moves focus into the first result row.

APK assets: `StreamCloud-mobile-release.apk`, `StreamCloud-tv-release.apk`

## V1752 — Android TV and DLNA music casting controls

### Remote playback
- **Casting progress stays live** — Android TV and DLNA receivers now report their current position, duration, play state, and buffering state throughout playback.
- **Full transport controls** — the phone and Android TV interfaces can Play/Pause, seek, skip Previous or Next, and Disconnect while the receiver owns playback.
- **Track changes stay in sync** — queue transitions update the active Cast or DLNA destination without briefly routing commands back to the phone player.

### Receiver experience
- **Complete music metadata** — title, artist, album, and artwork are sent to supported Google Cast and DLNA receivers.
- **Responsive casting UI** — Now Playing, mini-player, TV, and casting handoff surfaces share the same receiver-owned state and identify the active destination.
- **More reliable sessions** — delayed receiver status no longer resets progress, and Cast suspension, reconnection, handoff, and disconnect paths clean up only the session they own.

APK: `StreamCloud-release.apk`

## V1740 — YouTube Music downloads and playback recovery

### YouTube Music
- **Downloaded songs play offline reliably** — completed downloads now resolve to their stable video-ID cache entry instead of trying to play the YouTube watch page.
- **Downloads start faster** — the extra CDN probe was removed, and shared stream resolution begins while the playback service starts.
- **Player and download caches work together** — already-buffered ranges can be reused when creating a permanent download.

### Recovery
- **CDN failures recover cleanly** — rejected signed URLs and incompatible partial data are evicted after `403` or `416` responses before retrying from byte zero.
- **Client fallback is safer** — rejected YouTube client labels are temporarily excluded while the maintained extractor fallback remains available.
- **Library download status is consistent** — stable video IDs and older watch-URL entries are both recognized.

### Movie settings
- Added preferred Dolby audio format settings that prioritize supported Dolby tracks without forcing unsupported decoding.

APK: `StreamCloud-release.apk`

## V1698 — Movie watchlists

### New
- Create separate named watchlists for movies and TV shows from Library.
- Save a movie or show to one or more watchlists from browsing, TMDB detail pages, and CloudStream detail pages.
- Select one item with a long press or the explicit Select action.
- Select all items, clear the selection, move selected items, or remove them from the current list.
- Delete custom watchlists without affecting movies saved in other lists.

### Reliability
- Existing saved items remain in the default Watchlist after the database migration.
- CloudStream, Reddit, and RedGifs source metadata remains attached when items are moved.
- Duplicate movies are prevented within each custom watchlist while allowing the same movie in multiple lists.
- Android TV list controls and selection states remain visible for remote navigation.

APK: `StreamCloud-release.apk`