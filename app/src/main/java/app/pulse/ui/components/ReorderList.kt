package app.pulse.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.pulse.core.moving
import kotlinx.coroutines.launch

/** A key per entry that survives moves and removals, also when the same song is in the list twice. */
fun keysFor(ids: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return ids.map { id -> val n = (seen[id] ?: 0) + 1; seen[id] = n; "$id#$n" }
}

/**
 * List whose rows can be dragged by a handle. Rows make room while one is moved; [onMove] is told once, on release.
 * [row] gets the entry's position and the modifier for its handle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> ReorderList(
    items: List<T>,
    id: (T) -> String,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    padding: PaddingValues = PaddingValues(),
    header: (@Composable LazyItemScope.() -> Unit)? = null,
    row: @Composable (index: Int, item: T, handle: Modifier) -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var list by remember(items) { mutableStateOf(keysFor(items.map(id)).zip(items)) }
    var dragKey by remember(items) { mutableStateOf<String?>(null) }
    var start by remember(items) { mutableStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    val move by rememberUpdatedState(onMove)

    fun info(key: String): LazyListItemInfo? = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    fun reorder() {
        val key = dragKey ?: return
        val me = info(key) ?: return
        // Right after a swap the layout is still the old one until the next frame.
        if (me.index - (if (header != null) 1 else 0) != list.indexOfFirst { it.first == key }) return
        val middle = me.offset + offset + me.size / 2f
        val over = state.layoutInfo.visibleItemsInfo.firstOrNull { o -> o.key != key && middle > o.offset && middle < o.offset + o.size && list.any { it.first == o.key } } ?: return
        val from = list.indexOfFirst { it.first == key }; val to = list.indexOfFirst { it.first == over.key }
        // The list keeps its first visible row in place; when that row takes part in the swap, hold the scroll instead.
        val first = state.firstVisibleItemIndex; val firstOffset = state.firstVisibleItemScrollOffset
        if (me.index == first || over.index == first) scope.launch { state.scrollToItem(first, firstOffset) }
        // Downwards the row lands at the other one's end, upwards at its start.
        offset += me.offset - if (to > from) over.offset + over.size - me.size else over.offset
        list = list.moving(from, to)
        view.tick()
    }
    fun drop() {
        val key = dragKey ?: return
        val to = list.indexOfFirst { it.first == key }
        dragKey = null; offset = 0f
        if (to >= 0 && to != start) move(start, to)
    }

    // Held near an edge, the list scrolls along.
    LaunchedEffect(dragKey) {
        val key = dragKey ?: return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val me = info(key) ?: continue
            val top = me.offset + offset; val bottom = top + me.size
            val by = when {
                top < state.layoutInfo.viewportStartOffset + 20 -> -14f
                bottom > state.layoutInfo.viewportEndOffset - state.layoutInfo.afterContentPadding - 20 -> 14f
                else -> 0f
            }
            if (by != 0f) { val did = state.scrollBy(by); offset += did; if (did != 0f) reorder() }
        }
    }

    LazyColumn(modifier, state, padding) {
        header?.let { h -> item(key = "header") { h() } }
        itemsIndexed(list, key = { _, e -> e.first }) { i, (key, item) ->
            val held = key == dragKey
            val handle = Modifier.pointerInput(key, items) {
                detectDragGestures(
                    onDragStart = { start = list.indexOfFirst { it.first == key }; offset = 0f; dragKey = key; view.tick() },
                    onDragEnd = { drop() }, onDragCancel = { drop() },
                ) { change, by -> change.consume(); offset += by.y; reorder() }
            }
            Box(
                if (held) Modifier.zIndex(1f).graphicsLayer { translationY = offset; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 10.dp.toPx() }
                else Modifier.animateItemPlacement(),
            ) { row(i, item, handle) }
        }
    }
}
