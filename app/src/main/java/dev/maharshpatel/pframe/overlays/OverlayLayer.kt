/**
 * Overlays (F06): clock, date, weather and photo info drawn over the slideshow. Pure UI
 * driven by parameters; the entry point is [OverlayLayer], called by F05.
 */
package dev.maharshpatel.pframe.overlays

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.model.Corner
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import java.time.ZonedDateTime
import java.util.Locale

/** Test tags of the overlay parts. */
object OverlayTags {
    /** The clock block (time, date, weather). */
    const val CLOCK_BLOCK = "overlays_clock_block"

    /** The time text. */
    const val TIME = "overlays_time"

    /** The date under the clock. */
    const val DATE = "overlays_date"

    /** The weather row (both lines). */
    const val WEATHER_ROW = "overlays_weather_row"

    /** Weather line 1: icon and current temperature. */
    const val WEATHER_NOW = "overlays_weather_now"

    /** Weather line 2: condition text and today's range. */
    const val WEATHER_DETAIL = "overlays_weather_detail"

    /** The weather condition icon. */
    const val WEATHER_ICON = "overlays_weather_icon"

    /** Icon before the memory label. */
    const val ICON_MEMORY = "overlays_icon_memory"

    /** Icon before the photo date. */
    const val ICON_DATE = "overlays_icon_date"

    /** Icon before the place. */
    const val ICON_PLACE = "overlays_icon_place"

    /** Icon before the people. */
    const val ICON_PEOPLE = "overlays_icon_people"

    /** Icon before the description. */
    const val ICON_DESCRIPTION = "overlays_icon_description"

    /** An info block; in split view there are two. */
    const val INFO_BLOCK = "overlays_info_block"
}

/** Margin of every block from its corner (OVL-4). */
private val CornerMargin = 32.dp

/** Gap between an info block stacked above the clock block. */
private val StackGap = 12.dp

/** Tabular digits, so the clock does not jiggle as digits change. */
private const val TABULAR = "tnum"

/** Icon before an info line, as a share of the line's text size. */
private const val LINE_ICON_SCALE = 0.9f

/** Gap between a line icon and its text, as a share of the text size. */
private const val LINE_ICON_GAP = 0.4f

/**
 * All overlays over the photo (OVL-1 to OVL-6, F06). Fills its parent; draw it above the
 * photo layer.
 *
 * @param settings overlay switches, corners, style and size.
 * @param units the weather unit setting; weather fetched in another unit is hidden.
 * @param now current time from `AppClock.ticks`, in the device time zone.
 * @param weather current weather from `WeatherRepository.now`; hidden when null or older
 *   than 2 hours (WTH-6).
 * @param details the photo, or two photos in split view, with their details.
 */
