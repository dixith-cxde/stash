package app.stash.bookmarks.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 Expressive shape, size and spacing tokens (dp).
 * Corner scale from androidx.compose.material3 `tokens/ShapeTokens.kt`, matching `src/theme/tokens.ts`.
 */
object Corner {
    val none: Dp = 0.dp
    val extraSmall: Dp = 4.dp
    val small: Dp = 8.dp
    val medium: Dp = 12.dp
    val large: Dp = 16.dp
    val largeIncreased: Dp = 20.dp
    val extraLarge: Dp = 28.dp
    val extraLargeIncreased: Dp = 32.dp
    val extraExtraLarge: Dp = 48.dp
    val full: Dp = 9999.dp
}

val StashShapes = Shapes(
    extraSmall = RoundedCornerShape(Corner.extraSmall),
    small = RoundedCornerShape(Corner.small),
    medium = RoundedCornerShape(Corner.medium),
    large = RoundedCornerShape(Corner.large),
    extraLarge = RoundedCornerShape(Corner.extraLarge),
    largeIncreased = RoundedCornerShape(Corner.largeIncreased),
    extraLargeIncreased = RoundedCornerShape(Corner.extraLargeIncreased),
    extraExtraLarge = RoundedCornerShape(Corner.extraExtraLarge),
)

enum class ButtonSizeName {
    XS,
    S,
    M,
    L,
    XL,
}

data class ButtonSizeTokens(
    val height: Dp,
    val icon: Dp,
    val square: Dp,
    val pressed: Dp,
    val horizontalPadding: Dp,
)

object ButtonSize {
    val xs = ButtonSizeTokens(32.dp, 20.dp, Corner.medium, Corner.small, 12.dp)
    val s = ButtonSizeTokens(40.dp, 20.dp, Corner.medium, Corner.small, 16.dp)
    val m = ButtonSizeTokens(56.dp, 24.dp, Corner.large, Corner.medium, 24.dp)
    val l = ButtonSizeTokens(96.dp, 32.dp, Corner.extraLarge, Corner.large, 48.dp)
    val xl = ButtonSizeTokens(136.dp, 40.dp, Corner.extraLarge, Corner.large, 64.dp)

    fun of(name: ButtonSizeName): ButtonSizeTokens = when (name) {
        ButtonSizeName.XS -> xs
        ButtonSizeName.S -> s
        ButtonSizeName.M -> m
        ButtonSizeName.L -> l
        ButtonSizeName.XL -> xl
    }
}

object Spacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val s: Dp = 8.dp
    val m: Dp = 12.dp
    val l: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
}

/** Stash layout constants matching `src/theme/tokens.ts`. */
object StashLayout {
    /** Screen side gutter for content. */
    val gutter: Dp = 16.dp
    /** Text column inset (titles, section headers). */
    val textInset: Dp = 24.dp
    /** Floating nav bar: 64dp, connected to the FAB, 16dp from edges, 20dp above bottom inset. */
    val navBarHeight: Dp = 64.dp
    val navBarBottom: Dp = 20.dp
    /** Scroll content bottom padding so the last row clears the floating bar. */
    val navBarClearance: Dp = 120.dp
    /** Gap between items in grids and stacks. */
    val gridGap: Dp = 8.dp
}
