package com.example.rainroute.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.example.rainroute.R

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val dmSans = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.dm_sans, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }
)

val Typography = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = dmSans),
        displayMedium = displayMedium.copy(fontFamily = dmSans),
        displaySmall = displaySmall.copy(fontFamily = dmSans),
        headlineLarge = headlineLarge.copy(fontFamily = dmSans),
        headlineMedium = headlineMedium.copy(fontFamily = dmSans),
        headlineSmall = headlineSmall.copy(fontFamily = dmSans),
        titleLarge = titleLarge.copy(fontFamily = dmSans),
        titleMedium = titleMedium.copy(fontFamily = dmSans),
        titleSmall = titleSmall.copy(fontFamily = dmSans),
        bodyLarge = bodyLarge.copy(fontFamily = dmSans),
        bodyMedium = bodyMedium.copy(fontFamily = dmSans),
        bodySmall = bodySmall.copy(fontFamily = dmSans),
        labelLarge = labelLarge.copy(fontFamily = dmSans),
        labelMedium = labelMedium.copy(fontFamily = dmSans),
        labelSmall = labelSmall.copy(fontFamily = dmSans)
    )
}
