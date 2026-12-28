package dev.kinoko.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.kinoko.app.R

/**
 * Official Kinoko Studio (:4200) palette:
 * deep cosmic plum-indigo surfaces, warm cream parchment ink, and vibrant botanical-psychedelic
 * accents (coral, amanita, mint, honey, lavender, cyan, peach).
 */
object Kinoko {
    // Surfaces (--bg, --bg-elevated, --bg-card-solid, --bg-input, --code-bg)
    val night = Color(0xFF13111C)          // --bg
    val night2 = Color(0xFF1B1828)         // --bg-elevated
    val panel = Color(0xFF211C31)          // --bg-card-solid
    val card = Color(0xD9221D32)           // --bg-card (rgba 34, 29, 50, ~0.85)
    val raised = Color(0xFF2A243E)         // elevated surface / menus
    val inputBg = Color(0xC80F0D18)        // --bg-input
    val codeBg = Color(0xE00C0A14)         // --code-bg
    val soft = Color(0x0DF6ECD5)           // --bg-soft

    // Borders (--border, --border-strong)
    val line = Color(0x1FF6ECD5)           // rgba(246, 236, 213, 0.12)
    val line2 = Color(0x3DF6ECD5)          // rgba(246, 236, 213, 0.24)

    // Typography inks (--ink, --ink-2, --ink-3)
    val text = Color(0xFFF6ECD5)           // --ink
    val text2 = Color(0xC2F6ECD5)          // --ink-2 (76%)
    val muted = Color(0x8FF6ECD5)          // ~56% (readable secondary)
    val faint = Color(0x7AF6ECD5)          // --ink-3 (48%)
    val onAccent = Color(0xFFFFFDF7)       // crisp warm white on coral/amanita buttons

    // Psychedelic botanical accents
    val coral = Color(0xFFFF5A5F)          // --coral
    val amanita = Color(0xFFE82424)        // --amanita
    val cream = Color(0xFFEEDEBA)          // --cream
    val mint = Color(0xFF6EE7A8)           // --mint
    val mintDeep = Color(0xFF34D399)       // --mint-deep
    val honey = Color(0xFFFFD75F)          // --honey
    val honeyDeep = Color(0xFFF5B731)      // --honey-deep
    val lavender = Color(0xFFC09EFF)       // --lavender
    val lavenderDeep = Color(0xFFA78BFA)   // --lavender-deep
    val cyan = Color(0xFF6EE7F9)           // --cyan
    val cyanDeep = Color(0xFF38BDF8)       // --cyan-deep
    val peach = Color(0xFFFF9EBB)          // --peach

    // Washes & tinted borders (matching Studio .badge.* and .msg-bubble.*)
    val coralWash = Color(0x24FF5A5F)
    val coralLine = Color(0x5CFF5A5F)
    val mintWash = Color(0x1F6EE7A8)
    val mintLine = Color(0x5C6EE7A8)
    val honeyWash = Color(0x21FFD75F)
    val honeyLine = Color(0x61FFD75F)
    val lavenderWash = Color(0x24C09EFF)
    val lavenderLine = Color(0x5EC09EFF)
    val cyanWash = Color(0x1F6EE7F9)
    val cyanLine = Color(0x5E6EE7F9)
    val peachWash = Color(0x1FFF9EBB)
    val peachLine = Color(0x5EFF9EBB)

    // Diff row washes
    val diffAddBg = Color(0x226EE7A8)
    val diffDelBg = Color(0x26FF5A5F)
    val diffHunkBg = Color(0x24C09EFF)

    // Signature Studio gradients
    val brandBrush = Brush.linearGradient(listOf(coral, honey, mint))
    val primaryBrush = Brush.linearGradient(listOf(coral, amanita))
    val activeNavBrush = Brush.linearGradient(listOf(Color(0x2BFF5A5F), Color(0x26C09EFF)))
    val activeSessionBrush = Brush.linearGradient(listOf(Color(0x22FF5A5F), Color(0x17FFD75F)))
    val userBubbleBrush = Brush.linearGradient(listOf(Color(0x24FFD75F), Color(0x1FFF5A5F)))
    val heroBrush = Brush.linearGradient(listOf(Color(0x1AFF5A5F), Color(0x17C09EFF), Color(0x176EE7A8)))

    // Compatibility aliases for shared components (Markdown, Commands, Attach, etc.)
    val green = mint
    val yellow = honey
    val red = coral
    val softRed = coral
    val blue = cyan
    val code = cyan
}

/** Plus Jakarta Sans: playful geometric sans used across Kinoko Studio (:4200). */
val StudioSans = FontFamily(
    Font(R.font.studio_jakarta_medium, FontWeight.Normal),
    Font(R.font.studio_jakarta_medium, FontWeight.Medium),
    Font(R.font.studio_jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.studio_jakarta_bold, FontWeight.Bold),
    Font(R.font.studio_jakarta_extrabold, FontWeight.ExtraBold),
)

/** JetBrains Mono: code panes, tool cards, diffs, and metadata badges. */
val StudioMono = FontFamily(
    Font(R.font.studio_mono, FontWeight.Normal),
    Font(R.font.studio_mono, FontWeight.Bold),
)

/** Noto Sans Mono with full box-drawing coverage for ANSI grids, tables, and Mermaid diagrams. */
val Mono = FontFamily(
    Font(R.font.kinoko_mono_regular),
    Font(R.font.kinoko_mono_bold, FontWeight.Bold),
)

private val scheme = darkColorScheme(
    primary = Kinoko.coral,
    onPrimary = Kinoko.onAccent,
    secondary = Kinoko.lavender,
    onSecondary = Kinoko.night,
    tertiary = Kinoko.mint,
    onTertiary = Kinoko.night,
    background = Kinoko.night,
    onBackground = Kinoko.text,
    surface = Kinoko.night,
    onSurface = Kinoko.text,
    surfaceVariant = Kinoko.panel,
    onSurfaceVariant = Kinoko.muted,
    surfaceContainer = Kinoko.panel,
    surfaceContainerHigh = Kinoko.raised,
    surfaceContainerLow = Kinoko.night2,
    outline = Kinoko.line,
    outlineVariant = Kinoko.line2,
    error = Kinoko.coral,
    onError = Kinoko.onAccent,
)

@Composable
fun KinokoTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = base.copy(
            headlineLarge = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp, color = Kinoko.text),
            headlineMedium = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = (-0.5).sp, color = Kinoko.text),
            titleLarge = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.3).sp, color = Kinoko.text),
            titleMedium = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp, color = Kinoko.text),
            bodyLarge = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.5.sp, color = Kinoko.text),
            bodyMedium = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 19.5.sp, color = Kinoko.text2),
            labelLarge = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = 18.sp),
            labelSmall = TextStyle(fontFamily = StudioMono, fontSize = 11.sp, lineHeight = 15.sp, color = Kinoko.muted),
        ),
        content = content,
    )
}
