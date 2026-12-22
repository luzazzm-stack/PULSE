package app.pulse.core

import kotlin.math.max
import kotlin.math.min

/**
 * Three background colours from a cover's ARGB [pixels]: its strongest hues, dark enough for white text on top.
 * A cover without colour gives greys.
 */
fun coverColors(pixels: IntArray): IntArray {
    val weight = FloatArray(BINS); val sat = FloatArray(BINS); val hue = FloatArray(BINS)
    var grey = 0f
    for (p in pixels) {
        val (h, s, v) = hsv(p)
        grey += v
        val w = s * s * v   // a small vivid area says more about a cover than a large dull one
        if (w < 0.02f) continue
        val b = (h / 360f * BINS).toInt().coerceIn(0, BINS - 1)
        weight[b] += w; hue[b] += h * w; sat[b] += s * w
    }
    val top = weight.indices.filter { weight[it] > pixels.size * 0.004f }.sortedByDescending { weight[it] }.take(3)
    if (top.isEmpty()) {
        val g = if (pixels.isEmpty()) 0.2f else (grey / pixels.size * 0.35f).coerceIn(0.12f, 0.3f)
        return intArrayOf(rgb(0f, 0f, g), rgb(0f, 0f, g * 0.7f), rgb(0f, 0f, g * 0.5f))
    }
    val out = top.mapIndexed { i, b -> rgb(hue[b] / weight[b], (sat[b] / weight[b]).coerceIn(0.35f, 0.8f), 0.5f - i * 0.08f) }.toMutableList()
    // One or two hues only: fill up with a darker neighbour of the first, so the background still has some depth.
    val b = top[0]
    while (out.size < 3) out += rgb((hue[b] / weight[b] + 24f * out.size) % 360f, (sat[b] / weight[b]).coerceIn(0.35f, 0.7f), 0.36f - out.size * 0.05f)
    return out.toIntArray()
}

private const val BINS = 18

private fun hsv(c: Int): Triple<Float, Float, Float> {
    val r = (c shr 16 and 0xFF) / 255f; val g = (c shr 8 and 0xFF) / 255f; val b = (c and 0xFF) / 255f
    val mx = max(r, max(g, b)); val d = mx - min(r, min(g, b))
    val h = when {
        d == 0f -> 0f
        mx == r -> 60f * (((g - b) / d + 6f) % 6f)
        mx == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }
    return Triple(h, if (mx == 0f) 0f else d / mx, mx)
}

private fun rgb(h: Float, s: Float, v: Float): Int {
    fun ch(n: Float): Int { val k = (n + h / 60f) % 6f; return ((v - v * s * max(0f, min(k, min(4f - k, 1f)))) * 255f + 0.5f).toInt() }
    return (0xFF shl 24) or (ch(5f) shl 16) or (ch(3f) shl 8) or ch(1f)
}
