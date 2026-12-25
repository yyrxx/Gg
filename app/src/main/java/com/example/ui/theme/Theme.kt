package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.config.LocalAiStrings
import com.example.config.LocalAppStrings
import com.example.config.LocalDevOpsStrings
import com.example.config.aiStringsFor
import com.example.config.devOpsStringsFor
import com.example.config.stringsFor
import com.example.model.AppLanguage
import com.example.model.ThemeMode

data class GitiSemanticColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val glassFill: Color,
    val glassBorder: Color,
    val isDark: Boolean
)

val LocalSemanticColors = staticCompositionLocalOf {
    GitiSemanticColors(
        success = AppColors.SuccessDark,
        successContainer = AppColors.SuccessContainerDark,
        onSuccessContainer = AppColors.OnSuccessContainerDark,
        warning = AppColors.WarningDark,
        warningContainer = AppColors.WarningContainerDark,
        onWarningContainer = AppColors.OnWarningContainerDark,
        info = AppColors.InfoDark,
        infoContainer = AppColors.InfoContainerDark,
        onInfoContainer = AppColors.OnInfoContainerDark,
        glassFill = AppColors.DarkGlassFill,
        glassBorder = AppColors.DarkGlassBorder,
        isDark = true
    )
}

private val GitiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GitiAppTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    language: AppLanguage = AppLanguage.AR,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDark
                controller.isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    val colorScheme = if (useDark) GitiDarkColorScheme else GitiLightColorScheme
    val semanticColors = if (useDark) {
        GitiSemanticColors(
            success = AppColors.SuccessDark,
            successContainer = AppColors.SuccessContainerDark,
            onSuccessContainer = AppColors.OnSuccessContainerDark,
            warning = AppColors.WarningDark,
            warningContainer = AppColors.WarningContainerDark,
            onWarningContainer = AppColors.OnWarningContainerDark,
            info = AppColors.InfoDark,
            infoContainer = AppColors.InfoContainerDark,
            onInfoContainer = AppColors.OnInfoContainerDark,
            glassFill = AppColors.DarkGlassFill,
            glassBorder = AppColors.DarkGlassBorder,
            isDark = true
        )
    } else {
        GitiSemanticColors(
            success = AppColors.SuccessLight,
            successContainer = AppColors.SuccessContainerLight,
            onSuccessContainer = AppColors.OnSuccessContainerLight,
            warning = AppColors.WarningLight,
            warningContainer = AppColors.WarningContainerLight,
            onWarningContainer = AppColors.OnWarningContainerLight,
            info = AppColors.InfoLight,
            infoContainer = AppColors.InfoContainerLight,
            onInfoContainer = AppColors.OnInfoContainerLight,
            glassFill = AppColors.LightGlassFill,
            glassBorder = AppColors.LightGlassBorder,
            isDark = false
        )
    }
    val layoutDirection = if (language == AppLanguage.AR) LayoutDirection.Rtl else LayoutDirection.Ltr
    val typography = buildAppTypography(language)
    val strings = stringsFor(language)
    val devOpsStrings = devOpsStringsFor(language)
    val aiStrings = aiStringsFor(language)

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalSemanticColors provides semanticColors,
        LocalAppStrings provides strings,
        LocalDevOpsStrings provides devOpsStrings,
        LocalAiStrings provides aiStrings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = GitiShapes,
            content = content
        )
    }
}
