package com.quietplayer.android.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quietplayer.android.ui.theme.QpColors
import kotlin.math.PI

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

private data class VinylBookPalette(
    val dark: Color,
    val light: Color,
    val gold: Color
)

private val VINYL_BOOK_PALETTES = listOf(
    VinylBookPalette(Color(0xFF1E2B4D), Color(0xFF2C4678), Color(0xFFE6C48A)),
    VinylBookPalette(Color(0xFF453023), Color(0xFF694A36), Color(0xFFECD09B)),
    VinylBookPalette(Color(0xFF1D363D), Color(0xFF2E545E), Color(0xFFE2C58E)),
    VinylBookPalette(Color(0xFF223930), Color(0xFF36594B), Color(0xFFE8CA91)),
    VinylBookPalette(Color(0xFF372C42), Color(0xFF554466), Color(0xFFEAD09C)),
    VinylBookPalette(Color(0xFF4A352C), Color(0xFF735243), Color(0xFFEDD29E))
)

private fun paletteForFolder(folderName: String): VinylBookPalette {
    val clean = folderName.trim()
    if (clean.isEmpty() || clean == "根目录") return VINYL_BOOK_PALETTES[0]
    val hash = clean.fold(0) { acc, ch -> (acc * 31 + ch.code) and 0x7fffffff }
    return VINYL_BOOK_PALETTES[hash % VINYL_BOOK_PALETTES.size]
}

