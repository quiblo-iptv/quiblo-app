/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.quiblo.designsystem

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The bars a picture leaves on a screen, in any unit as long as it is one.
 *
 * @property isStacked above and below the picture, as around a film, rather than beside it, as around a 4:3 channel.
 * @property bar how wide each of the two is.
 * @property picture how far the picture goes between them.
 */
@Immutable
data class PictureBars(val isStacked: Boolean, val bar: Float, val picture: Float, val screenHeight: Float) {

    companion object {
        /** From what `videoScale` answers. Null when the picture leaves no bars worth lighting. */
        fun around(scale: Pair<Float, Float>, screenWidth: Float, screenHeight: Float): PictureBars? {
            val (x, y) = scale
            val isStacked = y < x
            val share = if (isStacked) y else x
            if ((1f - share) / 2 <= THINNEST || screenWidth <= 0f || screenHeight <= 0f) return null
            val across = if (isStacked) screenHeight else screenWidth
            return PictureBars(isStacked, across * (1f - share) / 2, across * share, screenHeight)
        }
    }
}

/**
 * The light a film throws on the bars around it: each colour goes on from where the picture ends (`BUG-148`).
 *
 * **Until `BUG-148` this was two colours in two corners.** The strongest and the quietest of the frame, one top left
 * and one bottom right, wherever in the picture they had come from — so a red lamp on the right lit the left of the
 * room. Light is about where it comes from before it is about its colour, and eyes know it.
 *
 * So each bar is the picture mirrored at its edge: where the two meet they are the same colour. From there it spreads
 * and dims as light does. `picture-light.tsx` is the same for the other platforms, number for number.
 *
 * It belongs behind the surface, and the surface has to be no larger than the picture.
 *
 * **What it costs.** The display hardware makes a small copy of the frame [LOOK_MILLIS] apart, a background thread
 * works two strips of a thousand pixels out of it, and the graphics chip stretches and fades them.
 *
 * @param bars null for no light, which is also never looking at the picture.
 */
@Composable
fun PictureLight(surface: SurfaceView?, bars: PictureBars?, modifier: Modifier = Modifier) {
    if (surface == null || bars == null) return

    var before by remember(surface, bars) { mutableStateOf<LightStrips?>(null) }
    var now by remember(surface, bars) { mutableStateOf<LightStrips?>(null) }
    val fade = remember(surface, bars) { Animatable(0f) }

    LaunchedEffect(surface, bars) {
        var seen: IntArray? = null
        while (isActive) {
            // No answer is a surface that is going, or a picture nobody may copy. The light stays as it is.
            copyOf(surface)?.let { copy ->
                val earlier = seen
                val settled = withContext(Dispatchers.Default) { settle(earlier, shrink(copy)) }
                val next = withContext(Dispatchers.Default) { LightStrips.of(settled, bars) }
                seen = settled
                fade.snapTo(0f)
                before = now
                now = next
            }
            // Side by side, because with animations off in the system's settings the fade takes no time at all.
            coroutineScope {
                launch { fade.animateTo(1f, tween(LOOK_MILLIS, easing = LinearEasing)) }
                delay(LOOK_MILLIS.toLong())
            }
        }
    }

    Canvas(modifier) {
        before?.let { drawStrips(it, bars, alpha = 1f) }
        now?.let { drawStrips(it, bars, alpha = fade.value) }
    }
}

/** The two bars as they are painted, small: left or top first. */
internal class LightStrips(val first: ImageBitmap, val last: ImageBitmap) {

