package com.quietplayer.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quietplayer.android.model.SleepTimerMode
import com.quietplayer.android.model.formatCountdownSeconds
import com.quietplayer.android.ui.theme.QpColors

@Composable
fun CrescentMoonIcon(
    modifier: Modifier = Modifier,
    color: Color = QpColors.AccentAmberGold
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = w * 0.08f,
                    top = h * 0.08f,
                    right = w * 0.92f,
                    bottom = h * 0.92f
                )
            )
        }
        val inner = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    left = w * 0.36f,
                    top = -h * 0.04f,
                    right = w * 1.12f,
                    bottom = h * 0.72f
                )
            )
        }
        val crescent = Path.combine(PathOperation.Difference, outer, inner)
        drawPath(crescent, color = color)
    }
}

@Composable
fun WaveformIcon(
    modifier: Modifier = Modifier,
    color: Color = QpColors.AccentInkBlue
) {
    Canvas(modifier = modifier) {
        val heights = floatArrayOf(0.32f, 0.62f, 0.95f, 0.56f, 0.78f)
        val strokeWidth = size.width * 0.11f
        val step = size.width / (heights.size + 1)
        val centerY = size.height / 2f
        heights.forEachIndexed { idx, ratio ->
            val x = step * (idx + 1)
            val halfH = (size.height * ratio) / 2f
            drawLine(
                color = color,
                start = Offset(x, centerY - halfH),
                end = Offset(x, centerY + halfH),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun BookCoverArtwork(
    sleepTimerMode: SleepTimerMode,
    sleepRemainingSeconds: Int,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cornerRadius = if (compact) 20.dp else 26.dp
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = if (compact) 12.dp else 16.dp,
                shape = RoundedCornerShape(cornerRadius),
                ambientColor = QpColors.AccentInkBlueDark.copy(alpha = 0.25f),
                spotColor = QpColors.AccentInkBlueDark.copy(alpha = 0.25f)
            )
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        QpColors.AccentInkBlueDark,
                        Color(0xFF2C4678)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val moonCenterX = w * 0.44f
            val moonCenterY = h * 0.45f
            val moonRadius = w * 0.21f

            val outer = Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        left = moonCenterX - moonRadius,
                        top = moonCenterY - moonRadius,
                        right = moonCenterX + moonRadius,
                        bottom = moonCenterY + moonRadius
                    )
                )
            }
            val cutRadius = moonRadius * 0.85f
            val cutCenterX = moonCenterX + moonRadius * 0.46f
            val cutCenterY = moonCenterY - moonRadius * 0.28f
            val inner = Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        left = cutCenterX - cutRadius,
                        top = cutCenterY - cutRadius,
                        right = cutCenterX + cutRadius,
                        bottom = cutCenterY + cutRadius
                    )
                )
            }
            val crescent = Path.combine(PathOperation.Difference, outer, inner)
            drawPath(
                path = crescent,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFF0D49B), QpColors.AccentAmberGold),
                    start = Offset(moonCenterX - moonRadius, moonCenterY - moonRadius),
                    end = Offset(moonCenterX + moonRadius, moonCenterY + moonRadius)
                )
            )

            // Three concentric soundwave arcs
            val arcCenter = Offset(w * 0.48f, h * 0.48f)
            val arcRadii = floatArrayOf(w * 0.14f, w * 0.21f, w * 0.28f)
            val strokeW = w * 0.018f
            arcRadii.forEach { radius ->
                drawArc(
                    color = QpColors.AccentAmberGoldLight.copy(alpha = 0.88f),
                    startAngle = -52f,
                    sweepAngle = 72f,
                    useCenter = false,
                    topLeft = Offset(arcCenter.x - radius, arcCenter.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }

        val badgeText: String? = when (sleepTimerMode) {
            SleepTimerMode.Off -> null
            is SleepTimerMode.AfterEpisodes -> "播完剩余 ${sleepTimerMode.remaining} 集后自动停止"
            is SleepTimerMode.AfterMinutes -> "定时停止 · ${formatCountdownSeconds(sleepRemainingSeconds)}"
        }

        if (badgeText != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (compact) 10.dp else 18.dp,
                        start = if (compact) 10.dp else 16.dp,
                        end = if (compact) 10.dp else 16.dp
                    )
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .padding(
                        horizontal = if (compact) 10.dp else 14.dp,
                        vertical = if (compact) 5.dp else 7.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CrescentMoonIcon(
                    modifier = Modifier.size(if (compact) 11.dp else 13.dp),
                    color = QpColors.AccentAmberGoldLight
                )
                Spacer(modifier = Modifier.width(if (compact) 5.dp else 7.dp))
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun DashedRoundedBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    backgroundColor: Color = QpColors.BgParchment,
    dashColor: Color = Color(0xFFCFC3B0),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(backgroundColor)
            .drawBehind {
                val stroke = Stroke(
                    width = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                )
                val r = cornerRadius.toPx()
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(r, r),
                    style = stroke
                )
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}