@Composable
fun BookCoverArtwork(
    folderName: String = "",
    isPlaying: Boolean = false,
    coverBitmap: ImageBitmap? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cornerRadius = if (compact) 20.dp else 26.dp

    if (coverBitmap != null) {
        val coverScale by animateFloatAsState(
            targetValue = if (isPlaying) 1.0f else 0.95f,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            label = "coverScale"
        )
        val shadowElevation by animateDpAsState(
            targetValue = if (isPlaying) (if (compact) 14.dp else 18.dp) else 8.dp,
            animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            label = "coverElevation"
        )
        Box(
            modifier = modifier
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = coverScale
                    scaleY = coverScale
                }
                .shadow(
                    elevation = shadowElevation,
                    shape = RoundedCornerShape(cornerRadius),
                    ambientColor = QpColors.AccentInkBlueDark.copy(alpha = 0.25f),
                    spotColor = QpColors.AccentInkBlueDark.copy(alpha = 0.25f)
                )
                .clip(RoundedCornerShape(cornerRadius))
                .background(QpColors.SurfaceIvory)
                .border(1.dp, QpColors.DividerStroke.copy(alpha = 0.7f), RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = coverBitmap,
                contentDescription = folderName.ifBlank { "专辑封面" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val palette = remember(folderName) { paletteForFolder(folderName) }
    val labelText = remember(folderName) {
        folderName.trim().takeIf { it.isNotEmpty() && it != "根目录" }?.take(4) ?: "静听"
    }

    var vinylAngle by remember { mutableFloatStateOf(20f) }
    var angularVelocity by remember { mutableFloatStateOf(if (isPlaying) 1f else 0f) }

    LaunchedEffect(isPlaying) {
        var lastNanos = 0L
        while (isPlaying || angularVelocity > 0.004f) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                } else {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    lastNanos = frameNanos
                    val target = if (isPlaying) 1f else 0f
                    angularVelocity += (target - angularVelocity) * minOf(1f, dt * 4.2f)
                    vinylAngle = (vinylAngle + dt * (360f / 28f) * angularVelocity) % 360f
                }
            }
        }
        if (!isPlaying) {
            angularVelocity = 0f
        }
    }

    val tonearmAngle by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -22f,
        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        label = "tonearmAngle"
    )

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#FFFDF9")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = if (compact) 10.dp else 14.dp,
                shape = RoundedCornerShape(cornerRadius),
                ambientColor = QpColors.TextPrimary.copy(alpha = 0.16f),
                spotColor = QpColors.TextPrimary.copy(alpha = 0.16f)
            )
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFFEFE9DC), Color(0xFFE7DFCF))
                )
            )
            .border(1.dp, QpColors.DividerStroke, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.47f
            val cy = h * 0.52f
            val outerR = w * 0.41f

            // Soft drop shadow beneath vinyl disc
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x3D141A24),
                        Color(0x18141A24),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy + outerR * 0.05f),
                    radius = outerR * 1.12f
                ),
                radius = outerR * 1.12f,
                center = Offset(cx, cy + outerR * 0.05f)
            )

            // Vinyl disc body
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF29303D), Color(0xFF1C212B), Color(0xFF141820)),
                    center = Offset(cx, cy),
                    radius = outerR
                ),
                radius = outerR,
                center = Offset(cx, cy)
            )

            // Fine concentric micro-grooves
            for (step in 0 until 10) {
                val r = outerR * (0.46f + step * 0.051f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.055f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }

            // Stationary diagonal specular highlight
            val discClip = Path().apply {
                addOval(Rect(cx - outerR * 0.98f, cy - outerR * 0.98f, cx + outerR * 0.98f, cy + outerR * 0.98f))
            }
            clipPath(discClip) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.03f),
                            Color.White.copy(alpha = 0.13f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        start = Offset(cx - outerR, cy - outerR),
                        end = Offset(cx + outerR, cy + outerR)
                    ),
                    topLeft = Offset(cx - outerR, cy - outerR),
                    size = Size(outerR * 2f, outerR * 2f)
                )
            }

            // Rotating center paper label
            val labelR = outerR * 0.43f
            withTransform({
                rotate(degrees = vinylAngle, pivot = Offset(cx, cy))
            }) {
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(palette.light, palette.dark),
                        start = Offset(cx - labelR, cy - labelR),
                        end = Offset(cx + labelR, cy + labelR)
                    ),
                    radius = labelR,
                    center = Offset(cx, cy)
                )

                drawCircle(
                    color = palette.gold,
                    radius = labelR * 0.86f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.4.dp.toPx())
                )

                // Top golden marker dot so disc rotation is immediately readable
                drawCircle(
                    color = palette.gold,
                    radius = (labelR * 0.065f).coerceAtLeast(1.8.dp.toPx()),
                    center = Offset(cx, cy - labelR * 0.56f)
                )

                // Centered serif short book title
                labelPaint.textSize = if (labelText.length >= 4) labelR * 0.34f else labelR * 0.39f
                val fm = labelPaint.fontMetrics
                val baselineY = cy + labelR * 0.43f - (fm.ascent + fm.descent) / 2f
                drawContext.canvas.nativeCanvas.drawText(
                    labelText,
                    cx,
                    baselineY,
                    labelPaint
                )

                // Center spindle hole
                drawCircle(
                    color = Color(0xFFEFE9DC),
                    radius = labelR * 0.14f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0x591E2430),
                    radius = labelR * 0.14f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            // Vintage brass tonearm pivoted near top-right
            val pivot = Offset(w * 0.835f, h * 0.165f)
            val elbow = Offset(w * 0.775f, h * 0.535f)
            val tip = Offset(w * 0.635f, h * 0.695f)
            val pivotRadius = w * 0.056f

            withTransform({
                rotate(degrees = tonearmAngle, pivot = pivot)
            }) {
                // Soft arm shadow
                drawLine(
                    color = Color(0x36141820),
                    start = Offset(pivot.x + 2.dp.toPx(), pivot.y + 3.dp.toPx()),
                    end = Offset(elbow.x + 2.dp.toPx(), elbow.y + 3.dp.toPx()),
                    strokeWidth = w * 0.022f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0x36141820),
                    start = Offset(elbow.x + 2.dp.toPx(), elbow.y + 3.dp.toPx()),
                    end = Offset(tip.x + 2.dp.toPx(), tip.y + 3.dp.toPx()),
                    strokeWidth = w * 0.022f,
                    cap = StrokeCap.Round
                )

                // Outer brass arm
                drawLine(
                    color = Color(0xFF8C6E45),
                    start = pivot,
                    end = elbow,
                    strokeWidth = w * 0.021f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFF8C6E45),
                    start = elbow,
                    end = tip,
                    strokeWidth = w * 0.021f,
                    cap = StrokeCap.Round
                )

                // Inner gold highlight
                drawLine(
                    color = QpColors.AccentAmberGoldLight,
                    start = pivot,
                    end = elbow,
                    strokeWidth = w * 0.0085f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = QpColors.AccentAmberGoldLight,
                    start = elbow,
                    end = tip,
                    strokeWidth = w * 0.0085f,
                    cap = StrokeCap.Round
                )

                // Angled headshell cartridge
                val angleRad = kotlin.math.atan2((tip.y - elbow.y).toDouble(), (tip.x - elbow.x).toDouble())
                val angleDeg = (angleRad * 180.0 / PI).toFloat()
                val cartW = w * 0.068f
                val cartH = w * 0.044f
                withTransform({
                    rotate(degrees = angleDeg, pivot = tip)
                }) {
                    drawRoundRect(
                        color = Color(0xFF2B3240),
                        topLeft = Offset(tip.x - cartW * 0.25f, tip.y - cartH / 2f),
                        size = Size(cartW, cartH),
                        cornerRadius = CornerRadius(w * 0.012f, w * 0.012f)
                    )
                    drawRoundRect(
                        color = QpColors.AccentAmberGold,
                        topLeft = Offset(tip.x - cartW * 0.25f, tip.y - cartH / 2f),
                        size = Size(cartW, cartH),
                        cornerRadius = CornerRadius(w * 0.012f, w * 0.012f),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }

                // Pivot base housing
                drawCircle(
                    color = Color(0xFFEFE9DC),
                    radius = pivotRadius,
                    center = pivot
                )
                drawCircle(
                    color = Color(0xFFC9BFA9),
                    radius = pivotRadius,
                    center = pivot,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawCircle(
                    color = QpColors.AccentAmberGold,
                    radius = pivotRadius * 0.42f,
                    center = pivot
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
