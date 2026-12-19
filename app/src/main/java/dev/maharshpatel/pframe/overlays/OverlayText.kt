package dev.maharshpatel.pframe.overlays

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.maharshpatel.pframe.core.model.OverlayStyle
import kotlin.math.roundToInt

/** Readability shadow (F06 section 5): two layers, kept on in every style. */
private object OverlayShadow {
    val wideColor = Color.Black.copy(alpha = 0.6f)
    val wideBlur = 8.dp
    val wideOffsetY = 1.dp
    val tightColor = Color.Black.copy(alpha = 0.4f)
    val tightBlur = 2.dp
}

private val PanelShape = RoundedCornerShape(16.dp)
private val PanelPadding = 16.dp

/**
 * The area a photo covers (the whole screen, or one half in split view) and its blurred
 * background, so Blur style panels can draw the part of it under themselves.
 */
@Stable
internal class Backdrop(val image: ImageBitmap?) {
    /** Top left of the area in root coordinates, px. */
    var origin by mutableStateOf(Offset.Zero)

    /** Size of the area, px. */
    var size by mutableStateOf(IntSize.Zero)
}

/** Records the area of [backdrop] from this layout. */
internal fun Modifier.backdropArea(backdrop: Backdrop): Modifier = onGloballyPositioned {
    backdrop.origin = it.positionInRoot()
    backdrop.size = it.size
}

/**
 * One overlay block: a [Column] with the [style]'s panel (OVL-5). None has no panel; Solid
 * is black at 45 %; Blur is the crop of [backdrop]'s image under the panel plus black at
 * 30 % (Solid look without an image).
 */
@Composable
internal fun OverlayPanel(
    style: OverlayStyle,
    backdrop: Backdrop,
    horizontalAlignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val panel = when (style) {
        OverlayStyle.None -> Modifier
        OverlayStyle.Solid -> Modifier
            .clip(PanelShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(PanelPadding)
        OverlayStyle.Blur -> {
            val image = backdrop.image
            if (image == null) {
                Modifier
                    .clip(PanelShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(PanelPadding)
            } else {
                var origin by remember { mutableStateOf(Offset.Zero) }
                Modifier
                    .onGloballyPositioned { origin = it.positionInRoot() }
                    .clip(PanelShape)
                    .drawBehind {
                        val area = backdrop.size
                        val inArea = origin - backdrop.origin
                        val src = OverlayFormat.backdropSource(
                            imageWidth = image.width,
                            imageHeight = image.height,
                            areaWidth = area.width.toFloat(),
                            areaHeight = area.height.toFloat(),
                            panelX = inArea.x,
                            panelY = inArea.y,
                            panelWidth = size.width,
                            panelHeight = size.height,
                        )
                        drawImage(
                            image = image,
                            srcOffset = IntOffset(src.left, src.top),
                            srcSize = IntSize(src.width, src.height),
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        )
                        drawRect(Color.Black.copy(alpha = 0.3f))
                    }
                    .padding(PanelPadding)
            }
        }
    }
    Column(
        modifier = modifier.then(panel),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.Top,
        content = content,
    )
}

/**
 * White overlay text with the two-layer shadow. The text is drawn twice, once per shadow
 * layer, because a Compose text style has one shadow; only the top copy is in semantics.
 */
@Composable
internal fun ShadowText(
    text: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) {
    val density = LocalDensity.current
    val base = TextStyle(
        color = Color.White,
        fontSize = fontSize,
        fontWeight = fontWeight,
        textAlign = textAlign,
        lineHeight = fontSize * 1.2f,
    )
    val wide = with(density) {
        base.copy(
            shadow = Shadow(
                color = OverlayShadow.wideColor,
                offset = Offset(0f, OverlayShadow.wideOffsetY.toPx()),
                blurRadius = OverlayShadow.wideBlur.toPx(),
            ),
        )
    }
    val tight = with(density) {
        base.copy(
            shadow = Shadow(
                color = OverlayShadow.tightColor,
                offset = Offset.Zero,
                blurRadius = OverlayShadow.tightBlur.toPx(),
            ),
        )
    }
    Box(modifier) {
        Text(
            text = text,
            style = wide,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { },
        )
        Text(text = text, style = tight, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A white weather icon of [size] with the same two-layer shadow as the text. The shadows are
 * blurred alpha masks made once per icon and size (no `RenderEffect` on API 29).
 */
@Composable
internal fun ShadowIcon(@DrawableRes icon: Int, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { size.roundToPx() }.coerceAtLeast(1)
    val wideBlur = with(density) { OverlayShadow.wideBlur.toPx() }
    val tightBlur = with(density) { OverlayShadow.tightBlur.toPx() }
    val wideOffsetY = with(density) { OverlayShadow.wideOffsetY.toPx() }
    val layers = remember(icon, sizePx, wideBlur, tightBlur) {
        IconLayers.build(context, icon, sizePx, wideBlur, tightBlur)
    }
    Canvas(modifier.size(size)) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            layers.wide?.let { native.drawBitmap(it.bitmap, it.x, it.y + wideOffsetY, layers.widePaint) }
            layers.tight?.let { native.drawBitmap(it.bitmap, it.x, it.y, layers.tightPaint) }
            native.drawBitmap(layers.icon, 0f, 0f, null)
        }
    }
}

/** A blurred alpha mask and where to draw it relative to the icon. */
private class MaskLayer(val bitmap: Bitmap, val x: Float, val y: Float)

/** The icon bitmap and its two shadow masks. */
private class IconLayers(val icon: Bitmap, val wide: MaskLayer?, val tight: MaskLayer?) {
    val widePaint = Paint().apply { color = OverlayShadow.wideColor.toArgb() }
    val tightPaint = Paint().apply { color = OverlayShadow.tightColor.toArgb() }

    companion object {
        fun build(context: Context, icon: Int, sizePx: Int, wideBlur: Float, tightBlur: Float): IconLayers {
            val bitmap = ContextCompat.getDrawable(context, icon)?.toBitmap(sizePx, sizePx)
                ?: createBitmap(sizePx, sizePx)
            return IconLayers(bitmap, mask(bitmap, wideBlur), mask(bitmap, tightBlur))
        }

        private fun mask(bitmap: Bitmap, radius: Float): MaskLayer? {
            if (radius <= 0f) return null
            val offset = IntArray(2)
            val paint = Paint().apply { maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL) }
            val alpha = bitmap.extractAlpha(paint, offset) ?: return null
            return MaskLayer(alpha, offset[0].toFloat(), offset[1].toFloat())
        }
    }
}
