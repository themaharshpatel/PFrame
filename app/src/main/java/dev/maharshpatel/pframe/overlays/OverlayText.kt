package dev.maharshpatel.pframe.overlays

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.annotation.DrawableRes
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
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
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.OverlayTextColor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One layer of the readability shadow. Three layers (cosmetic pass, 2026-12-20): a wide soft
 * glow, a medium blur and a tight outline, kept on in every style.
 */
private class ShadowLayer(val alpha: Float, val blur: Dp, val offsetY: Dp)

private val ShadowLayers = listOf(
    ShadowLayer(alpha = 0.75f, blur = 12.dp, offsetY = 1.5.dp),
    ShadowLayer(alpha = 0.6f, blur = 4.dp, offsetY = 0.dp),
    ShadowLayer(alpha = 0.9f, blur = 1.dp, offsetY = 0.dp),
)

private val PanelShape = RoundedCornerShape(16.dp)
private val PanelPadding = 16.dp

/** Length of the Auto colour change, about the default photo transition (2 s). */
internal const val INK_FADE_MS = 2000

/** Outfit (SIL OFL 1.1) for the clock: Bold for the time, SemiBold for the date and marker. */
internal val ClockFont = FontFamily(
    Font(R.font.overlays_clock_bold, FontWeight.Bold),
    Font(R.font.overlays_clock_semibold, FontWeight.SemiBold),
)

/** Text and shadow colour of the overlay block around the reader. */
internal data class InkColors(val text: Color, val shadow: Color)

internal val LocalInk = compositionLocalOf { InkColors(Color.White, Color.Black) }

/** The ink an overlay panel picked (target, before the fade), for tests. */
internal val OverlayInkKey = SemanticsPropertyKey<OverlayInk>("OverlayInk")
internal var SemanticsPropertyReceiver.overlayInk by OverlayInkKey

/**
 * The area a photo covers (the whole screen, or one half in split view) and its blurred
 * background, so Blur style panels can draw the part of it under themselves and Auto colour
 * can sample it.
 */
@Stable
internal class Backdrop(val image: ImageBitmap?) {
    /** Top left of the area in root coordinates, px. */
    var origin by mutableStateOf(Offset.Zero)

    /** Size of the area, px. */
    var size by mutableStateOf(IntSize.Zero)

    /** All pixels of [image], row-major ARGB, read once; null without an image. */
    val pixels: IntArray? by lazy {
        image?.let { img ->
            IntArray(img.width * img.height).also { img.readPixels(it) }
        }
    }
}

/** Records the area of [backdrop] from this layout. */
internal fun Modifier.backdropArea(backdrop: Backdrop): Modifier = onGloballyPositioned {
    backdrop.origin = it.positionInRoot()
    backdrop.size = it.size
}

/**
 * One overlay block: a [Column] with the [style]'s panel (OVL-5). None has no panel; Solid
 * is black at 45 %; Blur is the crop of [backdrop]'s image under the panel plus black at
 * 30 % (Solid look without an image). With [textColor] Auto and a background image, the
 * block's ink is picked from the part of the image under it and fades on change.
 */
