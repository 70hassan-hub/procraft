package io.github.artcraftandroid.procraft.canvas

import android.view.MotionEvent

/**
 * The canvas's part of a touch that began elsewhere: a finger holding the side bar's modify
 * button, then a finger or the pen landing on the canvas (□ + Touch, □ + Pen). The window's
 * events carry the held finger too, and the canvas's first pointer comes as another landing, not
 * a first one; the view holding the canvas passes on only a touch it saw begin, so none of it
 * would reach the canvas. Here each such event is cut down to the canvas's own pointers, its first
 * landing made a first one and the others' moves and lifts left out, as if it had come alone.
 */
class JoinedTouch {
    /** The canvas's pointers in the touch it joined (empty: none joined). */
    private val own = mutableSetOf<Int>()

    /** The pointers that were down elsewhere as it joined. */
    private val others = mutableSetOf<Int>()

    /** What the canvas gets of an event: [action] (its pointer index among those kept) with the pointers at [keep]. */
    class Cut(val action: Int, val keep: IntArray)

    /**
     * An event the canvas's place on the screen heard: [actionMasked] of the pointer at
     * [actionIndex], with the pointers [ids] down. [handed] says whether the view holding the
     * canvas passed on a touch still going (it goes on doing so, and nothing is joined meanwhile).
     * Null: the canvas gets nothing of it here.
     */
    fun cut(actionMasked: Int, actionIndex: Int, ids: IntArray, handed: Boolean): Cut? {
        if (actionMasked == MotionEvent.ACTION_DOWN) {
            // a touch that begins on the canvas: the view holding it passes it on
            own.clear()
            others.clear()
            return null
        }
        if (own.isEmpty() && (handed || actionMasked != MotionEvent.ACTION_POINTER_DOWN)) return null
        val id = ids.getOrNull(actionIndex)
        return when (actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (id == null) return null
                if (own.isEmpty()) {
                    others.clear()
                    ids.filterTo(others) { it != id }
                }
                own += id
                others -= id
                ownCut(ids, id, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN)
            }
            MotionEvent.ACTION_MOVE -> keep(ids).takeIf { it.isNotEmpty() }?.let { Cut(MotionEvent.ACTION_MOVE, it) }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                if (id == null || others.remove(id) || id !in own) return null
                ownCut(ids, id, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP).also { own -= id }
            }
            MotionEvent.ACTION_CANCEL -> {
                val keep = keep(ids)
                own.clear()
                others.clear()
                keep.takeIf { it.isNotEmpty() }?.let { Cut(MotionEvent.ACTION_CANCEL, it) }
            }
            else -> null
        }
    }

    /** Whether a touch the view holding the canvas passed on is still going (it saw it begin). */
    private var handing = false

    /** An event the view holding the canvas passed on: it passes on the rest of that touch too. */
    fun handed(actionMasked: Int) {
        when (actionMasked) {
            MotionEvent.ACTION_DOWN -> handing = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handing = false
        }
    }

    /** An event the canvas's place on the screen heard: its part of a touch it joined late, if any, goes to [take]. */
    fun heard(e: MotionEvent, take: (MotionEvent) -> Unit) {
        val cut = cut(e.actionMasked, e.actionIndex, IntArray(e.pointerCount) { e.getPointerId(it) }, handing) ?: return
        val part = part(e, cut.action, cut.keep)
        try {
            take(part)
        } finally {
            part.recycle()
        }
    }

    /** The touch called off (the canvas going away): nothing is joined. */
    fun forget() {
        own.clear()
        others.clear()
        handing = false
    }

    /** The indices of the canvas's own pointers among [ids]. */
    private fun keep(ids: IntArray): IntArray = ids.indices.filter { ids[it] in own }.toIntArray()

    /** Pointer [id] of the canvas's landing or lifting: [alone] if it is the only one of the canvas's, else [among] it. */
    private fun ownCut(ids: IntArray, id: Int, alone: Int, among: Int): Cut {
        val keep = keep(ids)
        if (keep.size == 1) return Cut(alone, keep)
        val at = keep.indexOfFirst { ids[it] == id }
        return Cut(among or (at shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), keep)
    }

    companion object {
        /** [e] cut down to its pointers at [keep], as [action], every batched sample kept (the caller recycles it). */
        fun part(e: MotionEvent, action: Int, keep: IntArray): MotionEvent {
            val props = Array(keep.size) { j -> MotionEvent.PointerProperties().also { e.getPointerProperties(keep[j], it) } }
            // sample h of the batch, or (-1) the latest
            fun coords(h: Int) = Array(keep.size) { j ->
                MotionEvent.PointerCoords().also { if (h < 0) e.getPointerCoords(keep[j], it) else e.getHistoricalPointerCoords(keep[j], h, it) }
            }
            val batch = e.historySize
            val first = if (batch > 0) 0 else -1
            val time = if (batch > 0) e.getHistoricalEventTime(0) else e.eventTime
            val out = MotionEvent.obtain(
                e.downTime, time, action, keep.size, props, coords(first), e.metaState, e.buttonState,
                e.xPrecision, e.yPrecision, e.deviceId, e.edgeFlags, e.source, e.flags,
            )
            for (h in 1 until batch) out.addBatch(e.getHistoricalEventTime(h), coords(h), e.metaState)
            if (batch > 0) out.addBatch(e.eventTime, coords(-1), e.metaState)
            return out
        }
    }
}
