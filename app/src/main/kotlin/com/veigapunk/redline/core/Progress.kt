package com.veigapunk.redline.core

/** Minimal persistence port; the app backs it with SharedPreferences, tests with a map. */
interface Store {
    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)
    fun apply()
}

class MemoryStore : Store {
    private val map = HashMap<String, Int>()
    override fun getInt(key: String, default: Int) = map[key] ?: default
    override fun putInt(key: String, value: Int) {
        map[key] = value
    }

    override fun apply() = Unit
}

enum class Medal { NONE, BRONZE, SILVER, GOLD }

fun medalFor(deaths: Int): Medal = when {
    deaths <= 0 -> Medal.GOLD
    deaths <= 3 -> Medal.SILVER
    else -> Medal.BRONZE
}

/** What a finished run changed. */
class ClearResult(
    val room: Int,
    val medal: Medal,
    val timeMs: Int,
    val deaths: Int,
    val bestMedal: Medal,
    val bestMs: Int,
    val bestDeaths: Int,
    val newBestTime: Boolean,
    val newBestMedal: Boolean,
    val firstClear: Boolean,
    val chapterComplete: Boolean,
    val gameComplete: Boolean,
)

/** Medals, best times and unlock rules. Rooms are numbered 0 until [rooms]. */
class Progress(private val store: Store, val rooms: Int, val perChapter: Int) {
    private val best = IntArray(rooms) { store.getInt("r$it.ms", 0).coerceAtLeast(0) }
    private val deaths = IntArray(rooms) { store.getInt("r$it.d", -1) }

    var lastRoom = store.getInt("last", 0).coerceIn(0, rooms - 1)
        private set

    /** True once any room has been entered, so the title offers Continue. */
    var hasPlayed = store.getInt("played", 0) != 0
        private set
    var totalDeaths = store.getInt("deaths", 0)
        private set

    fun solved(room: Int) = deaths[room] >= 0
    fun medal(room: Int) = if (solved(room)) medalFor(deaths[room]) else Medal.NONE
    fun bestMs(room: Int) = best[room]
    fun bestDeaths(room: Int) = deaths[room]
    fun solvedCount() = deaths.count { it >= 0 }
    fun count(m: Medal) = (0 until rooms).count { medal(it) == m }
    fun chapterSolved(ch: Int) = chapterRange(ch).count { solved(it) }
    fun chapterGold(ch: Int) = chapterRange(ch).count { medal(it) == Medal.GOLD }
    fun chapterRange(ch: Int) = ch * perChapter until minOf(rooms, (ch + 1) * perChapter)

    /** Solved rooms stay open, and so does the first unsolved room plus [SKIP_AHEAD] more. */
    fun unlocked(room: Int): Boolean {
        if (solved(room)) return true
        var unsolvedBefore = 0
        for (i in 0 until room) if (!solved(i)) unsolvedBefore++
        return unsolvedBefore <= SKIP_AHEAD
    }

    /** Where Continue goes: the last room if unfinished, otherwise the next unsolved one. */
    fun continueRoom(): Int {
        if (!solved(lastRoom) && unlocked(lastRoom)) return lastRoom
        for (i in lastRoom until rooms) if (!solved(i) && unlocked(i)) return i
        for (i in 0 until rooms) if (!solved(i)) return i
        return lastRoom
    }

    fun enter(room: Int) {
        lastRoom = room
        hasPlayed = true
        store.putInt("last", room)
        store.putInt("played", 1)
        store.apply()
    }

    fun addDeath() {
        totalDeaths++
        store.putInt("deaths", totalDeaths)
        store.apply()
    }

    fun clear(room: Int, timeMs: Int, deathCount: Int): ClearResult {
        val first = !solved(room)
        val oldMedal = medal(room)
        val newTime = best[room] == 0 || timeMs < best[room]
        if (newTime) best[room] = timeMs
        if (first || deathCount < deaths[room]) deaths[room] = deathCount
        store.putInt("r$room.ms", best[room])
        store.putInt("r$room.d", deaths[room])
        store.apply()
        val ch = room / perChapter
        val size = chapterRange(ch).count()
        return ClearResult(
            room, medalFor(deathCount), timeMs, deathCount, medal(room), best[room], deaths[room],
            newBestTime = newTime && !first,
            newBestMedal = !first && medal(room) > oldMedal,
            firstClear = first,
            chapterComplete = first && chapterSolved(ch) == size,
            gameComplete = first && solvedCount() == rooms,
        )
    }

    companion object {
        const val SKIP_AHEAD = 2
    }
}

/** Player preferences, written through to the store. */
class Settings(private val store: Store) {
    var sfx = store.getInt("s.sfx", 1) != 0
    var music = store.getInt("s.music", 1) != 0
    var sfxVolume = store.getInt("s.sfxVol", 80).coerceIn(0, 100)
    var musicVolume = store.getInt("s.musicVol", 60).coerceIn(0, 100)
    var haptics = store.getInt("s.haptics", 1) != 0
    var dpad = store.getInt("s.dpad", 0) != 0
    var padOnRight = store.getInt("s.padRight", 0) != 0
    var ghost = store.getInt("s.ghost", 1) != 0
    var calm = store.getInt("s.calm", 0) != 0

    fun save() {
        fun put(k: String, v: Boolean) = store.putInt(k, if (v) 1 else 0)
        put("s.sfx", sfx)
        put("s.music", music)
        store.putInt("s.sfxVol", sfxVolume)
        store.putInt("s.musicVol", musicVolume)
        put("s.haptics", haptics)
        put("s.dpad", dpad)
        put("s.padRight", padOnRight)
        put("s.ghost", ghost)
        put("s.calm", calm)
        store.apply()
    }
}

/** 83.4 -> "1:23.4" */
fun formatTime(ms: Int): String {
    val tenths = ms / 100
    val m = tenths / 600
    val s = tenths / 10 % 60
    return "$m:${if (s < 10) "0" else ""}$s.${tenths % 10}"
}
