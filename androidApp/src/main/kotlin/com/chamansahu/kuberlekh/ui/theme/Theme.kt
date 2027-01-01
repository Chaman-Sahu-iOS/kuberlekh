package com.chamansahu.kuberlekh.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Same palette as the blueprint: cobalt accent, saffron for "you act" moments.
private val LightColors = lightColorScheme(
    primary = Color(0xFF2756E0), onPrimary = Color.White,
    primaryContainer = Color(0xFFE5EBFC), onPrimaryContainer = Color(0xFF16337F),
    secondary = Color(0xFFD9831F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBEEDC), onSecondaryContainer = Color(0xFF7A4A10),
    background = Color(0xFFF5F6FA), onBackground = Color(0xFF151B2C),
    surface = Color.White, onSurface = Color(0xFF151B2C),
    surfaceVariant = Color(0xFFEEF0F5), onSurfaceVariant = Color(0xFF5B6479),
    outline = Color(0xFFDBE0EA), error = Color(0xFFC8423A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7598FF), onPrimary = Color(0xFF0B1638),
    primaryContainer = Color(0xFF1B2752), onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFEFA650), onSecondary = Color(0xFF3A2410),
    secondaryContainer = Color(0xFF3A2913), onSecondaryContainer = Color(0xFFFBE3C4),
    background = Color(0xFF0D111C), onBackground = Color(0xFFE6E9F1),
    surface = Color(0xFF151B2B), onSurface = Color(0xFFE6E9F1),
    surfaceVariant = Color(0xFF1F2638), onSurfaceVariant = Color(0xFF9AA3B7),
    outline = Color(0xFF273049), error = Color(0xFFF07B72),
)

object AppColors {
    val good = Color(0xFF17865A)
    val bad = Color(0xFFC8423A)

    /** One colour per category group, used for dots, avatars and bars. */
    /** "#7A5AD8" → colour (the user's colour for their own category). */
    fun hex(value: String): Color = Color(("FF" + value.removePrefix("#")).toLong(16))

    /** A category's colour: the one the user picked for their own category, else its group's. */
    fun category(c: com.chamansahu.kuberlekh.core.categorize.CategoryInfo): Color = c.color?.let(::hex) ?: group(c.group)

    /** Same, from a transaction's category id (null = no category). */
    fun category(id: String?): Color =
        com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.colorOf(id)?.let(::hex)
            ?: group(com.chamansahu.kuberlekh.core.categorize.CategoryCatalog.groupOf(id))

    fun group(group: String): Color = when (group) {
        "food" -> Color(0xFFD9831F)
        "groceries" -> Color(0xFF17865A)
        "shopping" -> Color(0xFF7A5AD8)
        "transport" -> Color(0xFF2A8BC9)
        "bills" -> Color(0xFFC8423A)
        "entertainment" -> Color(0xFFB0478F)
        "health" -> Color(0xFF0E9AA7)
        "home" -> Color(0xFF8A6A3B)
        "personal" -> Color(0xFFD8578A)
        "gifts" -> Color(0xFFB8860B)
        "money" -> Color(0xFF4A6FA5)
        "education" -> Color(0xFF6B8E23)
        "travel" -> Color(0xFF1E88A8)
        "income" -> Color(0xFF17865A) // money in: same green as "+"
        else -> Color(0xFF8891A5)
    }
}

@Composable
fun KuberLekhTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
