@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.R

val GoogleSansFlexFontFamily = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_semi_bold, FontWeight.SemiBold),
    Font(R.font.google_sans_flex_bold, FontWeight.Bold),
)

val StashMonoFontFamily = FontFamily.Monospace

private val DefaultLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun flexStyle(
    sizeSp: Float,
    lineHeightSp: Float,
    weight: FontWeight,
    letterSpacingSp: Float,
): TextStyle = TextStyle(
    fontFamily = GoogleSansFlexFontFamily,
    fontSize = sizeSp.sp,
    lineHeight = lineHeightSp.sp,
    fontWeight = weight,
    letterSpacing = letterSpacingSp.sp,
    lineHeightStyle = DefaultLineHeightStyle,
)

/**
 * Exact 30-style M3 Expressive type scale (15 baseline + 15 emphasized) using Google Sans Flex,
 * matching `src/theme/type.ts` and `docs/m3-expressive.md` Appendix A.
 */
val StashTypography = Typography(
    displayLarge = flexStyle(57f, 64f, FontWeight.Normal, -0.2f),
    displayMedium = flexStyle(45f, 52f, FontWeight.Normal, 0f),
    displaySmall = flexStyle(36f, 44f, FontWeight.Normal, 0f),
    headlineLarge = flexStyle(32f, 40f, FontWeight.Normal, 0f),
    headlineMedium = flexStyle(28f, 36f, FontWeight.Normal, 0f),
    headlineSmall = flexStyle(24f, 32f, FontWeight.Normal, 0f),
    titleLarge = flexStyle(22f, 28f, FontWeight.Normal, 0f),
    titleMedium = flexStyle(16f, 24f, FontWeight.Medium, 0.2f),
    titleSmall = flexStyle(14f, 20f, FontWeight.Medium, 0.1f),
    bodyLarge = flexStyle(16f, 24f, FontWeight.Normal, 0.5f),
    bodyMedium = flexStyle(14f, 20f, FontWeight.Normal, 0.2f),
    bodySmall = flexStyle(12f, 16f, FontWeight.Normal, 0.4f),
    labelLarge = flexStyle(14f, 20f, FontWeight.Medium, 0.1f),
    labelMedium = flexStyle(12f, 16f, FontWeight.Medium, 0.5f),
    labelSmall = flexStyle(11f, 16f, FontWeight.Medium, 0.5f),
    displayLargeEmphasized = flexStyle(57f, 64f, FontWeight.Medium, 0f),
    displayMediumEmphasized = flexStyle(45f, 52f, FontWeight.Medium, 0f),
    displaySmallEmphasized = flexStyle(36f, 44f, FontWeight.Medium, 0f),
    headlineLargeEmphasized = flexStyle(32f, 40f, FontWeight.Medium, 0f),
    headlineMediumEmphasized = flexStyle(28f, 36f, FontWeight.Medium, 0f),
    headlineSmallEmphasized = flexStyle(24f, 32f, FontWeight.Medium, 0f),
    titleLargeEmphasized = flexStyle(22f, 28f, FontWeight.Medium, 0f),
    titleMediumEmphasized = flexStyle(16f, 24f, FontWeight.Bold, 0.15f),
    titleSmallEmphasized = flexStyle(14f, 20f, FontWeight.Bold, 0.1f),
    bodyLargeEmphasized = flexStyle(16f, 24f, FontWeight.Medium, 0.15f),
    bodyMediumEmphasized = flexStyle(14f, 20f, FontWeight.Medium, 0.25f),
    bodySmallEmphasized = flexStyle(12f, 16f, FontWeight.Medium, 0.4f),
    labelLargeEmphasized = flexStyle(14f, 20f, FontWeight.Bold, 0.1f),
    labelMediumEmphasized = flexStyle(12f, 16f, FontWeight.Bold, 0.5f),
    labelSmallEmphasized = flexStyle(11f, 16f, FontWeight.Bold, 0.5f),
)

/** Editorial treatments (`src/theme/type.ts`): hero moments only, never plain labels. */
object StashEditorialType {
    /** The "Stash" wordmark on Home. */
    val editorialLarge = flexStyle(56f, 60f, FontWeight.Bold, -1.2f)
    /** Quotes and highlights pulled out of a text. */
    val quote = flexStyle(18f, 26f, FontWeight.SemiBold, 0f)
}

enum class StashTypeVariant {
    DisplayLarge,
    DisplayMedium,
    DisplaySmall,
    HeadlineLarge,
    HeadlineMedium,
    HeadlineSmall,
    TitleLarge,
    TitleMedium,
    TitleSmall,
    BodyLarge,
    BodyMedium,
    BodySmall,
    LabelLarge,
    LabelMedium,
    LabelSmall,
    DisplayLargeEmphasized,
    DisplayMediumEmphasized,
    DisplaySmallEmphasized,
    HeadlineLargeEmphasized,
    HeadlineMediumEmphasized,
    HeadlineSmallEmphasized,
    TitleLargeEmphasized,
    TitleMediumEmphasized,
    TitleSmallEmphasized,
    BodyLargeEmphasized,
    BodyMediumEmphasized,
    BodySmallEmphasized,
    LabelLargeEmphasized,
    LabelMediumEmphasized,
    LabelSmallEmphasized,
    EditorialLarge,
    Quote;

    fun resolve(typography: Typography = StashTypography): TextStyle = when (this) {
        DisplayLarge -> typography.displayLarge
        DisplayMedium -> typography.displayMedium
        DisplaySmall -> typography.displaySmall
        HeadlineLarge -> typography.headlineLarge
        HeadlineMedium -> typography.headlineMedium
        HeadlineSmall -> typography.headlineSmall
        TitleLarge -> typography.titleLarge
        TitleMedium -> typography.titleMedium
        TitleSmall -> typography.titleSmall
        BodyLarge -> typography.bodyLarge
        BodyMedium -> typography.bodyMedium
        BodySmall -> typography.bodySmall
        LabelLarge -> typography.labelLarge
        LabelMedium -> typography.labelMedium
        LabelSmall -> typography.labelSmall
        DisplayLargeEmphasized -> typography.displayLargeEmphasized
        DisplayMediumEmphasized -> typography.displayMediumEmphasized
        DisplaySmallEmphasized -> typography.displaySmallEmphasized
        HeadlineLargeEmphasized -> typography.headlineLargeEmphasized
        HeadlineMediumEmphasized -> typography.headlineMediumEmphasized
        HeadlineSmallEmphasized -> typography.headlineSmallEmphasized
        TitleLargeEmphasized -> typography.titleLargeEmphasized
        TitleMediumEmphasized -> typography.titleMediumEmphasized
        TitleSmallEmphasized -> typography.titleSmallEmphasized
        BodyLargeEmphasized -> typography.bodyLargeEmphasized
        BodyMediumEmphasized -> typography.bodyMediumEmphasized
        BodySmallEmphasized -> typography.bodySmallEmphasized
        LabelLargeEmphasized -> typography.labelLargeEmphasized
        LabelMediumEmphasized -> typography.labelMediumEmphasized
        LabelSmallEmphasized -> typography.labelSmallEmphasized
        EditorialLarge -> StashEditorialType.editorialLarge
        Quote -> StashEditorialType.quote
    }
}
