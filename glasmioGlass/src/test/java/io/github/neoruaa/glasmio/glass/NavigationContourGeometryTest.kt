package io.github.neoruaa.glasmio.glass

import org.junit.Assert.*
import org.junit.Test

class NavigationContourGeometryTest {
    @Test fun snapshotsAndComparesExactGeometry() {
        val values = FloatArray(14) { it.toFloat() }
        val first = NavigationContourGeometry(values)
        val same = NavigationContourGeometry(values.copyOf())
        assertEquals(first, same)
        assertEquals(first.hashCode(), same.hashCode())
        values[3] = Math.nextUp(values[3])
        assertNotEquals(first, NavigationContourGeometry(values))
        assertEquals(3f, first.values[3], 0f)
        assertEquals(first, same)
    }
    @Test fun signedZeroIsNotMerged() {
        val a = FloatArray(14)
        val b = a.copyOf().also { it[0] = -0f }
        assertNotEquals(NavigationContourGeometry(a), NavigationContourGeometry(b))
    }
}
