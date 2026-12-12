package mextensionserver.androidcompat

import android.graphics.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * android.graphics.Rect is an overlay class: the desktop sidecar does not ship the real
 * android.jar, so every method an extension calls has to exist here. A missing one is not a
 * compile error - extension dex is compiled against the real SDK and resolved at runtime, so the
 * gap surfaces as NoSuchMethodError on the sidecar only (the Gigaviewer `#scramble`
 * unscrambler hit this on Rect.set). These assertions follow AOSP semantics.
 */
class RectTest {
    @Test
    fun setAndSetFromRect() {
        val rect = Rect()
        rect.set(1, 2, 3, 4)
        assertEquals(listOf(1, 2, 3, 4), rect.toList())

        rect.set(Rect(5, 6, 7, 8))
        assertEquals(listOf(5, 6, 7, 8), rect.toList())
    }

    @Test
    fun copyConstructorCopiesTheArgument() {
        assertEquals(listOf(1, 2, 3, 4), Rect(Rect(1, 2, 3, 4)).toList())
        assertEquals(listOf(0, 0, 0, 0), Rect(null as Rect?).toList())
    }

    @Test
    fun emptyAndSize() {
        val rect = Rect()
        assertTrue(rect.isEmpty())
        rect.set(10, 20, 30, 60)
        assertFalse(rect.isEmpty())
        assertEquals(20, rect.width())
        assertEquals(40, rect.height())
        assertEquals(20, rect.getWidth())
        assertEquals(40, rect.getHeight())
        assertEquals(20, rect.centerX())
        assertEquals(40, rect.centerY())
        assertEquals(20.0f, rect.exactCenterX())
        assertEquals(40.0f, rect.exactCenterY())

        rect.setEmpty()
        assertTrue(rect.isEmpty())
    }

    @Test
    fun sortSwapsInvertedBounds() {
        assertEquals(listOf(1, 2, 10, 20), Rect(10, 20, 1, 2).also { it.sort() }.toList())
    }

    @Test
    fun offsetAndInset() {
        assertEquals(listOf(11, 22, 13, 24), Rect(1, 2, 3, 4).also { it.offset(10, 20) }.toList())
        assertEquals(listOf(100, 200, 102, 202), Rect(1, 2, 3, 4).also { it.offsetTo(100, 200) }.toList())
        assertEquals(listOf(-4, -4, 8, 10), Rect(1, 2, 3, 4).also { it.inset(-5, -6) }.toList())
        assertEquals(listOf(5, 7, -1, -1), Rect(1, 2, 3, 4).also { it.inset(4, 5) }.toList())
    }

    @Test
    fun containsPointAndRect() {
        val rect = Rect(0, 0, 10, 10)
        assertTrue(rect.contains(0, 0))
        assertTrue(rect.contains(9, 9))
        assertFalse(rect.contains(10, 10))
        assertTrue(rect.contains(Rect(1, 1, 9, 9)))
        assertFalse(rect.contains(Rect(1, 1, 11, 11)))
        assertTrue(rect.contains(0, 0, 10, 10))
    }

    @Test
    fun intersectMutatesOnlyWhenOverlapping() {
        val rect = Rect(0, 0, 10, 10)
        assertTrue(rect.intersect(5, 5, 20, 20))
        assertEquals(listOf(5, 5, 10, 10), rect.toList())

        val untouched = Rect(0, 0, 10, 10)
        assertFalse(untouched.intersect(50, 50, 60, 60))
        assertEquals(listOf(0, 0, 10, 10), untouched.toList())
    }

    @Test
    fun intersectsAndSetIntersect() {
        val a = Rect(0, 0, 10, 10)
        assertTrue(a.intersects(Rect(9, 9, 20, 20)))
        assertFalse(a.intersects(Rect(10, 10, 20, 20)))
        assertTrue(a.intersects(9, 9, 20, 20))

        val into = Rect()
        assertTrue(into.setIntersect(a, Rect(5, 5, 20, 20)))
        assertEquals(listOf(5, 5, 10, 10), into.toList())
        assertFalse(into.setIntersect(a, Rect(50, 50, 60, 60)))
    }

    @Test
    fun unionExpandsOrAdopts() {
        val rect = Rect(1, 2, 3, 4).also { it.union(0, 0, 5, 10) }
        assertEquals(listOf(0, 0, 5, 10), rect.toList())

        val empty = Rect().also { it.union(7, 8, 9, 10) }
        assertEquals(listOf(7, 8, 9, 10), empty.toList())

        val point = Rect(1, 1, 3, 3).also { it.union(10, 20) }
        assertEquals(listOf(1, 1, 10, 20), point.toList())
    }

    @Test
    fun valueEquality() {
        assertEquals(Rect(1, 2, 3, 4), Rect(1, 2, 3, 4))
        assertEquals(Rect(1, 2, 3, 4).hashCode(), Rect(1, 2, 3, 4).hashCode())
        assertNotEquals(Rect(1, 2, 3, 4), Rect(1, 2, 3, 5))
        assertEquals("Rect(1, 2 - 3, 4)", Rect(1, 2, 3, 4).toString())
    }

    private fun Rect.toList(): List<Int> = listOf(left, top, right, bottom)
}
