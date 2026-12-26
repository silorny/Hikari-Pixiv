/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package moe.huiguang.pixiv.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntRect

internal enum class AvoidancePlan(val top: Boolean, val bottom: Boolean) {
    None(false, false), Top(true, false), Bottom(false, true), Both(true, true);

    companion object {
        fun of(top: Boolean, bottom: Boolean) = when {
            top && bottom -> Both
            top -> Top
            bottom -> Bottom
            else -> None
        }
    }
}

internal data class MotionFrame(val plan: AvoidancePlan, val bounds: IntRect)

private fun overlapsCapsule(image: IntRect, bar: IntRect): Boolean {
    if (!image.overlaps(bar)) return false
    // Test distance to the capsule's axis, excluding transparent corners.
    val radius = minOf(bar.width, bar.height) / 2f
    val dx = maxOf(0f, bar.left + radius - image.right, image.left - (bar.right - radius))
    val dy = maxOf(0f, bar.top + radius - image.bottom, image.top - (bar.bottom - radius))
    return dx * dx + dy * dy < radius * radius
}

// A rapid BACK can reverse OPEN without reading any return overrides. Compute
// both directions before clipping the single snapshot shared by OPEN and BACK.
internal fun motionFrame(
    image: IntRect, surfaces: List<IntRect>, headerCapsules: List<IntRect>,
    bottomCapsules: List<IntRect>, minSide: Int, isolated: Boolean = true,
): MotionFrame? {
    var top = image.top
    var bottom = image.bottom
    for (bar in surfaces) if (image.overlaps(bar)) top = maxOf(top, bar.bottom)
    for (bar in headerCapsules) if (overlapsCapsule(image, bar)) top = maxOf(top, bar.bottom)
    for (bar in bottomCapsules) if (overlapsCapsule(image, bar)) bottom = minOf(bottom, bar.top)
    val plan = AvoidancePlan.of(top > image.top, bottom < image.bottom)
    if (plan == AvoidancePlan.None) return MotionFrame(plan, image)
    if (bottom - top < minSide || image.width < minSide) {
        // A window copy here would bake the overlapping controls into the bitmap.
        return if (isolated) MotionFrame(plan, image) else null
    }
    return MotionFrame(plan, image.copy(top = top, bottom = bottom))
}

// Leave the second half of BACK for the spring. On a cold start the opening
// duration is the only clock available, and BACK tends to run slightly longer.
internal fun returnLeadInMs(openDuration: Long, estimatedBack: Long? = null): Long {
    val cold = openDuration.coerceIn(0L, 800L) * 55 / 100
    // A change of animation scale should affect the very next transition.
    return estimatedBack?.div(2)?.coerceIn(cold * 3 / 4, minOf(cold * 5 / 4, 440L)) ?: cold
}

/** A late ROM callback must never restore a bar owned by a newer transition. */
internal class MotionAvoidance {
    private var owner: Long? = null
    private var armed = AvoidancePlan.None
    private var backStarted: Long? = null
    private var estimatedBack: Long? = null
    private var overlapsLanding = false
    var plan by mutableStateOf(AvoidancePlan.None)
        private set
    var displaced by mutableStateOf(false)
        private set
    var snapGeneration by mutableIntStateOf(0)
        private set

    fun arm(key: Long, targets: AvoidancePlan) {
        owner = key.takeUnless { targets == AvoidancePlan.None }
        backStarted = null
        overlapsLanding = false
        armed = targets
        displaced = false
    }

    fun start(key: Long) {
        if (owner != key || armed == AvoidancePlan.None) return
        plan = armed
        armed = AvoidancePlan.None
        displaced = true
    }

    fun markUncroppedReturn(key: Long) {
        if (owner == key && backStarted == null) overlapsLanding = true
    }

    fun beginReturn(key: Long, now: Long, openDuration: Long?): Long? {
        if (owner != key || backStarted != null) return null
        // BACK overtook OPEN. Reverse from the current placement immediately
        // and never use this shortened transition as a timing sample.
        if (!displaced || openDuration == null || openDuration <= 0L) {
            finish(key)
            return null
        }
        backStarted = now
        val halfway = returnLeadInMs(openDuration, estimatedBack)
        // With too little exposed artwork, let the window shrink further before the bars enter.
        return if (overlapsLanding) halfway + minOf(halfway * 2 / 5, 140L) else halfway
    }

    fun recoverMissingReturn(key: Long) {
        if (backStarted == null) finish(key)
    }

    fun endReturn(key: Long, now: Long, completed: Boolean) {
        if (owner != key) return
        val elapsed = backStarted?.let { now - it }
        // Keep one smoothed duration for this Activity. Ignore interrupted
        // returns and implausibly delayed callbacks.
        if (completed && elapsed != null && elapsed in 220L..1000L) {
            estimatedBack = estimatedBack?.let { (it * 3 + elapsed + 2) / 4 } ?: elapsed
        }
        finish(key)
    }

    fun restore(key: Long) {
        if (owner != key) return
        // Keep the participants until the spring settles, including after BACK ends.
        armed = AvoidancePlan.None
        displaced = false
    }

    fun finish(key: Long) {
        if (owner != key) return
        restore(key)
        backStarted = null
        owner = null
    }

    /** Immediately snaps chrome back to rest without running the return spring. */
    fun snapReset() {
        owner = null
        armed = AvoidancePlan.None
        plan = AvoidancePlan.None
        displaced = false
        backStarted = null
        snapGeneration++
    }

    fun currentKey(): Long? = owner
}