@Composable
fun OverlayLayer(
    settings: Settings.Overlays,
    units: Units,
    now: ZonedDateTime,
    weather: WeatherNow?,
    details: OverlayDetails,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val sizes = OverlayFormat.textSizes(settings.textSize)
    val clock = remember(settings, units, now, weather, locale) {
        clockContent(settings, units, now, weather, locale)
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        when (details) {
            is OverlayDetails.Single -> CornerArea(
                settings = settings,
                sizes = sizes,
                clock = clock,
                photo = details.photo,
                infoMaxWidth = maxWidth * 0.6f,
                split = false,
                modifier = Modifier.fillMaxSize(),
            )
            is OverlayDetails.Split -> {
                val half = maxWidth / 2
                val clockLeft = settings.clockCorner.isLeft
                Row(Modifier.fillMaxSize()) {
                    CornerArea(
                        settings = settings,
                        sizes = sizes,
                        clock = if (clockLeft) clock else null,
                        photo = details.left,
                        infoMaxWidth = half * 0.45f,
                        split = true,
                        modifier = Modifier.width(half).fillMaxHeight(),
                    )
                    CornerArea(
                        settings = settings,
                        sizes = sizes,
                        clock = if (clockLeft) null else clock,
                        photo = details.right,
                        infoMaxWidth = half * 0.45f,
                        split = true,
                        modifier = Modifier.width(half).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/** What the clock block shows; null items are hidden. */
private data class ClockContent(val time: ClockText?, val date: String?, val weather: WeatherNow?) {
    val isEmpty: Boolean get() = time == null && date == null && weather == null
}

private fun clockContent(
    settings: Settings.Overlays,
    units: Units,
    now: ZonedDateTime,
    weather: WeatherNow?,
    locale: Locale,
): ClockContent = ClockContent(
    time = if (settings.clock) OverlayFormat.time(now, settings.use24h, locale) else null,
    date = if (settings.clock) OverlayFormat.date(now, settings.datePattern, locale) else null,
    weather = weather?.takeIf {
        settings.weather && OverlayFormat.isWeatherShown(it, units, now.toInstant())
    },
)

private val Corner.isLeft: Boolean get() = this == Corner.TopLeft || this == Corner.BottomLeft

private fun Corner.alignment(): Alignment = when (this) {
    Corner.TopLeft -> Alignment.TopStart
    Corner.TopRight -> Alignment.TopEnd
    Corner.BottomLeft -> Alignment.BottomStart
    Corner.BottomRight -> Alignment.BottomEnd
}

private fun Corner.horizontal(): Alignment.Horizontal = if (isLeft) Alignment.Start else Alignment.End

private fun Corner.textAlign(): TextAlign = if (isLeft) TextAlign.Start else TextAlign.End

/**
 * One photo's area: the whole screen, or a half in split view. Holds the info block at
 * `infoCorner` and, when given, the clock block at `clockCorner`. When both share a corner
 * the info block stacks above the clock block.
 */
@Composable
private fun CornerArea(
    settings: Settings.Overlays,
    sizes: OverlayTextSizes,
    clock: ClockContent?,
    photo: OverlayPhoto,
    infoMaxWidth: Dp,
    split: Boolean,
    modifier: Modifier,
) {
    val backdrop = remember(photo.background) { Backdrop(photo.background) }
    val locale = LocalLocale.current.platformLocale
    val maxPeople = if (split) OverlayFormat.MAX_PEOPLE_SPLIT else OverlayFormat.MAX_PEOPLE
    val lines = remember(photo.detail, photo.yearsAgo, settings, maxPeople, locale) {
        OverlayFormat.infoLines(photo.detail, photo.yearsAgo, settings, maxPeople, locale)
    }
    val showClock = clock != null && !clock.isEmpty
    Box(modifier.backdropArea(backdrop)) {
        val info: @Composable () -> Unit = {
            InfoBlock(
                lines = lines,
                settings = settings,
                sizes = sizes,
                backdrop = backdrop,
                maxWidth = infoMaxWidth,
                hideLongDescription = split,
            )
        }
        val clockBlock: @Composable () -> Unit = {
            if (showClock && clock != null) ClockBlock(clock, settings, sizes, backdrop)
        }
        if (showClock && settings.clockCorner == settings.infoCorner) {
            val corner = settings.clockCorner
            Column(
                modifier = Modifier.align(corner.alignment()).padding(CornerMargin),
                horizontalAlignment = corner.horizontal(),
            ) {
                info()
                if (!lines.isEmpty) Spacer(Modifier.height(StackGap))
                clockBlock()
            }
        } else {
            Box(Modifier.align(settings.infoCorner.alignment()).padding(CornerMargin)) { info() }
            if (showClock) {
                Box(Modifier.align(settings.clockCorner.alignment()).padding(CornerMargin)) { clockBlock() }
            }
        }
    }
}

/** Time, date under it, weather row under the date (OVL-1, OVL-2). */
@Composable
private fun ClockBlock(
    clock: ClockContent,
    settings: Settings.Overlays,
    sizes: OverlayTextSizes,
    backdrop: Backdrop,
) {
    val corner = settings.clockCorner
    OverlayPanel(
        style = settings.style,
        backdrop = backdrop,
        textColor = settings.textColor,
        horizontalAlignment = corner.horizontal(),
        modifier = Modifier.testTag(OverlayTags.CLOCK_BLOCK),
    ) {
        clock.time?.let { time ->
            Row(Modifier.testTag(OverlayTags.TIME)) {
                ShadowText(
                    text = time.time,
                    fontSize = sizes.time.sp,
                    modifier = Modifier.alignByBaseline(),
                    fontWeight = FontWeight.Bold,
                    fontFamily = ClockFont,
                    fontFeatureSettings = TABULAR,
                    lineHeightScale = 1.05f,
                    maxLines = 1,
                )
                time.marker?.let { marker ->
                    Spacer(Modifier.width((sizes.time * 0.08f).dp))
                    ShadowText(
                        text = marker,
                        fontSize = sizes.marker.sp,
                        modifier = Modifier.alignByBaseline(),
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = ClockFont,
                        maxLines = 1,
                    )
                }
            }
        }
        clock.date?.let {
            ShadowText(
                text = it,
                fontSize = sizes.date.sp,
                modifier = Modifier.testTag(OverlayTags.DATE),
                fontWeight = FontWeight.SemiBold,
                fontFamily = ClockFont,
                maxLines = 1,
            )
        }
        clock.weather?.let {
            WeatherRow(it, sizes, corner.horizontal(), Modifier.testTag(OverlayTags.WEATHER_ROW))
        }
    }
}

/**
 * Weather on two lines (OVL-2, cosmetic pass): icon and current temperature, larger; then
 * the short text and `H 12° L 4°` at date size.
 */
@Composable
private fun WeatherRow(
    weather: WeatherNow,
    sizes: OverlayTextSizes,
    horizontalAlignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
) {
    val kind = OverlayFormat.weatherKind(weather.code, weather.isDay)
    val iconSize = with(LocalDensity.current) { (sizes.weatherNow * 1.1f).sp.toDp() }
    val condition = kind.text?.let { stringResource(it) }
    Column(modifier.padding(top = 4.dp), horizontalAlignment = horizontalAlignment) {
        Row(Modifier.testTag(OverlayTags.WEATHER_NOW), verticalAlignment = Alignment.CenterVertically) {
            ShadowIcon(kind.icon, iconSize, Modifier.testTag(OverlayTags.WEATHER_ICON))
            Spacer(Modifier.width(8.dp))
            ShadowText(
                text = OverlayFormat.currentTemp(weather.temp, weather.unit),
                fontSize = sizes.weatherNow.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = ClockFont,
                fontFeatureSettings = TABULAR,
                maxLines = 1,
            )
        }
        ShadowText(
            text = OverlayFormat.weatherDetail(condition, weather.high, weather.low),
            fontSize = sizes.date.sp,
            modifier = Modifier.testTag(OverlayTags.WEATHER_DETAIL),
            fontWeight = FontWeight.SemiBold,
            fontFamily = ClockFont,
            maxLines = 1,
        )
    }
}

/**
 * One info line: a small icon centred on the first line, then the text. The icon stays at
 * the start of the line in every corner.
 */
@Composable
private fun IconLine(
    @DrawableRes icon: Int,
    iconTag: String,
    text: String,
    sizeSp: Float,
    align: TextAlign,
    maxLines: Int,
    fontWeight: FontWeight = FontWeight.Normal,
) {
    val density = LocalDensity.current
    val lineHeight = with(density) { (sizeSp * 1.2f).sp.toDp() }
    val iconSize = with(density) { (sizeSp * LINE_ICON_SCALE).sp.toDp() }
    val gap = with(density) { (sizeSp * LINE_ICON_GAP).sp.toDp() }
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
            ShadowIcon(icon, iconSize, Modifier.testTag(iconTag))
        }
        Spacer(Modifier.width(gap))
        ShadowText(
            text = text,
            fontSize = sizeSp.sp,
            modifier = Modifier.weight(1f, fill = false),
            fontWeight = fontWeight,
            textAlign = align,
            maxLines = maxLines,
        )
    }
}

/**
 * Memory label, date taken, place, people, description (OVL-3, SRC-13). Fades in when its
 * lines appear (the detail arrives after the photo).
 */
@Composable
private fun InfoBlock(
    lines: InfoLines,
    settings: Settings.Overlays,
    sizes: OverlayTextSizes,
    backdrop: Backdrop,
    maxWidth: Dp,
    hideLongDescription: Boolean,
) {
    val corner = settings.infoCorner
    val align = corner.textAlign()
    AnimatedVisibility(
        visible = !lines.isEmpty,
        enter = fadeIn(tween(durationMillis = 600)),
        exit = ExitTransition.None,
    ) {
        OverlayPanel(
            style = settings.style,
            backdrop = backdrop,
            textColor = settings.textColor,
            horizontalAlignment = corner.horizontal(),
            modifier = Modifier.widthIn(max = maxWidth).testTag(OverlayTags.INFO_BLOCK),
        ) {
            lines.memoryYears?.let { years ->
                IconLine(
                    icon = R.drawable.overlays_ic_memory,
                    iconTag = OverlayTags.ICON_MEMORY,
                    text = pluralStringResource(R.plurals.overlays_years_ago, years, years),
                    sizeSp = sizes.info * 0.8f,
                    align = align,
                    maxLines = 1,
                    fontWeight = FontWeight.Medium,
                )
            }
            lines.date?.let {
                IconLine(R.drawable.overlays_ic_date, OverlayTags.ICON_DATE, it, sizes.info, align, maxLines = 1)
            }
            lines.place?.let {
                IconLine(R.drawable.overlays_ic_place, OverlayTags.ICON_PLACE, it, sizes.info, align, maxLines = 2)
            }
            lines.people?.let {
                IconLine(R.drawable.overlays_ic_people, OverlayTags.ICON_PEOPLE, it, sizes.info, align, maxLines = 2)
            }
            lines.description?.let {
                Description(it, sizes.info, align, hideIfLong = hideLongDescription)
            }
        }
    }
}

/**
 * One-line description, ellipsized at the block's width. With [hideIfLong] (split view) it
 * is hidden instead when it would need more than one line.
 */
@Composable
private fun Description(text: String, sizeSp: Float, align: TextAlign, hideIfLong: Boolean) {
    val line: @Composable () -> Unit = {
        IconLine(R.drawable.overlays_ic_description, OverlayTags.ICON_DESCRIPTION, text, sizeSp, align, maxLines = 1)
    }
    if (!hideIfLong) {
        line()
        return
    }
    val measurer = rememberTextMeasurer()
    val iconPx = with(LocalDensity.current) { (sizeSp * (LINE_ICON_SCALE + LINE_ICON_GAP)).sp.roundToPx() }
    BoxWithConstraints {
        val maxWidthPx = constraints.maxWidth
        val fits = remember(text, sizeSp, maxWidthPx, iconPx) {
            maxWidthPx == Constraints.Infinity || measurer.measure(
                text = text,
                style = TextStyle(fontSize = sizeSp.sp),
                constraints = Constraints(maxWidth = (maxWidthPx - iconPx).coerceAtLeast(1)),
            ).lineCount <= 1
        }
        if (fits) line()
    }
}
