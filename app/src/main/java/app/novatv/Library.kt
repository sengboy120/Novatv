package app.novatv

/** Where the viewer got to on one item, as stored on the media server. */
data class WatchState(
    val positionMs: Long = 0L,
    val played: Boolean = false,
    /** Epoch ms of the last viewing, 0 = unknown. */
    val lastPlayed: Long = 0L
)

/** A title picked in Benflix, plus the choices made on its detail page. */
data class VodRequest(
    val entry: MediaEntry,
    val startMs: Long,
    val audioKey: String? = null,
    val subKey: String? = null
)

enum class FlixSort(val label: String) { TITLE("A-Z"), YEAR("NEWEST"), RATING("TOP RATED") }

/** What the Benflix library screen is showing; kept in the view model so BACK from the player lands where you were. */
data class FlixState(
    val series: Boolean = false,
    val genre: String = "",
    val query: String = "",
    val sort: FlixSort = FlixSort.TITLE,
    /** Key of the title whose detail page is open, or null for the poster grid. */
    val detailKey: String? = null,
    /** Season shown on a series detail page (null = the season of the next episode). */
    val season: Int? = null
)

/** One poster in Benflix: a movie, or a whole series with its episodes in order. */
class FlixTitle(
    val key: String,
    val name: String,
    val isSeries: Boolean,
    val year: Int,
    val rating: Float,
    val genres: List<String>,
    val thumbUrl: String,
    val entries: List<MediaEntry>
)

object Library {

    private val codeRe = Regex("""S(\d+)E(\d+)""")

    fun seasonOf(e: MediaEntry): Int = codeRe.find(e.subtitle)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun episodeOf(e: MediaEntry): Int = codeRe.find(e.subtitle)?.groupValues?.get(2)?.toIntOrNull() ?: 0

    private fun seriesKey(e: MediaEntry): String = "s:" + e.displayTitle.trim().lowercase()

    fun titleKey(e: MediaEntry): String = if (e.kind == EntryKind.MOVIE) "m:" + e.id else seriesKey(e)

    private val episodeOrder = Comparator<MediaEntry> { a, b ->
        // specials (season 0) go last
        val sa = seasonOf(a).let { if (it == 0) Int.MAX_VALUE else it }
        val sb = seasonOf(b).let { if (it == 0) Int.MAX_VALUE else it }
        if (sa != sb) sa.compareTo(sb)
        else if (episodeOf(a) != episodeOf(b)) episodeOf(a).compareTo(episodeOf(b))
        else a.title.compareTo(b.title)
    }

    fun titles(all: List<MediaEntry>): List<FlixTitle> {
        val out = ArrayList<FlixTitle>()
        val shows = LinkedHashMap<String, MutableList<MediaEntry>>()
        for (e in all) {
            if (e.kind == EntryKind.MOVIE) {
                out.add(FlixTitle(titleKey(e), e.title, false, e.year, e.rating, genresOf(e), e.thumbUrl, listOf(e)))
            } else {
                shows.getOrPut(seriesKey(e)) { ArrayList() }.add(e)
            }
        }
        for ((key, list) in shows) {
            val eps = list.sortedWith(episodeOrder)
            val rated = eps.filter { it.rating > 0f }
            out.add(
                FlixTitle(
                    key = key,
                    name = eps[0].displayTitle,
                    isSeries = true,
                    year = eps.maxOf { it.year },
                    rating = if (rated.isEmpty()) 0f else rated.map { it.rating }.sum() / rated.size,
                    genres = genresOf(eps[0]),
                    thumbUrl = eps[0].thumbUrl,
                    entries = eps
                )
            )
        }
        return out
    }

    private fun genresOf(e: MediaEntry): List<String> = e.genres.mapNotNull { Genres.key(it) }.distinct()

    fun filter(all: List<FlixTitle>, s: FlixState): List<FlixTitle> {
        val q = s.query.trim().lowercase()
        val list = all.filter { t ->
            // a search looks through movies and series together
            (q.isNotEmpty() || t.isSeries == s.series) &&
                (s.genre.isEmpty() || s.genre in t.genres) &&
                (q.isEmpty() || t.name.lowercase().contains(q))
        }
        return when (s.sort) {
            FlixSort.TITLE -> list.sortedBy { it.name.lowercase() }
            FlixSort.YEAR -> list.sortedWith(compareByDescending<FlixTitle> { it.year }.thenBy { it.name.lowercase() })
            FlixSort.RATING -> list.sortedWith(compareByDescending<FlixTitle> { it.rating }.thenBy { it.name.lowercase() })
        }
    }

    /** The episode that follows [e] in its series, or null. Specials are never started automatically. */
    fun nextEpisode(all: List<MediaEntry>, e: MediaEntry): MediaEntry? {
        if (e.kind != EntryKind.EPISODE) return null
        val key = seriesKey(e)
        val eps = all.filter { it.kind == EntryKind.EPISODE && seriesKey(it) == key }.sortedWith(episodeOrder)
        val i = eps.indexOfFirst { it.id == e.id }
        if (i < 0) return null
        return eps.getOrNull(i + 1)?.takeIf { seasonOf(it) > 0 }
    }

    /** What PLAY on a series page starts: the episode in progress, else the one after the last watched, else the first. */
    fun upNext(t: FlixTitle, watch: Map<String, WatchState>): MediaEntry {
        val last = t.entries
            .filter { val w = watch[it.id]; w != null && (w.played || w.positionMs > 0L) }
            .maxByOrNull { watch[it.id]?.lastPlayed ?: 0L }
            ?: return t.entries.firstOrNull { seasonOf(it) > 0 } ?: t.entries[0]
        val w = watch.getValue(last.id)
        if (w.positionMs > 0L) return last
        val i = t.entries.indexOfFirst { it.id == last.id }
        return t.entries.getOrNull(i + 1) ?: t.entries[0]
    }

    /** "Continue watching": half-seen movies / episodes, plus the next episode of series being followed. */
    fun continueWatching(titles: List<FlixTitle>, watch: Map<String, WatchState>, limit: Int = 20): List<MediaEntry> {
        val out = ArrayList<Pair<Long, MediaEntry>>()
        for (t in titles) {
            val seen = t.entries.filter { val w = watch[it.id]; w != null && (w.played || w.positionMs > 0L) }
            if (seen.isEmpty()) continue
            val at = seen.maxOf { watch[it.id]?.lastPlayed ?: 0L }
            if (t.isSeries) {
                val next = upNext(t, watch)
                val w = watch[next.id]
                // a finished series does not come back to the row
                if (w?.played != true || w.positionMs > 0L) out.add(Pair(at, next))
            } else {
                val e = t.entries[0]
                if ((watch[e.id]?.positionMs ?: 0L) > 0L) out.add(Pair(at, e))
            }
        }
        return out.sortedByDescending { it.first }.take(limit).map { it.second }
    }
}
