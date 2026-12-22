package app.pulse.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Shapes as YouTube Music returned them for public playlists, cut down to the parts that matter. */
class ContinuationsTest {

    private fun page(rows: Int, shelfToken: String? = null): JSONObject {
        val contents = JSONArray()
        repeat(rows) { contents.put(JSONObject().put("musicResponsiveListItemRenderer", JSONObject())) }
        if (shelfToken != null) {
            contents.put(JSONObject("""{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$shelfToken"}}}}"""))
        }
        val shelf = JSONObject().put("musicPlaylistShelfRenderer", JSONObject().put("contents", contents))
        val sections = JSONObject()
            .put("contents", JSONArray().put(shelf))
            .put("continuations", JSONArray().put(JSONObject("""{"nextContinuationData":{"continuation":"suggested-songs"}}""")))
        return JSONObject().put("sectionListRenderer", sections)
    }

    @Test fun shortPlaylistIgnoresTheSuggestionsToken() = assertNull(nextPageToken(page(rows = 12), firstPage = true))

    @Test fun longPlaylistFollowsItsOwnShelfToken() {
        val next = nextPageToken(page(rows = 100, shelfToken = "page-2"), firstPage = true)!!
        assertEquals("page-2", next.token)
        assertEquals(true, next.inBody)
    }

    @Test fun fullFirstPageWithoutAShelfTokenStillLooksAround() =
        assertEquals("suggested-songs", nextPageToken(page(rows = 100), firstPage = true)?.token)

    @Test fun laterPageWithoutAShelfIsSearchedWhole() {
        val later = JSONObject("""{"onResponseReceivedActions":[{"continuationCommand":{"token":"page-3"}}]}""")
        assertEquals("page-3", nextPageToken(later, firstPage = false)?.token)
    }

    @Test fun readsWhetherARequestCountedAsSignedIn() {
        fun response(value: String) = JSONObject(
            """{"responseContext":{"serviceTrackingParams":[{"params":[{"key":"browse_id","value":"x"},{"key":"logged_in","value":"$value"}]}]}}"""
        )
        assertEquals(false, answeredSignedIn(response("0")))
        assertEquals(true, answeredSignedIn(response("1")))
        assertNull(answeredSignedIn(JSONObject()))
    }
}
