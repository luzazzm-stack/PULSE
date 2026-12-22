package app.pulse.core

/**
 * The play queue's three facts as one value, so edits can be reasoned about and tested apart from the player:
 * [items] as added, [order] = the play order over them, [pos] = where the current track is in that order.
 * Without shuffle [order] is always 0..n, so a move reorders [items] itself; with shuffle it only reorders [order].
 */
data class QueueState<T>(val items: List<T>, val order: List<Int>, val pos: Int) {

    /** Move the entry at play position [from] to [to]. The current track stays current wherever it lands. */
    fun moved(from: Int, to: Int, shuffled: Boolean): QueueState<T> {
        if (from == to || from !in order.indices || to !in order.indices) return this
        val newPos = when {
            pos == from -> to
            pos in (from + 1)..to -> pos - 1
            pos in to until from -> pos + 1
            else -> pos
        }
        return if (shuffled) copy(order = order.moving(from, to), pos = newPos)
        else copy(items = items.moving(from, to), pos = newPos)
    }

    /** Take out the entry at play position [at]. The current track can't be removed. */
    fun removed(at: Int): QueueState<T> {
        if (at !in order.indices || at == pos) return this
        val item = order[at]
        return QueueState(
            items = items.filterIndexed { i, _ -> i != item },
            order = order.filterIndexed { i, _ -> i != at }.map { if (it > item) it - 1 else it },
            pos = if (at < pos) pos - 1 else pos,
        )
    }
}

fun <T> List<T>.moving(from: Int, to: Int): List<T> = toMutableList().apply { add(to, removeAt(from)) }
