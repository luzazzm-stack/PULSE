package app.pulse.core

import org.json.JSONArray
import org.json.JSONObject

/** A playlist page's "more" token. YouTube uses two shapes: the newer continuationItemRenderer carries a
 *  continuationCommand token sent in the request BODY; the older nextContinuationData token goes in the
 *  URL (ctoken/continuation, type=next). */
internal class Continuation(val token: String, val inBody: Boolean)

/** Rows in a full page of a playlist. */
private const val PAGE_ROWS = 100

/**
 * The token for the next page of tracks, or null at the end. The track shelf's own token is the one: the
 * response around it carries others (a short playlist comes with one that pages in suggested songs). Only a
 * later page, which may have no shelf around its rows, is searched whole — or a first page that is full yet has
 * no token on its shelf, in case YouTube moves it.
 */
internal fun nextPageToken(root: JSONObject, firstPage: Boolean): Continuation? {
    val shelf = findFirst(root, "musicPlaylistShelfRenderer") ?: findFirst(root, "musicShelfRenderer")
        ?: findFirst(root, "musicPlaylistShelfContinuation") ?: findFirst(root, "musicShelfContinuation")
    tokenIn(shelf)?.let { return it }
    val full = (shelf?.optJSONArray("contents")?.length() ?: 0) >= PAGE_ROWS
    return if (firstPage && !full) null else tokenIn(root)
}

private fun tokenIn(node: Any?): Continuation? {
    when (node) {
        is JSONObject -> {
            node.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotEmpty() }
                ?.let { return Continuation(it, inBody = true) }
            node.optJSONObject("nextContinuationData")?.optString("continuation")?.takeIf { it.isNotEmpty() }
                ?.let { return Continuation(it, inBody = false) }
            val keys = node.keys()
            while (keys.hasNext()) tokenIn(node.opt(keys.next()))?.let { return it }
        }
        is JSONArray -> for (i in 0 until node.length()) tokenIn(node.opt(i))?.let { return it }
    }
    return null
}

/** The first object stored under [key] anywhere inside [node]. */
internal fun findFirst(node: Any?, key: String): JSONObject? {
    when (node) {
        is JSONObject -> {
            node.optJSONObject(key)?.let { return it }
            val keys = node.keys()
            while (keys.hasNext()) findFirst(node.opt(keys.next()), key)?.let { return it }
        }
        is JSONArray -> for (i in 0 until node.length()) findFirst(node.opt(i), key)?.let { return it }
    }
    return null
}

/**
 * Whether YouTube treated the request behind [root] as signed in; null when the response doesn't say. A cookie
 * it no longer accepts is answered with 200 and the signed-out page, and this flag is how that shows.
 */
internal fun answeredSignedIn(root: JSONObject): Boolean? {
    val services = root.optJSONObject("responseContext")?.optJSONArray("serviceTrackingParams") ?: return null
    for (i in 0 until services.length()) {
        val params = services.optJSONObject(i)?.optJSONArray("params") ?: continue
        for (j in 0 until params.length()) {
            val p = params.optJSONObject(j) ?: continue
            if (p.optString("key") == "logged_in") return when (p.optString("value")) { "1" -> true; "0" -> false; else -> null }
        }
    }
    return null
}