    companion object {
        fun of(seen: IntArray, bars: PictureBars) = LightStrips(
            first = image(lightStrip(seen, bars, isFirst = true), bars),
            last = image(lightStrip(seen, bars, isFirst = false), bars),
        )

        private fun image(pixels: IntArray, bars: PictureBars): ImageBitmap {
            val width = if (bars.isStacked) STRIP_ALONG else STRIP_ACROSS
            val height = if (bars.isStacked) STRIP_ACROSS else STRIP_ALONG
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
}

internal fun DrawScope.drawStrips(strips: LightStrips, bars: PictureBars, alpha: Float) {
    val across = if (bars.isStacked) size.height else size.width
    val along = (if (bars.isStacked) size.width else size.height).toInt()
    // A pixel under the picture, so that no rounding leaves a dark line where the two meet.
    val wide = ceil(across * bars.bar / (2 * bars.bar + bars.picture)).toInt() + 1
    val length = if (bars.isStacked) IntSize(along, wide) else IntSize(wide, along)
    val far = across.toInt() - wide
    drawImage(strips.first, dstOffset = IntOffset.Zero, dstSize = length, alpha = alpha)
    drawImage(
        image = strips.last,
        dstOffset = if (bars.isStacked) IntOffset(0, far) else IntOffset(far, 0),
        dstSize = length,
        alpha = alpha,
    )
}

/**
 * One bar's pixels, in the order a bitmap has them, from the [SEEN_WIDTH] by [SEEN_HEIGHT] that are left of a frame.
 *
 * Every pixel is the mean of nine places along the edge, which lie further apart the further the pixel is from it.
 * That is what makes it light: sharp enough at the picture to say what it belongs to, and nothing in particular at the
 * end of the screen.
 */
internal fun lightStrip(seen: IntArray, bars: PictureBars, isFirst: Boolean): IntArray {
    val deepest = min(bars.bar * MIRRORED / bars.picture, MOST_MIRRORED)
    val strip = IntArray(STRIP_ALONG * STRIP_ACROSS)

    for (step in 0 until STRIP_ACROSS) {
        val away = (step + MIDDLE) / STRIP_ACROSS
        val depth = if (isFirst) away * deepest else 1f - away * deepest
        val spread = SPREAD_AT_EDGE + SPREAD_ON_THE_WAY * away
        val brightness = brightnessAt(away * bars.bar / bars.screenHeight)
        // The first bar ends at the picture and the last one begins there.
        val across = if (isFirst) STRIP_ACROSS - 1 - step else step

        for (place in 0 until STRIP_ALONG) {
            val at = if (bars.isStacked) across * STRIP_ALONG + place else place * STRIP_ACROSS + across
            val along = (place + MIDDLE) / STRIP_ALONG
            strip[at] = spreadColour(seen, bars.isStacked, along, depth, spread, brightness)
        }
    }
    return strip
}

/** The mean of the nine rays that reach one place in a bar. */
@Suppress("LongParameterList")
private fun spreadColour(
    seen: IntArray,
    isStacked: Boolean,
    along: Float,
    depth: Float,
    spread: Float,
    brightness: Float,
): Int {
    val sum = FloatArray(CHANNELS)
    for (ray in RAYS) {
        val place = along + ray * spread
        if (isStacked) addColourAt(seen, place, depth, sum) else addColourAt(seen, depth, place, sum)
    }
    val share = brightness / RAYS.size
    return argb(sum[0] * share, sum[1] * share, sum[2] * share)
}

/** Adds the colour at a place in the frame, both from 0 to 1, between the pixels around it. */
private fun addColourAt(seen: IntArray, x: Float, y: Float, sum: FloatArray) {
    val column = (x * SEEN_WIDTH - MIDDLE).coerceIn(0f, SEEN_WIDTH - 1f)
    val row = (y * SEEN_HEIGHT - MIDDLE).coerceIn(0f, SEEN_HEIGHT - 1f)
    val left = column.toInt()
    val top = row.toInt()
    val right = min(left + 1, SEEN_WIDTH - 1)
    val bottom = min(top + 1, SEEN_HEIGHT - 1)
    val toRight = column - left
    val toBottom = row - top
    for (channel in 0 until CHANNELS) {
        val above = mix(seen.channel(left, top, channel), seen.channel(right, top, channel), toRight)
        val below = mix(seen.channel(left, bottom, channel), seen.channel(right, bottom, channel), toRight)
        sum[channel] += mix(above, below, toBottom)
    }
}

private fun mix(one: Float, other: Float, share: Float): Float = one + (other - one) * share

private fun IntArray.channel(column: Int, row: Int, channel: Int): Float =
    this[row * SEEN_WIDTH + column].channel(channel).toFloat()

private fun Int.channel(channel: Int): Int = (this shr (RED_SHIFT - channel * BYTE_BITS)) and BYTE_MASK

private fun argb(red: Float, green: Float, blue: Float): Int =
    OPAQUE or (red.toByteValue() shl RED_SHIFT) or (green.toByteValue() shl BYTE_BITS) or blue.toByteValue()

private fun Float.toByteValue(): Int = (this + MIDDLE).toInt().coerceIn(0, BYTE_MASK)

/** How bright the light is at [distance] from the picture, in heights of the screen. */
internal fun brightnessAt(distance: Float): Float {
    val left = max(0f, 1f - distance / GONE_AFTER)
    return BRIGHTEST * left * left
}

/** Half of the newest look and half of the ones before it, so that a flash in the film is not one on the wall. */
internal fun settle(before: IntArray?, newest: IntArray): IntArray {
    if (before == null) return newest
    return IntArray(newest.size) { at ->
        argb(
            (before[at].channel(0) + newest[at].channel(0)) / 2f,
            (before[at].channel(1) + newest[at].channel(1)) / 2f,
            (before[at].channel(2) + newest[at].channel(2)) / 2f,
        )
    }
}

/**
 * The means of a copy's pixels, [COPIED_TIMES] by [COPIED_TIMES] at a time.
 *
 * Copied larger than it is needed and shrunk here, because the copy is made from a few of the frame's pixels and not
 * from all of them. At its final size a single bright leaf would come and go in it, and the light with it.
 */
internal fun shrink(copy: IntArray): IntArray = IntArray(SEEN_WIDTH * SEEN_HEIGHT) { at ->
    val sum = IntArray(CHANNELS)
    for (row in 0 until COPIED_TIMES) {
        for (column in 0 until COPIED_TIMES) {
            val y = at / SEEN_WIDTH * COPIED_TIMES + row
            val x = at % SEEN_WIDTH * COPIED_TIMES + column
            val pixel = copy[y * SEEN_WIDTH * COPIED_TIMES + x]
            for (channel in 0 until CHANNELS) sum[channel] += pixel.channel(channel)
        }
    }
    val count = (COPIED_TIMES * COPIED_TIMES).toFloat()
    argb(sum[0] / count, sum[1] / count, sum[2] / count)
}

/** The frame on [view], small, or null when there is none or nobody may copy it. */
private suspend fun copyOf(view: SurfaceView): IntArray? = suspendCancellableCoroutine { continuation ->
    val width = SEEN_WIDTH * COPIED_TIMES
    val height = SEEN_HEIGHT * COPIED_TIMES
    fun answer(pixels: IntArray?) {
        if (continuation.isActive) continuation.resume(pixels)
    }
    if (!view.holder.surface.isValid || view.width <= 0 || view.height <= 0) {
        answer(null)
        return@suspendCancellableCoroutine
    }

    val copy = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    runCatching {
        PixelCopy.request(
            view,
            copy,
            { result ->
                val pixels = if (result == PixelCopy.SUCCESS) IntArray(width * height) else null
                pixels?.let { copy.getPixels(it, 0, width, 0, 0, width, height) }
                copy.recycle()
                answer(pixels)
            },
            Handler(Looper.getMainLooper()),
        )
    }.onFailure {
        copy.recycle()
        answer(null)
    }
}

/**
 * How often the picture is looked at, and how long the light takes to become the next one.
 *
 * The light is always on its way to the latest look, so it never stands still and never jumps. It was a second and two
 * and a half before `BUG-148`. That suited a tint of no particular place, but light that belongs to an edge and shows
 * what was there three seconds ago belongs to nothing.
 */
private const val LOOK_MILLIS = 400

/** What is left of a frame before it is spread: enough to say where a colour is, and too little to see a face. */
internal const val SEEN_WIDTH = 32
internal const val SEEN_HEIGHT = 18
internal const val COPIED_TIMES = 4

/** How finely a bar is painted before the screen stretches it. */
internal const val STRIP_ALONG = 96
internal const val STRIP_ACROSS = 16

/** Where a normal spread has its nine equal parts. */
private val RAYS = floatArrayOf(0f, 0.28f, -0.28f, 0.59f, -0.59f, 0.97f, -0.97f, 1.59f, -1.59f)

/** How far along the edge a colour has spread where it leaves the picture, and how much further at the screen's end. */
private const val SPREAD_AT_EDGE = 0.015f
private const val SPREAD_ON_THE_WAY = 0.05f

/**
 * How deep into the picture a bar looks, for its own width, and the most of the picture it ever sees.
 *
 * A whole mirror shows what stands further in, and then a dark tree behind a bright sky is a dark stripe in the light
 * of the sky.
 */
private const val MIRRORED = 0.45f
private const val MOST_MIRRORED = 0.2f

/** Under one, so that the picture is always the brighter of the two and its edge can still be seen. */
private const val BRIGHTEST = 0.72f

/** Where the light has run out, in heights of the screen. A distance, not a share of the bar: light knows no bars. */
private const val GONE_AFTER = 0.5f

/** A bar narrower than this share of the screen is a stream's odd number of lines and not a bar. */
private const val THINNEST = 0.01f

/** The middle of a pixel. */
private const val MIDDLE = 0.5f

private const val CHANNELS = 3
private const val RED_SHIFT = 16
private const val BYTE_BITS = 8
private const val BYTE_MASK = 0xFF
private const val OPAQUE = 0xFF shl 24
