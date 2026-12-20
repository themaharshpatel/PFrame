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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import java.time.ZonedDateTime
import java.util.Locale

/** Test tags of the overlay parts. */
object OverlayTags {
    /** The clock block (time and date). */
    const val CLOCK_BLOCK = "overlays_clock_block"

    /** The weather block, its own block on the edge opposite the clock. */
    const val WEATHER_BLOCK = "overlays_weather_block"

    /** The time text. */
    const val TIME = "overlays_time"

    /** The date under the clock. */
    const val DATE = "overlays_date"

    /** The weather content (one line or two). */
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

/** Gap between an info block stacked above the clock block. */
private val StackGap = 12.dp

/** Tabular digits, so the clock does not jiggle as digits change. */
private const val TABULAR = "tnum"

/** Icon before an info line, as a share of the line's text size. */
private const val LINE_ICON_SCALE = 0.9f

/** Gap between a line icon and its text, as a share of the text size. */
private const val LINE_ICON_GAP = 0.4f

/**
 * The parts of the window overlays and slideshow marks keep out of (phones and tablets,
 * 2026-12-20): display cutouts and the system gesture areas. The photo itself stays
 * full-bleed. On the frame (no cutout, bars hidden) these are 0.
 */
@Composable
fun slideshowSafeInsets(): WindowInsets = WindowInsets.displayCutout.union(WindowInsets.systemGestures)

/**
 * All overlays over the photo (OVL-1 to OVL-6, F06). Fills its parent, which must fill the
 * window; draw it above the photo layer.
 *
 * Sizes follow the window's text class ([LocalWindowSize], phones and tablets): Expanded (the
 * frame) has F06's sizes, Medium and Compact are smaller, and the `textSize` setting picks
 * among them as before. On a Compact portrait window (a phone held upright), and in split
 * view halves on any window smaller than Expanded, blocks on the same edge stack in one
 * column, clock above the info.
 *
 * The weather is its own block ([WeatherBlock]) on the same side as the clock but the opposite
 * edge ([weatherCorner]); it takes one line, or two when the window is portrait and the clock
 * is on top. In split view there is one weather block, in the half that holds the clock.
 *
 * @param settings overlay switches, corners, style and size.
 * @param units the weather unit setting; weather fetched in another unit is hidden.
 * @param now current time from `AppClock.ticks`, in the device time zone.
 * @param weather current weather from `WeatherRepository.now`; hidden when null or older
 *   than 2 hours (WTH-6).
 * @param details the photo, or two photos in split view, with their details.
 * @param safeInsets window insets blocks keep out of; each edge gets the larger of the
 *   block margin and the inset.
 */
@Composable
fun OverlayLayer(
    settings: Settings.Overlays,
    units: Units,
    now: ZonedDateTime,
    weather: WeatherNow?,
    details: OverlayDetails,
    modifier: Modifier = Modifier,
    safeInsets: WindowInsets = slideshowSafeInsets(),
) {
    val locale = LocalLocale.current.platformLocale
    val window = LocalWindowSize.current
    val scale = WindowScale.of(window.textClass)
    val sizes = OverlayFormat.textSizes(settings.textSize, window.textClass)
    val compactPortrait = window.isCompact && window.isPortrait
    // Split halves of a phone or small tablet are too narrow for two blocks side by side.
    val stackedHalves = compactPortrait || scale != WindowScale.Expanded
    val edges = Edges(safeInsets, scale.marginDp.dp)
    val clock = remember(settings, units, now, weather, locale) {
        clockContent(settings, now, locale)
    }
    val shownWeather = remember(settings, units, now, weather) {
        weather?.takeIf { settings.weather && OverlayFormat.isWeatherShown(it, units, now.toInstant()) }
    }
    val weatherTwoLine = window.isPortrait && settings.clockCorner.isTop
    BoxWithConstraints(modifier.fillMaxSize()) {
        when (details) {
            is OverlayDetails.Single -> CornerArea(
                settings = settings,
                sizes = sizes,
                clock = clock,
                weather = shownWeather,
                weatherTwoLine = weatherTwoLine,
                photo = details.photo,
                infoMaxWidth = when {
                    compactPortrait -> maxWidth
                    scale == WindowScale.Expanded -> maxWidth * 0.6f
                    else -> maxWidth * 0.5f
                },
                split = false,
                stacked = compactPortrait,
                modifier = Modifier.fillMaxSize(),
                padding = edges.paddingOf(left = true, right = true),
            )
            is OverlayDetails.Split -> {
                val half = maxWidth / 2
                val clockLeft = settings.clockCorner.isLeft
                Row(Modifier.fillMaxSize()) {
                    CornerArea(
                        settings = settings,
                        sizes = sizes,
                        clock = if (clockLeft) clock else null,
                        weather = if (clockLeft) shownWeather else null,
                        weatherTwoLine = weatherTwoLine,
                        photo = details.left,
                        infoMaxWidth = half * 0.45f,
                        split = true,
                        stacked = stackedHalves,
                        modifier = Modifier.width(half).fillMaxHeight(),
                        padding = edges.paddingOf(left = true, right = false),
                    )
                    CornerArea(
                        settings = settings,
                        sizes = sizes,
                        clock = if (clockLeft) null else clock,
                        weather = if (clockLeft) null else shownWeather,
                        weatherTwoLine = weatherTwoLine,
                        photo = details.right,
                        infoMaxWidth = half * 0.45f,
                        split = true,
                        stacked = stackedHalves,
                        modifier = Modifier.width(half).fillMaxHeight(),
                        padding = edges.paddingOf(left = false, right = true),
                    )
                }
            }
        }
    }
}

/** Block margin [margin] from every edge, or the [insets] where they are larger. */
private class Edges(private val insets: WindowInsets, private val margin: Dp) {

