package com.brendan.taverndeck.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val TavernBg = Color(0xFF0C1017)
val TavernPanel = Color(0xFF141A24)
val TavernCard = Color(0xFF1B2332)
val TavernGold = Color(0xFFE0B04B)
val TavernMana = Color(0xFF2563EB)
val TavernGreen = Color(0xFF34D399)

private val TavernDarkScheme = darkColorScheme(
    primary = TavernGold,
    onPrimary = Color(0xFF0C1017),
    secondary = Color(0xFF38BDF8),
    background = TavernBg,
    surface = TavernPanel,
    surfaceVariant = TavernCard,
    onBackground = Color(0xFFE6EDF3),
    onSurface = Color(0xFFE6EDF3)
)

@Composable
fun TavernDeckTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = TavernDarkScheme, content = content)
}
