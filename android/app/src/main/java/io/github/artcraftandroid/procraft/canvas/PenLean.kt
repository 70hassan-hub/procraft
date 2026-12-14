package io.github.artcraftandroid.procraft.canvas

import android.view.MotionEvent
import io.github.artcraftandroid.procraft.core.PenSample
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How far a pen really leans from upright, radians, from the [tilt] and [orientation] axes of its
 * samples. Android works its tilt axis out as acos(cos x cos y) of the pen's tilts along the panel,
 * and that reads a pen leaning across both of them past where it is: 3 degrees at 45, 5 at 55, the
 * more the nearer the diagonal, where a hand holds a pen. The brushes' tilt goes by the true lean.
 * Android's orientation is atan2(-sin x, sin y), so the two give x and y back, whichever way the
 * display is turned (a quarter turn only swaps them). A pen that gives no tilt stays upright, one
 * that gives a tilt not a number or past flat too (a direction not a number is taken for none), so
 * the lean is always 0 to a quarter turn.
 */
internal fun penLean(tilt: Float, orientation: Float): Float {
    if (!(tilt > 0f) || tilt > HALF_PI) return 0f
    val lean = leanOf(tilt, if (orientation.isFinite()) orientation else 0f)
    return if (lean.isFinite()) lean.coerceIn(0f, HALF_PI) else 0f
}

private const val HALF_PI = (Math.PI / 2).toFloat()

/**
 * A pen sample from what a [MotionEvent] says of it, made plain: a pressure past 0..1 held to it
 * (some pens report past 1), one not a number taken for a full press as for a pen that gives none;
 * the lean as [penLean]; a direction not a number taken for none.
 */
internal fun penSample(x: Float, y: Float, pressure: Float, tilt: Float, orientation: Float, ms: Double): PenSample {
    val turn = if (orientation.isFinite()) orientation else 0f
    return PenSample(x, y, plainPressure(pressure), penLean(tilt, turn), turn, ms)
}

internal fun plainPressure(pressure: Float): Float = if (pressure.isNaN()) 0f else pressure.coerceIn(0f, 1f)

/** Pointer [i]'s samples in [e], oldest first, each made plain ([penSample]). */
internal fun penSamples(e: MotionEvent, i: Int): List<PenSample> {
    val out = ArrayList<PenSample>(e.historySize + 1)
    for (h in 0 until e.historySize) {
        out += penSample(
            e.getHistoricalX(i, h),
            e.getHistoricalY(i, h),
            e.getHistoricalPressure(i, h),
            e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h),
            e.getHistoricalOrientation(i, h),
            e.getHistoricalEventTime(h).toDouble(),
        )
    }
    out += penSample(e.getX(i), e.getY(i), e.getPressure(i), e.getAxisValue(MotionEvent.AXIS_TILT, i), e.getOrientation(i), e.eventTime.toDouble())
    return out
}

private fun leanOf(tilt: Float, orientation: Float): Float {
    val sinTilt = sin(tilt)
    val sinTwice = sin(2f * orientation)
    // sin^2 x + sin^2 y, from cos^2 tilt = (1 - sin^2 x)(1 - sin^2 y) and how the direction parts them
    val spread = sinTilt * sinTilt
    val both = 2f * spread / (1f + sqrt((1f - sinTwice * sinTwice * spread).coerceAtLeast(0f)))
    val squareX = both * sin(orientation) * sin(orientation)
    val squareY = both * cos(orientation) * cos(orientation)
    if (squareX >= 1f || squareY >= 1f) return tilt
    return atan(sqrt(squareX / (1f - squareX) + squareY / (1f - squareY)))
}

/** Whether the device [e] came from says how a pen leans: it has a tilt axis. */
internal fun tiltKnown(e: MotionEvent): Boolean = e.device?.getMotionRange(MotionEvent.AXIS_TILT) != null
