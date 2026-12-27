/* Material 3 theme and Maxx logo component */
package com.maxx.voice.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.maxx.voice.*
import com.maxx.voice.core.*

val MaxxNavyDark = Color(0xFF101C3A)
val MaxxSurface = Color(0xFF1A2A4D)
val MaxxSurfaceHigh = Color(0xFF22365F)
val MaxxAccent = Color(0xFF1763E6)
val MaxxSky = Color(0xFF268BFF)
val MaxxIce = Color(0xFF66D7FF)
val MaxxOk = Color(0xFF4FE0B0)
val MaxxWarn = Color(0xFFFFC861)
val MaxxStop = Color(0xFFFF6B63)
val MaxxTextPrimary = Color(0xFFFFFFFF)
val MaxxTextSecondary = Color(0xFFD3E3FA)
val MaxxOutline = Color(0x33FFFFFF)

private val MaxxDarkColorScheme = darkColorScheme(
    primary = MaxxSky,
    onPrimary = Color.White,
    secondary = MaxxIce,
    onSecondary = MaxxNavyDark,
    tertiary = MaxxOk,
    background = MaxxNavyDark,
    onBackground = MaxxTextPrimary,
    surface = MaxxSurface,
    onSurface = MaxxTextPrimary,
    surfaceVariant = MaxxSurfaceHigh,
    onSurfaceVariant = MaxxTextSecondary,
    error = MaxxStop,
    onError = Color.White,
    outline = MaxxOutline
)

@Composable
fun MaxxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MaxxDarkColorScheme,
        content = content
    )
}

@Composable
fun MaxxLogo(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = R.drawable.ic_maxx_logo),
        contentDescription = "Maxx Logo",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
    )
}
