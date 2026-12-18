package cz.radimixx.trojka.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import cz.radimixx.trojka.game.Tile
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt

private val FaceColor = Color(0xFFFFF8E7)

/**
 * Jedna karta. Pozice/velikost se animují pružinou, takže přesun plocha -> zásobník,
 * návrat (Undo) i přeskládání zásobníku jsou plynulé bez další logiky.
 */
@Composable
fun TileView(
    tile: Tile,
    center: Offset,
    widthPx: Float,
    heightPx: Float,
    rotation: Float,
    z: Float,
    dimmed: Boolean,
    alpha: Float,
    highlight: Boolean,
    vanishing: Boolean,
    shakeNonce: Int,
    flipNonce: Int,
    introKey: Int,
    introDelayMs: Int,
) {
    val density = LocalDensity.current
    val c by animateOffsetAsState(center, spring(dampingRatio = 0.8f, stiffness = 420f), label = "pos")
    val w by animateFloatAsState(widthPx, spring(stiffness = 420f), label = "w")
    val h by animateFloatAsState(heightPx, spring(stiffness = 420f), label = "h")
    val rot by animateFloatAsState(rotation, spring(stiffness = 300f), label = "rot")
    val vanish by animateFloatAsState(if (vanishing) 0f else 1f, tween(240, delayMillis = 230), label = "vanish")
    val dim by animateFloatAsState(if (dimmed) 1f else 0f, tween(220), label = "dim")
    val a by animateFloatAsState(alpha, tween(220), label = "alpha")
    val glow by animateFloatAsState(if (highlight) 1f else 0f, tween(220), label = "glow")

    val intro = remember(introKey) { Animatable(0f) }
    LaunchedEffect(introKey) {
        delay(introDelayMs.toLong())
        intro.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 320f))
    }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shakeNonce) {
        if (shakeNonce > 0) {
            val amp = widthPx * 0.08f
            for (x in listOf(amp, -amp, amp * 0.6f, -amp * 0.6f, 0f)) shake.animateTo(x, tween(45))
        }
    }
    val flip = remember { Animatable(1f) }
    LaunchedEffect(flipNonce) {
        if (flipNonce > 0) {
            flip.animateTo(0f, tween(140))
            flip.animateTo(1f, tween(160))
        }
    }

    val depth = h * 0.07f
    val corner = min(w, h) * 0.16f
    Box(
        modifier = Modifier
            .zIndex(z)
            .offset { IntOffset((c.x - w / 2f + shake.value).roundToInt(), (c.y - h / 2f).roundToInt()) }
            .size(with(density) { w.toDp() }, with(density) { h.toDp() })
            .graphicsLayer {
                rotationZ = rot
                val s = intro.value * vanish
                scaleX = s * flip.value
                scaleY = s
                this.alpha = a
            }
            .drawBehind {
                val tint = Color(tile.type.tint)
                val faceSize = Size(size.width, size.height - depth)
                // stín + "hrana" karty v barvě typu
                drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(0f, depth * 1.6f), faceSize, CornerRadius(corner))
                drawRoundRect(tint, Offset(0f, depth), faceSize, CornerRadius(corner))
                drawRoundRect(FaceColor, Offset.Zero, faceSize, CornerRadius(corner))
                drawRoundRect(tint.copy(alpha = 0.55f), Offset.Zero, faceSize, CornerRadius(corner), style = Stroke(width = size.width * 0.035f))
                if (glow > 0f) {
                    drawRoundRect(
                        Color(0xFFFFEB3B).copy(alpha = glow),
                        Offset(-2f, -2f), Size(faceSize.width + 4f, faceSize.height + 4f), CornerRadius(corner),
                        style = Stroke(width = size.width * 0.08f),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tile.type.symbol,
            fontSize = with(density) { (min(w, h - depth) * 0.56f).toSp() },
            modifier = Modifier.padding(bottom = with(density) { depth.toDp() }),
        )
        if (dim > 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(bottom = with(density) { depth.toDp() })
                    .background(Color(0xFF1A1033).copy(alpha = 0.55f * dim), RoundedCornerShape(with(density) { corner.toDp() }))
            )
        }
    }
}
