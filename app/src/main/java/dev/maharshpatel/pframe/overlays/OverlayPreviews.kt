package dev.maharshpatel.pframe.overlays

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.maharshpatel.pframe.core.contracts.fakes.SampleData
import dev.maharshpatel.pframe.core.model.Corner
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.ui.FRAME_DEVICE
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import java.time.ZoneOffset
import java.time.ZonedDateTime

// Compose previews of the overlays for a quick visual review (F06 section 6): each corner,
// each style and each size, on a white and on a black photo, plus split view. Screenshot
// tests are not required.

/** One preview case: overlay settings over a white or black photo. */
class OverlayPreviewCase(val settings: Settings.Overlays, val whitePhoto: Boolean, val split: Boolean = false) {
    override fun toString(): String =
        "${settings.clockCorner}/${settings.infoCorner} ${settings.style} ${settings.textSize}" +
            (if (whitePhoto) " white" else " black") + (if (split) " split" else "")
}

private val previewSettings = Settings.Overlays(photoPeople = true, photoDescription = true)

private fun onBoth(settings: Settings.Overlays, split: Boolean = false) =
    listOf(OverlayPreviewCase(settings, true, split), OverlayPreviewCase(settings, false, split))

/** Clock and info corners, including both in one corner (stacked). */
class CornerCases : PreviewParameterProvider<OverlayPreviewCase> {
    override val values = listOf(
        Corner.BottomLeft to Corner.BottomRight,
        Corner.TopLeft to Corner.TopRight,
        Corner.TopRight to Corner.BottomLeft,
        Corner.BottomRight to Corner.TopLeft,
        Corner.BottomRight to Corner.BottomRight,
    ).flatMap { (clock, info) -> onBoth(previewSettings.copy(clockCorner = clock, infoCorner = info)) }
        .asSequence()
}

/** None, Solid and Blur styles. */
class StyleCases : PreviewParameterProvider<OverlayPreviewCase> {
    override val values = OverlayStyle.entries
        .flatMap { onBoth(previewSettings.copy(style = it)) }
        .asSequence()
}

/** Small, Medium and Large text. */
class SizeCases : PreviewParameterProvider<OverlayPreviewCase> {
    override val values = TextSize.entries
        .flatMap { onBoth(previewSettings.copy(textSize = it)) }
        .asSequence()
}

/** Split view, with the clock beside and on top of an info block. */
class SplitCases : PreviewParameterProvider<OverlayPreviewCase> {
    override val values = (
        onBoth(previewSettings, split = true) +
            onBoth(previewSettings.copy(clockCorner = Corner.BottomRight), split = true)
        ).asSequence()
}

@Preview(name = "Corners", device = FRAME_DEVICE)
@Composable
private fun CornersPreview(@PreviewParameter(CornerCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@Preview(name = "Styles", device = FRAME_DEVICE)
@Composable
private fun StylesPreview(@PreviewParameter(StyleCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@Preview(name = "Sizes", device = FRAME_DEVICE)
@Composable
private fun SizesPreview(@PreviewParameter(SizeCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@Preview(name = "Split", device = FRAME_DEVICE)
@Composable
private fun SplitPreview(@PreviewParameter(SplitCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@Composable
private fun OverlayPreview(case: OverlayPreviewCase) {
    val base = if (case.whitePhoto) Color.White else Color.Black
    val accent = if (case.whitePhoto) Color(0xFFE8F0FF) else Color(0xFF1A2230)
    val background = previewBitmap(base, accent)
    val weather = SampleData.weather
    val now = ZonedDateTime.ofInstant(weather.fetchedAt.plusSeconds(600), ZoneOffset.UTC)
    val memory = SampleData.photos[10]
    val first = OverlayPhoto(
        detail = SampleData.details.getValue(memory.id).copy(people = listOf("Alex", "Sam", "Zoë", "Ana", "Bo")),
        yearsAgo = 3,
        background = background,
    )
    val second = OverlayPhoto(SampleData.details.getValue(SampleData.photos[2].id), null, background)
    PFrameTheme {
        Box(Modifier.fillMaxSize()) {
            if (case.split) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(listOf(base, accent))))
                    Box(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(listOf(accent, base))))
                }
            } else {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(base, accent))))
            }
            OverlayLayer(
                settings = case.settings,
                units = Units.Metric,
                now = now,
                weather = weather,
                details = if (case.split) OverlayDetails.Split(first, second) else OverlayDetails.Single(first),
            )
        }
    }
}

/** A small gradient bitmap standing in for F04's blurred background. */
private fun previewBitmap(top: Color, bottom: Color): ImageBitmap {
    val image = ImageBitmap(64, 40)
    val paint = Paint().apply {
        shader = LinearGradientShader(Offset.Zero, Offset(0f, 40f), listOf(top, bottom))
    }
    Canvas(image).drawRect(Rect(0f, 0f, 64f, 40f), paint)
    return image
}