    /**
     * Padding of an area: top and bottom always touch the window edges; [left] and [right]
     * say whether its sides do (a split half touches only one).
     */
    fun paddingOf(left: Boolean, right: Boolean): PaddingSpec {
        var sides = WindowInsetsSides.Vertical
        if (left) sides += WindowInsetsSides.Left
        if (right) sides += WindowInsetsSides.Right
        val beyondMargin = insets.only(sides).exclude(WindowInsets(margin, margin, margin, margin))
        return PaddingSpec(beyondMargin, margin)
    }
}

/** Insets beyond the margin, then the margin: the larger of the two on each edge. */
private class PaddingSpec(val beyondMargin: WindowInsets, val margin: Dp)

private fun Modifier.edgePadding(spec: PaddingSpec): Modifier =
    windowInsetsPadding(spec.beyondMargin).padding(spec.margin)

/** What the clock block shows; null items are hidden. */
private data class ClockContent(val time: ClockText?, val date: String?) {
    val isEmpty: Boolean get() = time == null && date == null
}

private fun clockContent(settings: Settings.Overlays, now: ZonedDateTime, locale: Locale): ClockContent = ClockContent(
    time = if (settings.clock) OverlayFormat.time(now, settings.use24h, locale) else null,
    date = if (settings.clock) OverlayFormat.date(now, settings.datePattern, locale) else null,
)

/**
 * Where the weather block goes: the clock's side, the opposite vertical edge. Based on the
 * clock corner even when the clock itself is off.
 */
internal fun weatherCorner(clockCorner: Corner): Corner = when (clockCorner) {
    Corner.BottomLeft -> Corner.TopLeft
    Corner.BottomRight -> Corner.TopRight
    Corner.TopLeft -> Corner.BottomLeft
    Corner.TopRight -> Corner.BottomRight
}

private val Corner.isLeft: Boolean get() = this == Corner.TopLeft || this == Corner.BottomLeft

private val Corner.isTop: Boolean get() = this == Corner.TopLeft || this == Corner.TopRight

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
 * `infoCorner` and, when given, the clock block at `clockCorner` and the weather block at
 * [weatherCorner] of the clock corner. When info and clock share a corner the info block
 * stacks above the clock block. Info and weather on the same edge (top or bottom) share one
 * column, the weather at the screen edge and the info inward, each on its corner's side. With
 * [stacked] (Compact portrait) the clock and info on the same edge share a column too.
 *
 * @param padding the edge padding inside the area ([Edges]); the backdrop is measured on
 *   the whole area, as before.
 */
@Composable
private fun CornerArea(
    settings: Settings.Overlays,
    sizes: OverlayTextSizes,
    clock: ClockContent?,
    weather: WeatherNow?,
    weatherTwoLine: Boolean,
    photo: OverlayPhoto,
    infoMaxWidth: Dp,
    split: Boolean,
    stacked: Boolean,
    modifier: Modifier,
    padding: PaddingSpec,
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
        val wCorner = weatherCorner(settings.clockCorner)
        val weatherBlock: @Composable () -> Unit = {
            if (weather != null) WeatherBlock(weather, wCorner, settings, sizes, backdrop, weatherTwoLine)
        }
        // Weather and info on the same edge share one column (each on its corner's side): side
        // by side the wide info block and the weather line would collide.
        val weatherWithInfo = weather != null && !lines.isEmpty && wCorner.isTop == settings.infoCorner.isTop
        Box(Modifier.fillMaxSize().edgePadding(padding)) {
            when {
                weatherWithInfo -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(if (wCorner.isTop) Alignment.TopStart else Alignment.BottomStart),
                    ) {
                        val weatherSlot: @Composable () -> Unit = {
                            Box(Modifier.align(wCorner.horizontal())) { weatherBlock() }
                        }
                        val infoSlot: @Composable () -> Unit = {
                            Box(Modifier.align(settings.infoCorner.horizontal())) { info() }
                        }
                        if (wCorner.isTop) weatherSlot() else infoSlot()
                        Spacer(Modifier.height(StackGap))
                        if (wCorner.isTop) infoSlot() else weatherSlot()
                    }
                    if (showClock) Box(Modifier.align(settings.clockCorner.alignment())) { clockBlock() }
                }
                stacked && showClock && settings.clockCorner.isTop == settings.infoCorner.isTop -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(if (settings.clockCorner.isTop) Alignment.TopStart else Alignment.BottomStart),
                ) {
                    Box(Modifier.align(settings.clockCorner.horizontal())) { clockBlock() }
                    if (!lines.isEmpty) Spacer(Modifier.height(StackGap))
                    Box(Modifier.align(settings.infoCorner.horizontal())) { info() }
                }
                !stacked && showClock && settings.clockCorner == settings.infoCorner -> {
                    // The weather sits on the opposite edge, so it never shares this column.
                    val corner = settings.clockCorner
                    Column(
                        modifier = Modifier.align(corner.alignment()),
                        horizontalAlignment = corner.horizontal(),
                    ) {
                        info()
                        if (!lines.isEmpty) Spacer(Modifier.height(StackGap))
                        clockBlock()
                    }
                }
                else -> {
                    Box(Modifier.align(settings.infoCorner.alignment())) { info() }
                    if (showClock) {
                        Box(Modifier.align(settings.clockCorner.alignment())) { clockBlock() }
                    }
                }
            }
            if (weather != null && !weatherWithInfo) Box(Modifier.align(wCorner.alignment())) { weatherBlock() }
        }
    }
}

