package io.github.sophanitkeo.editingapp.core.timeline

/**
 * Undo/redo history as an immutable value: the [present] state plus the states before and after it.
 *
 * Use [push] for a new undoable step and [replacePresent] for changes that shouldn't create one
 * (for example every frame of a slider drag, after one [push] when the drag starts).
 */
data class History<T>(
    val past: List<T>,
    val present: T,
    val future: List<T>,
    val capacity: Int = DEFAULT_CAPACITY,
) {
    init {
        require(capacity > 0) { "capacity must be > 0 but was $capacity" }
    }

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Makes [state] the present and clears redo. Pushing the current state is a no-op. */
    fun push(state: T): History<T> {
        if (state == present) return this
        return copy(past = (past + present).takeLast(capacity), present = state, future = emptyList())
    }

    fun replacePresent(state: T): History<T> = copy(present = state)

    /**
     * Applies [transform] to every state, past and future included, without adding a step. For settings that
     * aren't edits, such as how a project exports: undo shouldn't take them back.
     */
    fun map(transform: (T) -> T): History<T> =
        copy(past = past.map(transform), present = transform(present), future = future.map(transform))

    fun undo(): History<T> {
        if (!canUndo) return this
        return copy(past = past.dropLast(1), present = past.last(), future = listOf(present) + future)
    }

    fun redo(): History<T> {
        if (!canRedo) return this
        return copy(past = past + present, present = future.first(), future = future.drop(1))
    }

    companion object {
        const val DEFAULT_CAPACITY: Int = 100

        fun <T> of(initial: T, capacity: Int = DEFAULT_CAPACITY): History<T> =
            History(emptyList(), initial, emptyList(), capacity)
    }
}
