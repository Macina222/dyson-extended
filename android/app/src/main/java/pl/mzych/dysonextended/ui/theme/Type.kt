package pl.mzych.dysonextended.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import pl.mzych.dysonextended.R

/**
 * Google Sans Flex: the typeface of Material 3 Expressive (open-source, OFL licence).
 * It is ONE variable font file (res/font/google_sans_flex.ttf); each weight below just tells
 * the file which point on its "wght" axis to use, so every weight comes from the same file.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun sansFlex(weight: FontWeight) = Font(
    resId = R.font.google_sans_flex,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val GoogleSansFlex = FontFamily(
    listOf(
        FontWeight.Light,
        FontWeight.Normal,
        FontWeight.Medium,
        FontWeight.SemiBold,
        FontWeight.Bold,
        FontWeight.ExtraBold,
    ).map(::sansFlex)
)

private fun TextStyle.flex() = copy(fontFamily = GoogleSansFlex)

/** Material's default sizes and spacing, all switched to Google Sans Flex. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val Typography: Typography = Typography().let { d ->
    Typography(
        displayLarge = d.displayLarge.flex(),
        displayMedium = d.displayMedium.flex(),
        displaySmall = d.displaySmall.flex(),
        headlineLarge = d.headlineLarge.flex(),
        headlineMedium = d.headlineMedium.flex(),
        headlineSmall = d.headlineSmall.flex(),
        titleLarge = d.titleLarge.flex(),
        titleMedium = d.titleMedium.flex(),
        titleSmall = d.titleSmall.flex(),
        bodyLarge = d.bodyLarge.flex(),
        bodyMedium = d.bodyMedium.flex(),
        bodySmall = d.bodySmall.flex(),
        labelLarge = d.labelLarge.flex(),
        labelMedium = d.labelMedium.flex(),
        labelSmall = d.labelSmall.flex(),
        // "Emphasized" styles: the bolder variants Expressive components use.
        displayLargeEmphasized = d.displayLargeEmphasized.flex(),
        displayMediumEmphasized = d.displayMediumEmphasized.flex(),
        displaySmallEmphasized = d.displaySmallEmphasized.flex(),
        headlineLargeEmphasized = d.headlineLargeEmphasized.flex(),
        headlineMediumEmphasized = d.headlineMediumEmphasized.flex(),
        headlineSmallEmphasized = d.headlineSmallEmphasized.flex(),
        titleLargeEmphasized = d.titleLargeEmphasized.flex(),
        titleMediumEmphasized = d.titleMediumEmphasized.flex(),
        titleSmallEmphasized = d.titleSmallEmphasized.flex(),
        bodyLargeEmphasized = d.bodyLargeEmphasized.flex(),
        bodyMediumEmphasized = d.bodyMediumEmphasized.flex(),
        bodySmallEmphasized = d.bodySmallEmphasized.flex(),
        labelLargeEmphasized = d.labelLargeEmphasized.flex(),
        labelMediumEmphasized = d.labelMediumEmphasized.flex(),
        labelSmallEmphasized = d.labelSmallEmphasized.flex(),
    )
}
