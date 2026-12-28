package dev.kinoko.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.kinoko.app.R

/**
 * Official Kinoko Studio palette (matching Mycelium / Kinoko Studio):
 * warm obsidian ink, brass accents, cream ivory text, sage, amber, and rust.
 */
object Kinoko {
    // Surfaces
    val night = Color(0xFF0C0B09)          // --bg
    val night2 = Color(0xFF11100D)         // --bg-2
    val panel = Color(0xFF14120F)          // --solid
    val raised = Color(0xFF1A1713)         // --solid-2
    val surface = Color(0xFF181511)        // warm translucent-look card fill
    val surfaceHi = Color(0xFF221E18)      // hover / active card fill

    // Borders (--line / --line-2 / --line-3 over #0c0b09)
    val line = Color(0xFF28241E)
    val line2 = Color(0xFF39332A)
    val line3 = Color(0xFF5A5143)

    // Typography inks
    val text = Color(0xFFEFE8DC)           // --text
    val text2 = Color(0xFFCFC6B7)          // --text-2
    val muted = Color(0xFF9B9283)          // --muted
    val faint = Color(0xFF6F685C)          // --faint

    // Signature Kinoko Studio accents
    val brass = Color(0xFFD2AD78)          // --brass
    val brassHi = Color(0xFFECD09D)        // --brass-hi
    val brassDeep = Color(0xFFB18A56)      // --brass-deep
    val brassWash = Color(0x1AD2AD78)      // --brass-wash
    val brassLine = Color(0x5CD2AD78)      // --brass-line

    // Semantic accents
    val sage = Color(0xFFA4BD92)           // --sage (ok / online / added)
    val sageWash = Color(0xFF1A2218)       // subtle green tint for ok/diff+
    val sageLine = Color(0x57A4BD92)
    val amber = Color(0xFFE2B26C)          // --amber (connecting / shells / warn)
    val rust = Color(0xFFD47B62)           // --rust (error / stop / diff-)
    val rustWash = Color(0xFF261714)       // subtle rust tint for error/diff-
    val rustLine = Color(0x73D47B62)

    // Compatibility aliases so existing screens shift cleanly into the Studio palette
    val cream = brassHi
    val green = sage
    val yellow = amber
    val red = rust
    val softRed = brass
    val blue = Color(0xFFB5C7D9)           // soft slate-mist for links/terminal icons
    val code = brassHi
}

/** Instrument Serif: editorial display titles (Kinoko Studio). */
val StudioSerif = FontFamily(
    Font(R.font.studio_serif, FontWeight.Normal),
    Font(R.font.studio_serif_italic, FontWeight.Normal, FontStyle.Italic),
)

/** Hanken Grotesk: crisp UI sans (Kinoko Studio). */
val StudioSans = FontFamily(
    Font(R.font.studio_sans, FontWeight.Normal),
    Font(R.font.studio_sans, FontWeight.Medium),
    Font(R.font.studio_sans, FontWeight.SemiBold),
    Font(R.font.studio_sans, FontWeight.Bold),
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
    primary = Kinoko.brass,
    onPrimary = Kinoko.night,
    secondary = Kinoko.brassHi,
    onSecondary = Kinoko.night,
    tertiary = Kinoko.sage,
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
    error = Kinoko.rust,
    onError = Kinoko.night,
)

@Composable
fun KinokoTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = base.copy(
            headlineLarge = TextStyle(fontFamily = StudioSerif, fontSize = 36.sp, lineHeight = 40.sp, color = Kinoko.text),
            headlineMedium = TextStyle(fontFamily = StudioSerif, fontSize = 28.sp, lineHeight = 32.sp, color = Kinoko.text),
            titleLarge = TextStyle(fontFamily = StudioSerif, fontSize = 24.sp, lineHeight = 28.sp, color = Kinoko.text),
            titleMedium = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, color = Kinoko.text),
            bodyLarge = TextStyle(fontFamily = StudioSans, fontSize = 15.5.sp, lineHeight = 23.sp, color = Kinoko.text),
            bodyMedium = TextStyle(fontFamily = StudioSans, fontSize = 14.sp, lineHeight = 20.sp, color = Kinoko.text2),
            labelLarge = TextStyle(fontFamily = StudioSans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
            labelSmall = TextStyle(fontFamily = StudioMono, fontSize = 11.5.sp, lineHeight = 15.sp, color = Kinoko.muted),
        ),
        content = content,
    )
}
