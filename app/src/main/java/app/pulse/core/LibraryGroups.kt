package app.pulse.core

/** Songs by one artist or from one album, for the Library tabs. */
data class SongGroup(val name: String, val subtitle: String, val tracks: List<StreamItem>)

private val CLOCK = Regex("""\d+(:\d{2})+""")
private val COUNT = Regex(""".*\b(views|plays|likes|subscribers)$""", RegexOption.IGNORE_CASE)
private val KINDS = setOf("song", "video", "single", "ep")

/** YouTube's line under a title: "Song • Artist • Album • 3:49", with any part missing. Only the names are kept. */
private fun nameParts(byline: String): List<String> =
    byline.split(" • ").map { it.trim() }
        .filterNot { it.isEmpty() || CLOCK.matches(it) || COUNT.matches(it) }
        .let { if (it.size > 1 && it.first().lowercase() in KINDS) it.drop(1) else it }

fun artistOf(byline: String): String? = nameParts(byline).firstOrNull()
fun albumOf(byline: String): String? = nameParts(byline).getOrNull(1)

fun groupByArtist(songs: List<StreamItem>): List<SongGroup> =
    songs.filter { artistOf(it.uploader) != null }.groupBy { artistOf(it.uploader)!!.lowercase() }
        .map { (_, list) -> SongGroup(artistOf(list.first().uploader)!!, songCount(list.size), list) }
        .sortedBy { it.name.lowercase() }

/** Only songs whose album is known; the same album title by two artists stays two albums. */
fun groupByAlbum(songs: List<StreamItem>): List<SongGroup> =
    songs.filter { albumOf(it.uploader) != null }
        .groupBy { albumOf(it.uploader)!!.lowercase() to artistOf(it.uploader)!!.lowercase() }
        .map { (_, list) -> SongGroup(albumOf(list.first().uploader)!!, artistOf(list.first().uploader) + " · " + songCount(list.size), list) }
        .sortedBy { it.name.lowercase() }

fun songCount(n: Int): String = if (n == 1) "1 song" else "$n songs"
