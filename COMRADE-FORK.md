# comrade-16 — personal Lawnchair 16 fork

Branch `comrade-16` = upstream `16-dev` plus four local patches (also in `local-patches/`):

1. theme-icon NPE fix + static clock,
2. workspace long-press menu opens on lift,
3. **edge dock**: a hologram dock over any app (opened by a Quick-tap / trigger activity), Nova-style tap and swipe
   slots, app search, hologram look (`assets/edgedock/dock.agsl`), a wallpaper tile that toggles ShaderEditor's
   wallpaper shelf (since 2026-12-25; the dock's own shader page was removed), edge handles on the home screen, and a block of
   bundled fonts at the top of the font picker.
4. (2026-12-25) the edge dock's wallpaper tile toggles ShaderEditor's wallpaper shelf; the dock's shader page is gone.

The bundled fonts (`lawnchair/assets/comrade_fonts/`, Adwaita Mono, Termux and Kustom fonts) are **not included**
because each has its own licence; put your own .ttf files there under the names listed in
`lawnchair/src/app/lawnchair/font/ComradeFonts.kt`, or remove those entries.

Build: `./gradlew assembleLawnWithQuickstepNightlyRelease`. Lawnchair is Apache-2.0 (see `LICENSE.txt`);
my changes are under the same licence. Built for one Pixel 10 Pro; proof of concept, not maintained.
