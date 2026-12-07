package io.github.sophanitkeo.editingapp.core.render

import io.github.sophanitkeo.editingapp.core.model.Transform
import kotlin.test.Test
import kotlin.test.assertEquals

class OverlayPlacementTest {
    private val portrait = 9f / 16f

    @Test
    fun `an overlay hanging off an edge moves inside with a margin`() {
        // Half the canvas wide, centered on the left edge.
        val moved = OverlayPlacement.keepInside(Transform(centerX = 0f, centerY = 0.5f), 0.5f, 0.1f, aspect = 1f)
        assertEquals(0.29f, moved.centerX, 1e-5f)
        assertEquals(0.5f, moved.centerY, 1e-5f)
        val bottomRight = OverlayPlacement.keepInside(Transform(centerX = 1f, centerY = 1f), 0.2f, 0.2f, aspect = 1f)
        assertEquals(0.86f, bottomRight.centerX, 1e-5f)
        assertEquals(0.86f, bottomRight.centerY, 1e-5f)
    }

    @Test
    fun `an overlay already inside stays put`() {
        val t = Transform(centerX = 0.4f, centerY = 0.3f)
        assertEquals(t, OverlayPlacement.keepInside(t, 0.2f, 0.1f, aspect = portrait))
    }

    @Test
    fun `the margin is the same on every side of a tall canvas`() {
        // 0.04 of the short edge (the width): 0.04 of the width, and 0.0225 of the height.
        val moved = OverlayPlacement.keepInside(Transform(centerX = 0f, centerY = 0f), 0.2f, 0.1f, aspect = portrait)
        assertEquals(0.14f, moved.centerX, 1e-5f)
        assertEquals(0.0725f, moved.centerY, 1e-5f)
    }

    @Test
    fun `scale and a quarter turn count`() {
        // On a square canvas, 0.4 wide and 0.1 tall, doubled, then turned: 0.2 wide and 0.8 tall.
        val t = Transform(centerX = 0.5f, centerY = 0f, scale = 2f, rotationDegrees = 90f)
        val moved = OverlayPlacement.keepInside(t, 0.4f, 0.1f, aspect = 1f)
        assertEquals(0.5f, moved.centerX, 1e-5f)
        assertEquals(0.44f, moved.centerY, 1e-4f)
    }

    @Test
    fun `an overlay too big to fit is centered`() {
        val moved = OverlayPlacement.keepInside(Transform(centerX = 0.1f, centerY = 0.2f), 1.2f, 0.1f, aspect = 1f)
        assertEquals(0.5f, moved.centerX, 1e-5f)
        assertEquals(0.2f, moved.centerY, 1e-5f)
    }

    @Test
    fun `clamping keeps the center on the canvas and the scale within limits`() {
        val clamped = OverlayPlacement.clamp(Transform(centerX = -0.5f, centerY = 1.5f, scale = 20f, rotationDegrees = 270f))
        assertEquals(Transform(centerX = 0f, centerY = 1f, scale = OverlayPlacement.MAX_SCALE, rotationDegrees = -90f), clamped)
        assertEquals(OverlayPlacement.MIN_SCALE, OverlayPlacement.clamp(Transform(scale = 0f)).scale)
    }

    @Test
    fun `turns snap to quarter turns when close`() {
        assertEquals(0f, OverlayPlacement.snapRotation(3f))
        assertEquals(0f, OverlayPlacement.snapRotation(-3.5f))
        assertEquals(90f, OverlayPlacement.snapRotation(87f))
        assertEquals(180f, OverlayPlacement.snapRotation(-178f))
        assertEquals(-90f, OverlayPlacement.snapRotation(268f))
        assertEquals(12f, OverlayPlacement.snapRotation(12f))
    }

    @Test
    fun `the middle snaps within the tolerance`() {
        assertEquals(0.5f, OverlayPlacement.snapToMiddle(0.51f, 0.02f))
        assertEquals(0.53f, OverlayPlacement.snapToMiddle(0.53f, 0.02f))
    }

    @Test
    fun `degrees are normalized`() {
        assertEquals(180f, OverlayPlacement.normalizeDegrees(-180f))
        assertEquals(-170f, OverlayPlacement.normalizeDegrees(190f))
        assertEquals(10f, OverlayPlacement.normalizeDegrees(730f))
    }
}
