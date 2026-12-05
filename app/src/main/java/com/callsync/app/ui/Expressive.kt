package com.callsync.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * Material 3 Expressive, built on the stable Material 3 library: rounder shapes, bolder titles and
 * springier screen transitions (see Motion). Pill-shaped chips and search field and rounded-square
 * call icons come from LocalThemeStyle (see pillOr and badgeShape). The library's own Expressive theme and components
 * (Expressive motion inside every component, shape-morphing loading indicator, connected button
 * groups) aren't in a stable Material 3 release this app can use yet; they can replace this file later.
 */

/** Rounder corners on cards, sheets, dialogs, chips and fields. */
private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Titles and labels a step bolder than standard Material 3. */
private val ExpressiveTypography = Typography().run {
    fun TextStyle.weight(weight: FontWeight) = copy(fontWeight = weight)
    copy(
        displayLarge = displayLarge.weight(FontWeight.Medium),
        displayMedium = displayMedium.weight(FontWeight.Medium),
        displaySmall = displaySmall.weight(FontWeight.Medium),
        headlineLarge = headlineLarge.weight(FontWeight.SemiBold),
        headlineMedium = headlineMedium.weight(FontWeight.SemiBold),
        headlineSmall = headlineSmall.weight(FontWeight.SemiBold),
        titleLarge = titleLarge.weight(FontWeight.SemiBold),
        titleMedium = titleMedium.weight(FontWeight.SemiBold),
        titleSmall = titleSmall.weight(FontWeight.SemiBold),
        labelLarge = labelLarge.weight(FontWeight.SemiBold),
    )
}

@Composable
internal fun ExpressiveTheme(colors: ColorScheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, shapes = ExpressiveShapes, typography = ExpressiveTypography, content = content)
}
