package com.example.liquidcam.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.liquidGlass(
    cornerRadius: Dp = 28.dp,
    alpha: Float = 0.16f
): Modifier = this
    .shadow(
        elevation = 18.dp,
        shape = RoundedCornerShape(cornerRadius),
        ambientColor = Color.Black.copy(alpha = 0.45f),
        spotColor = Color.Black.copy(alpha = 0.55f)
    )
    .clip(RoundedCornerShape(cornerRadius))
    .background(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = alpha + 0.10f),
                Color(0xFF1E1E24).copy(alpha = alpha + 0.24f),
                Color.White.copy(alpha = alpha * 0.65f)
            )
        )
    )
    .border(
        width = 1.2.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.72f),
                Color.White.copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.45f)
            ),
            start = Offset(0f, 0f),
            end = Offset(600f, 600f)
        ),
        shape = RoundedCornerShape(cornerRadius)
    )

fun Modifier.liquidBubble(
    cornerRadius: Dp = 50.dp,
    isHighlighted: Boolean = false
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(
        brush = Brush.verticalGradient(
            colors = if (isHighlighted) {
                listOf(
                    Color(0xFFFFE047),
                    Color(0xFFFFD60A)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color(0xFF141418).copy(alpha = 0.48f)
                )
            }
        )
    )
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isHighlighted) 0.9f else 0.55f),
                Color.White.copy(alpha = 0.12f)
            )
        ),
        shape = RoundedCornerShape(cornerRadius)
    )
