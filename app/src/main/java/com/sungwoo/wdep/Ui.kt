package com.sungwoo.wdep

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Night = Color(0xFF16202A)
val NightText = Color(0xFFF2EEE6)
val Moon = Color(0xFFF6C667)
val Paper = Color(0xFFF7F5F0)
val Ink = Color(0xFF22303C)
val Accent = Color(0xFF2F6F73)
val Warn = Color(0xFFB4533A)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Accent, onPrimary = Color.White,
            secondaryContainer = Color(0xFFD7E8E6), onSecondaryContainer = Ink,
            background = Paper, surface = Paper, onSurface = Ink, onBackground = Ink,
            surfaceVariant = Color(0xFFECE8DF), error = Warn,
        ),
        content = content
    )
}

@Composable
fun nightFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = NightText, unfocusedTextColor = NightText,
    focusedBorderColor = Moon, unfocusedBorderColor = Color(0xFF5B6B78),
    focusedPlaceholderColor = Color(0xFF8C99A3), unfocusedPlaceholderColor = Color(0xFF8C99A3),
    cursorColor = Moon,
)
