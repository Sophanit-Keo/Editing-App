package io.github.sophanitkeo.editingapp.core.timeline

import io.github.sophanitkeo.editingapp.core.SEC
import io.github.sophanitkeo.editingapp.core.project
import io.github.sophanitkeo.editingapp.core.video
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HistoryTest {

    @Test
    fun `undo and redo walk through the pushed states`() {
        var history = History.of(1)
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)

        history = history.push(2).push(3)
        assertEquals(3, history.present)
        assertEquals(listOf(1, 2), history.past)

        history = history.undo()
        assertEquals(2, history.present)
        assertTrue(history.canRedo)
        history = history.undo()
        assertEquals(1, history.present)
        assertFalse(history.canUndo)
        assertSame(history, history.undo())

        history = history.redo().redo()
        assertEquals(3, history.present)
        assertFalse(history.canRedo)
        assertSame(history, history.redo())
    }

    @Test
    fun `a new step clears redo`() {
        val history = History.of("a").push("b").undo().push("c")
        assertEquals("c", history.present)
        assertEquals(listOf("a"), history.past)
        assertFalse(history.canRedo)
    }

    @Test
    fun `pushing the current state does nothing`() {
        val history = History.of(1).push(2)
        assertSame(history, history.push(2))
    }

    @Test
    fun `mapping changes every state without adding a step`() {
        val history = History.of(1).push(2).push(3).undo().map { it * 10 }
        assertEquals(listOf(10), history.past)
        assertEquals(20, history.present)
        assertEquals(listOf(30), history.future)
        assertEquals(10, history.undo().present)
        assertEquals(30, history.redo().present)
    }

    @Test
    fun `replacing the present keeps past and future`() {
        val history = History.of(1).push(2).push(3).undo().replacePresent(5)
        assertEquals(5, history.present)
        assertEquals(listOf(1), history.past)
        assertEquals(listOf(3), history.future)
    }

    @Test
    fun `the oldest steps are dropped beyond the capacity`() {
        var history = History.of(0, capacity = 3)
        for (i in 1..5) history = history.push(i)
        assertEquals(listOf(2, 3, 4), history.past)
        assertEquals(5, history.present)
        assertFailsWith<IllegalArgumentException> { History.of(0, capacity = 0) }
    }

    @Test
    fun `undoing an edit restores the project`() {
        val original = project(video("a", 10))
        val history = History.of(original).push(VideoEdits.splitAt(original, 5 * SEC, "a2"))
        assertEquals(2, history.present.clips.size)
        assertEquals(original, history.undo().present)
    }
}
