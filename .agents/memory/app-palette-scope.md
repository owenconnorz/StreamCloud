---
name: App palette scope
description: The user's intended screens for the reference color palettes and artwork-derived colors.
---

Use the Appearance palette as the single source of truth throughout Movies, including movie and TV details, stream selection, and movie catalogs. Remove the duplicate Movie Settings theme picker while keeping poster style there. Music should keep artwork-driven dynamic colors and use a stable dominant/vibrant seed that matches the user's MetroList reference. Adult remains on its existing theme behavior.

**Why:** the user confirmed the Appearance palette should apply to every Movies screen, including detail pages and the stream picker, and asked for Music's dynamic colors to match MetroList for the same track.

**How to apply:** read `color_palette` for all Movies surfaces and remove `movies_theme` consumers. Keep Music and Adult routes out of Movies-only palette wrappers; use album artwork only as the seed for Music's dynamic theme.