/** Time and date under it (OVL-1). The weather is its own block, [WeatherBlock]. */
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
    }
}

/**
 * The weather in its own panel at [corner] (OVL-2): one line, or two ([twoLine]) in a portrait
 * window with the clock on top. Text aligns to the corner's side.
 */
@Composable
private fun WeatherBlock(
    weather: WeatherNow,
    corner: Corner,
    settings: Settings.Overlays,
    sizes: OverlayTextSizes,
    backdrop: Backdrop,
    twoLine: Boolean,
) {
    OverlayPanel(
        style = settings.style,
        backdrop = backdrop,
        textColor = settings.textColor,
        horizontalAlignment = corner.horizontal(),
        modifier = Modifier.testTag(OverlayTags.WEATHER_BLOCK),
    ) {
        if (twoLine) {
            WeatherRow(weather, sizes, corner.horizontal(), Modifier.testTag(OverlayTags.WEATHER_ROW))
        } else {
            WeatherLine(weather, sizes, Modifier.testTag(OverlayTags.WEATHER_ROW))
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
    Column(modifier, horizontalAlignment = horizontalAlignment) {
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
 * Weather on one line for narrow windows (phones held upright): icon, current temperature,
 * then the short text and today's range at date size, ellipsized if it does not fit.
 */
@Composable
private fun WeatherLine(weather: WeatherNow, sizes: OverlayTextSizes, modifier: Modifier = Modifier) {
    val kind = OverlayFormat.weatherKind(weather.code, weather.isDay)
    val iconSize = with(LocalDensity.current) { (sizes.weatherNow * 1.1f).sp.toDp() }
    val condition = kind.text?.let { stringResource(it) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.testTag(OverlayTags.WEATHER_NOW), verticalAlignment = Alignment.CenterVertically) {
            ShadowIcon(kind.icon, iconSize, Modifier.testTag(OverlayTags.WEATHER_ICON))
            Spacer(Modifier.width(6.dp))
            ShadowText(
                text = OverlayFormat.currentTemp(weather.temp, weather.unit),
                fontSize = sizes.weatherNow.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = ClockFont,
                fontFeatureSettings = TABULAR,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(10.dp))
        ShadowText(
            text = OverlayFormat.weatherDetail(condition, weather.high, weather.low),
            fontSize = sizes.date.sp,
            modifier = Modifier.weight(1f, fill = false).testTag(OverlayTags.WEATHER_DETAIL),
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
