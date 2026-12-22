package app.pulse.core

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class QueueEditTest {
    private fun QueueState<String>.played() = order.map { items[it] }
    private fun QueueState<String>.current() = items[order[pos]]
    private val plain = QueueState(listOf("a", "b", "c", "d"), listOf(0, 1, 2, 3), 1)
    private val shuffled = QueueState(listOf("a", "b", "c", "d"), listOf(2, 0, 3, 1), 1)

    @Test fun `move without shuffle reorders the songs and keeps the order plain`() {
        val q = plain.moved(3, 0, shuffled = false)
        assertEquals(listOf("d", "a", "b", "c"), q.items)
        assertEquals(listOf(0, 1, 2, 3), q.order)
        assertEquals("b", q.current())
    }

    @Test fun `move with shuffle only changes the play order`() {
        val q = shuffled.moved(3, 2, shuffled = true)
        assertEquals(shuffled.items, q.items)
        assertEquals(listOf("c", "a", "b", "d"), q.played())
        assertEquals("a", q.current())
    }

    @Test fun `remove renumbers what is left`() {
        val q = shuffled.removed(0)   // "c"
        assertEquals(listOf("a", "b", "d"), q.items)
        assertEquals(listOf("a", "d", "b"), q.played())
        assertEquals("a", q.current())
    }

    @Test fun `the current song can not be removed`() = assertEquals(plain, plain.removed(1))

    @Test fun `any run of edits keeps the current song and a valid order`() {
        val r = Random(7)
        repeat(300) {
            val shuffle = r.nextBoolean()
            val n = r.nextInt(1, 9)
            val names = List(n) { i -> "s$i" }
            var q = QueueState(names, if (shuffle) names.indices.shuffled(r) else names.indices.toList(), r.nextInt(n))
            val current = q.current()
            repeat(20) {
                val before = q.played()
                val a = r.nextInt(q.order.size); val b = r.nextInt(q.order.size)
                if (r.nextInt(4) == 0) {
                    val want = if (a == q.pos) before else before.filterIndexed { i, _ -> i != a }
                    q = q.removed(a); assertEquals(want, q.played())
                } else {
                    q = q.moved(a, b, shuffle); assertEquals(before.moving(a, b), q.played())
                }
                assertEquals(current, q.current())
                assertEquals(q.items.indices.toList(), q.order.sorted())
                if (!shuffle) assertEquals(q.items.indices.toList(), q.order)
            }
        }
    }
}
