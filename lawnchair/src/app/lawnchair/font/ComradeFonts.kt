package app.lawnchair.font

import android.content.Context

/**
 * Local patch (2026-11-22): the Termux font-modes set and the Pixel's Kustom fonts folder,
 * bundled in assets/comrade_fonts and shown as their own block at the top of the font picker.
 * Generated from fc-scan metadata (family + style) of the source files in
 * ~/builds/android/lawnchair-fonts-src on comrade.
 */
object ComradeFonts {

    data class BundledFontEntry(val family: String, val variant: String, val label: String, val path: String)

    val entries = listOf(
        BundledFontEntry("Adwaita Mono", "700", "Bold", "comrade_fonts/AdwaitaMono-Bold.ttf"),
        BundledFontEntry("Adwaita Mono", "700italic", "Bold Italic", "comrade_fonts/AdwaitaMono-BoldItalic.ttf"),
        BundledFontEntry("Adwaita Mono", "italic", "Italic", "comrade_fonts/AdwaitaMono-Italic.ttf"),
        BundledFontEntry("Adwaita Mono", "regular", "Regular", "comrade_fonts/AdwaitaMono-Regular.ttf"),
        BundledFontEntry("Caladea", "700", "Bold", "comrade_fonts/Caladea-Bold.ttf"),
        BundledFontEntry("Caladea", "700italic", "Bold Italic", "comrade_fonts/Caladea-BoldItalic.ttf"),
        BundledFontEntry("Caladea", "italic", "Italic", "comrade_fonts/Caladea-Italic.ttf"),
        BundledFontEntry("Caladea", "regular", "Regular", "comrade_fonts/Caladea-Regular.ttf"),
        BundledFontEntry("Carlito", "700", "Bold", "comrade_fonts/Carlito-Bold.ttf"),
        BundledFontEntry("Carlito", "700italic", "Bold Italic", "comrade_fonts/Carlito-BoldItalic.ttf"),
        BundledFontEntry("Carlito", "italic", "Italic", "comrade_fonts/Carlito-Italic.ttf"),
        BundledFontEntry("Carlito", "regular", "Regular", "comrade_fonts/Carlito-Regular.ttf"),
        BundledFontEntry("DejaVu Math TeX Gyre", "regular", "Regular", "comrade_fonts/DejaVuMathTeXGyre.ttf"),
        BundledFontEntry("DejaVu Sans", "700", "Bold", "comrade_fonts/DejaVuSans-Bold.ttf"),
        BundledFontEntry("DejaVu Sans", "700italic", "Bold Italic", "comrade_fonts/DejaVuSans-BoldOblique.ttf"),
        BundledFontEntry("DejaVu Sans", "200", "ExtraLight", "comrade_fonts/DejaVuSans-ExtraLight.ttf"),
        BundledFontEntry("DejaVu Sans", "italic", "Italic", "comrade_fonts/DejaVuSans-Oblique.ttf"),
        BundledFontEntry("DejaVu Sans", "regular", "Regular", "comrade_fonts/DejaVuSans.ttf"),
        BundledFontEntry("DejaVu Sans Condensed", "700", "Bold", "comrade_fonts/DejaVuSansCondensed-Bold.ttf"),
        BundledFontEntry("DejaVu Sans Condensed", "700italic", "Bold Italic", "comrade_fonts/DejaVuSansCondensed-BoldOblique.ttf"),
        BundledFontEntry("DejaVu Sans Condensed", "italic", "Italic", "comrade_fonts/DejaVuSansCondensed-Oblique.ttf"),
        BundledFontEntry("DejaVu Sans Condensed", "regular", "Regular", "comrade_fonts/DejaVuSansCondensed.ttf"),
        BundledFontEntry("DejaVu Sans Mono", "700", "Bold", "comrade_fonts/DejaVuSansMono-Bold.ttf"),
        BundledFontEntry("DejaVu Sans Mono", "700italic", "Bold Italic", "comrade_fonts/DejaVuSansMono-BoldOblique.ttf"),
        BundledFontEntry("DejaVu Sans Mono", "italic", "Italic", "comrade_fonts/DejaVuSansMono-Oblique.ttf"),
        BundledFontEntry("DejaVu Sans Mono", "regular", "Regular", "comrade_fonts/DejaVuSansMono.ttf"),
        BundledFontEntry("DejaVu Serif", "700", "Bold", "comrade_fonts/DejaVuSerif-Bold.ttf"),
        BundledFontEntry("DejaVu Serif", "700italic", "Bold Italic", "comrade_fonts/DejaVuSerif-BoldItalic.ttf"),
        BundledFontEntry("DejaVu Serif", "italic", "Italic", "comrade_fonts/DejaVuSerif-Italic.ttf"),
        BundledFontEntry("DejaVu Serif", "regular", "Regular", "comrade_fonts/DejaVuSerif.ttf"),
        BundledFontEntry("DejaVu Serif Condensed", "700", "Bold", "comrade_fonts/DejaVuSerifCondensed-Bold.ttf"),
        BundledFontEntry("DejaVu Serif Condensed", "700italic", "Bold Italic", "comrade_fonts/DejaVuSerifCondensed-BoldItalic.ttf"),
        BundledFontEntry("DejaVu Serif Condensed", "italic", "Italic", "comrade_fonts/DejaVuSerifCondensed-Italic.ttf"),
        BundledFontEntry("DejaVu Serif Condensed", "regular", "Regular", "comrade_fonts/DejaVuSerifCondensed.ttf"),
        BundledFontEntry("Jomolhari", "regular", "Regular", "comrade_fonts/Jomolhari-alpha3c-0605331.ttf"),
        BundledFontEntry("Liberation Mono", "700", "Bold", "comrade_fonts/LiberationMono-Bold.ttf"),
        BundledFontEntry("Liberation Mono", "700italic", "Bold Italic", "comrade_fonts/LiberationMono-BoldItalic.ttf"),
        BundledFontEntry("Liberation Mono", "italic", "Italic", "comrade_fonts/LiberationMono-Italic.ttf"),
        BundledFontEntry("Liberation Mono", "regular", "Regular", "comrade_fonts/LiberationMono-Regular.ttf"),
        BundledFontEntry("Noto Color Emoji", "regular", "Regular", "comrade_fonts/Noto-COLRv1.ttf"),
        BundledFontEntry("Noto Sans Mono CJK JP", "regular", "Regular", "comrade_fonts/NotoSansMonoCJK-VF.ttf"),
        BundledFontEntry("Roboto Condensed", "700", "Bold", "comrade_fonts/RobotoCondensed-Bold.ttf"),
        BundledFontEntry("Roboto Condensed", "regular", "Regular", "comrade_fonts/RobotoCondensed-Regular.ttf"),
        BundledFontEntry("Vazirmatn", "regular", "Regular", "comrade_fonts/Vazirmatn_wght_.ttf"),
        BundledFontEntry("Aliens & cows", "regular", "Regular", "comrade_fonts/aliens-cows.ttf"),
        BundledFontEntry("Atomic Age", "regular", "Regular", "comrade_fonts/atomic-age.ttf"),
        BundledFontEntry("FontAwesome", "regular", "Regular", "comrade_fonts/fontawesome-webfont.ttf"),
        BundledFontEntry("Hack", "regular", "Regular", "comrade_fonts/hack.ttf"),
        BundledFontEntry("Iosevka Term", "regular", "Regular", "comrade_fonts/iosevka-term.ttf"),
        BundledFontEntry("JetBrains Mono", "regular", "Regular", "comrade_fonts/jetbrains-mono.ttf"),
        BundledFontEntry("Monaspace Xenon Frozen", "regular", "Regular", "comrade_fonts/monaspace-xenon.ttf"),
        BundledFontEntry("Ubuntu Mono", "regular", "Regular", "comrade_fonts/ubuntu-mono.ttf"),
        BundledFontEntry("SpaceMono Nerd Font Mono", "regular", "Regular", "comrade_fonts/space-mono-nerd.ttf"),
        BundledFontEntry("Space Mono", "regular", "Regular", "comrade_fonts/SpaceMono-Regular.ttf"),
    )

    fun families(context: Context): List<FontCache.Family> {
        val assets = context.assets
        return entries
            .groupBy { it.family }
            .map { (family, items) ->
                FontCache.Family(
                    family,
                    items.associate { it.variant to FontCache.BundledFont(assets, it.path, it.family, it.variant, it.label) },
                )
            }
    }
}
