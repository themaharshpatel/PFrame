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
import dev.maharshpatel.pframe.core.model.OverlayTextColor
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.ui.AllScreensPreview
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import java.time.ZoneOffset
import java.time.ZonedDateTime

// Compose previews of the overlays for a quick visual review (F06 section 6): each corner,
// each style and each size, on a white and on a black photo, plus split view, and the text
// colours (White and Auto) on white, black, mid-grey and saturated photos. Screenshot tests
// are not required.

/** The flat stand-in photo of a preview, top and bottom colours of its gradient. */
enum class PreviewPhoto(val top: Color, val bottom: Color) {
    /** Bright white. */
    White(Color.White, Color(0xFFE8F0FF)),

    /** Near black. */
    Black(Color.Black, Color(0xFF1A2230)),

    /** Mid grey, the hardest case for contrast. */
    MidGrey(Color(0xFF7A7A7A), Color(0xFF747474)),

    /** Saturated orange to teal. */
    Saturated(Color(0xFFFF6A00), Color(0xFF008C8C)),
}

/** One preview case: overlay settings over a stand-in photo. */
class OverlayPreviewCase(val settings: Settings.Overlays, val photo: PreviewPhoto, val split: Boolean = false) {
    override fun toString(): String =
        "${settings.clockCorner}/${settings.infoCorner} ${settings.style} ${settings.textSize} " +
            "${settings.textColor} ${photo.name}" + (if (split) " split" else "")
}

private val previewSettings = Settings.Overlays(photoPeople = true, photoDescription = true)

private fun onBoth(settings: Settings.Overlays, split: Boolean = false) =
    listOf(OverlayPreviewCase(settings, PreviewPhoto.White, split), OverlayPreviewCase(settings, PreviewPhoto.Black, split))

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

/** Weather and clock on opposite edges: clock at the bottom, then on top. */
class WeatherCases : PreviewParameterProvider<OverlayPreviewCase> {
    override val values = listOf(Corner.BottomLeft, Corner.TopRight)
        .flatMap { onBoth(previewSettings.copy(clockCorner = it)) }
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

/** White and Auto text colour on every stand-in photo, without a panel and with Blur. */
class ColorCases : PreviewParameterProvider<OverlayPreviewCase> {
    override val values = listOf(OverlayStyle.None, OverlayStyle.Blur).flatMap { style ->
        OverlayTextColor.entries.flatMap { color ->
            PreviewPhoto.entries.map { OverlayPreviewCase(previewSettings.copy(style = style, textColor = color), it) }
        }
    }.asSequence()
}

@AllScreensPreview
@Composable
private fun ColorsPreview(@PreviewParameter(ColorCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@AllScreensPreview
@Composable
private fun CornersPreview(@PreviewParameter(CornerCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@AllScreensPreview
@Composable
private fun WeatherPreview(@PreviewParameter(WeatherCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

/** A portrait window with the clock on top: two-line weather at the bottom. */
@Preview(widthDp = 411, heightDp = 891, showBackground = true)
@Composable
private fun PortraitClockTopPreview() = OverlayPreview(
    OverlayPreviewCase(previewSettings.copy(clockCorner = Corner.TopLeft), PreviewPhoto.Black),
)

@AllScreensPreview
@Composable
private fun StylesPreview(@PreviewParameter(StyleCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@AllScreensPreview
@Composable
private fun SizesPreview(@PreviewParameter(SizeCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@AllScreensPreview
@Composable
private fun SplitPreview(@PreviewParameter(SplitCases::class) case: OverlayPreviewCase) = OverlayPreview(case)

@Composable
private fun OverlayPreview(case: OverlayPreviewCase) {
    val base = case.photo.top
    val accent = case.photo.bottom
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

/** A small gradient bitmap standing in for F04's blurred background, darkened x0.75 like F04's. */
private fun previewBitmap(top: Color, bottom: Color): ImageBitmap {
    val image = ImageBitmap(64, 40)
    val paint = Paint().apply {
        shader = LinearGradientShader(Offset.Zero, Offset(0f, 40f), listOf(top.dimmed(), bottom.dimmed()))
    }
    Canvas(image).drawRect(Rect(0f, 0f, 64f, 40f), paint)
    return image
}

private fun Color.dimmed(): Color = Color(
    red * OverlayColors.BACKGROUND_DIM,
    green * OverlayColors.BACKGROUND_DIM,
    blue * OverlayColors.BACKGROUND_DIM,
)
