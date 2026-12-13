package com.nova3d.mobile

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshWorkbenchPickingTest {
    private val square = listOf(
        Offset(0f, 0f), Offset(10f, 0f), Offset(10f, 10f), Offset(0f, 10f)
    )

    @Test
    fun projectedPolygonHitTestFindsInteriorPoint() {
        assertTrue(isPointInsidePolygon(Offset(5f, 5f), square))
    }

    @Test
    fun projectedPolygonHitTestIncludesBoundary() {
        assertTrue(isPointInsidePolygon(Offset(0f, 5f), square))
        assertTrue(isPointInsidePolygon(Offset(5f, 0f), square))
    }

    @Test
    fun projectedPolygonHitTestRejectsExteriorAndDegeneratePolygons() {
        assertFalse(isPointInsidePolygon(Offset(12f, 5f), square))
        assertFalse(isPointInsidePolygon(Offset(1f, 1f), square.take(2)))
    }
}