@Composable
internal fun OverlayPanel(
    style: OverlayStyle,
    backdrop: Backdrop,
    textColor: OverlayTextColor,
    horizontalAlignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val target by remember(backdrop, style, textColor) {
        derivedStateOf { pickInk(backdrop, style, textColor, origin - backdrop.origin, panelSize) }
    }
    val ink = animatedInk(target)
    val image = backdrop.image
    val panel = when {
        style == OverlayStyle.None -> Modifier
        style == OverlayStyle.Solid || image == null -> Modifier
            .clip(PanelShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(PanelPadding)
        else -> Modifier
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
    Column(
        modifier = modifier
            .onGloballyPositioned {
                origin = it.positionInRoot()
                panelSize = it.size
            }
            .semantics { target?.let { overlayInk = it } }
            .then(panel),
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.Top,
    ) {
        CompositionLocalProvider(LocalInk provides ink) { content() }
    }
}

/** The ink for a panel at [inArea] of [size] px, or null while Auto waits for a layout. */
private fun pickInk(
    backdrop: Backdrop,
    style: OverlayStyle,
    textColor: OverlayTextColor,
    inArea: Offset,
    size: IntSize,
): OverlayInk? {
    val image = backdrop.image
    val pixels = backdrop.pixels
    if (textColor == OverlayTextColor.White || image == null || pixels == null) return OverlayInk.White
    val area = backdrop.size
    if (size.width <= 0 || size.height <= 0 || area.width <= 0 || area.height <= 0) return null
    val src = OverlayFormat.backdropSource(
        imageWidth = image.width,
        imageHeight = image.height,
        areaWidth = area.width.toFloat(),
        areaHeight = area.height.toFloat(),
        panelX = inArea.x,
        panelY = inArea.y,
        panelWidth = size.width.toFloat(),
        panelHeight = size.height.toFloat(),
    )
    return OverlayColors.autoInk(OverlayColors.areaColor(pixels, image.width, src), style)
}

/** Fades the ink to [target]; the first known value is taken at once. */
@Composable
private fun animatedInk(target: OverlayInk?): InkColors {
    val text = remember { Animatable(Color.White) }
    val shadow = remember { Animatable(Color.Black) }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        val ink = target ?: return@LaunchedEffect
        val textTo = Color(ink.text.toArgb())
        val shadowTo = Color(ink.shadow.toArgb()).copy(alpha = ink.shadowAlpha)
        if (!placed) {
            text.snapTo(textTo)
            shadow.snapTo(shadowTo)
            placed = true
        } else {
            launch { text.animateTo(textTo, tween(INK_FADE_MS)) }
            launch { shadow.animateTo(shadowTo, tween(INK_FADE_MS)) }
        }
    }
    return InkColors(text.value, shadow.value)
}

/**
 * Overlay text in the block's ink with the three-layer shadow. The text is drawn once per
 * shadow layer, because a Compose text style has one shadow; only the top copy is in
 * semantics.
 */
@Composable
internal fun ShadowText(
    text: String,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    fontFamily: FontFamily? = null,
    fontFeatureSettings: String? = null,
    textAlign: TextAlign = TextAlign.Start,
    lineHeightScale: Float = 1.2f,
    maxLines: Int = Int.MAX_VALUE,
) {
    val density = LocalDensity.current
    val ink = LocalInk.current
    val base = TextStyle(
        color = ink.text,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        fontFeatureSettings = fontFeatureSettings,
        textAlign = textAlign,
        lineHeight = fontSize * lineHeightScale,
    )
    Box(modifier) {
        ShadowLayers.forEachIndexed { i, layer ->
            val style = with(density) {
                base.copy(
                    shadow = Shadow(
                        color = ink.shadow.copy(alpha = ink.shadow.alpha * layer.alpha),
                        offset = Offset(0f, layer.offsetY.toPx()),
                        blurRadius = layer.blur.toPx(),
                    ),
                )
            }
            val top = i == ShadowLayers.lastIndex
            Text(
                text = text,
                style = style,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = if (top) Modifier else Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/**
 * A Material Symbols icon of [size] in the block's ink with the same shadow layers as the
 * text. The shadows are blurred alpha masks made once per icon and size (no `RenderEffect`
 * on API 29).
 */
@Composable
internal fun ShadowIcon(@DrawableRes icon: Int, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ink = LocalInk.current
    val sizePx = with(density) { size.roundToPx() }.coerceAtLeast(1)
    val blurs = with(density) { ShadowLayers.map { it.blur.toPx() } }
    val offsets = with(density) { ShadowLayers.map { it.offsetY.toPx() } }
    val layers = remember(icon, sizePx, blurs) { IconLayers.build(context, icon, sizePx, blurs) }
    val paint = remember { Paint() }
    Canvas(modifier.size(size)) {
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            paint.colorFilter = null
            layers.masks.forEachIndexed { i, mask ->
                mask ?: return@forEachIndexed
                paint.color = ink.shadow.copy(alpha = ink.shadow.alpha * ShadowLayers[i].alpha).toArgb()
                native.drawBitmap(mask.bitmap, mask.x, mask.y + offsets[i], paint)
            }
            paint.color = android.graphics.Color.WHITE
            paint.colorFilter = PorterDuffColorFilter(ink.text.toArgb(), PorterDuff.Mode.SRC_IN)
            native.drawBitmap(layers.icon, 0f, 0f, paint)
        }
    }
}

/** A blurred alpha mask and where to draw it relative to the icon. */
private class MaskLayer(val bitmap: Bitmap, val x: Float, val y: Float)

/** The icon bitmap and one shadow mask per shadow layer. */
private class IconLayers(val icon: Bitmap, val masks: List<MaskLayer?>) {
    companion object {
        fun build(context: Context, icon: Int, sizePx: Int, blurs: List<Float>): IconLayers {
            val bitmap = ContextCompat.getDrawable(context, icon)?.toBitmap(sizePx, sizePx)
                ?: createBitmap(sizePx, sizePx)
            return IconLayers(bitmap, blurs.map { mask(bitmap, it) })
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
