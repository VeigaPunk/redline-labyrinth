package com.veigapunk.redline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {
    private val store = MemoryStore()
    private fun progress() = Progress(store, 60, 10)

    @Test
    fun medalsFollowDeaths() {
        assertEquals(listOf(Medal.GOLD, Medal.SILVER, Medal.SILVER, Medal.BRONZE), listOf(0, 1, 3, 4).map { medalFor(it) })
    }

    @Test
    fun skipAheadOpensTwoExtraRooms() {
        val p = progress()
        assertEquals(listOf(true, true, true, false), (0..3).map { p.unlocked(it) })
        p.clear(1, 5000, 0)
        assertEquals(listOf(true, true, true, true, false), (0..4).map { p.unlocked(it) })
        assertEquals(0, p.continueRoom())
    }

    @Test
    fun bestsImproveIndependentlyAndPersist() {
        val p = progress()
        assertTrue(p.clear(0, 9000, 5).firstClear)
        val slower = p.clear(0, 12000, 0)
        assertTrue(slower.newBestMedal)
        assertFalse(slower.newBestTime)
        assertEquals(9000, slower.bestMs)
        val faster = p.clear(0, 7000, 9)
        assertTrue(faster.newBestTime)
        assertEquals(Medal.GOLD, faster.bestMedal)
        val again = progress()
        assertEquals(7000, again.bestMs(0))
        assertEquals(Medal.GOLD, again.medal(0))
    }

    @Test
    fun chapterAndGameCompletionFireOnce() {
        val p = progress()
        for (i in 0 until 59) assertEquals(i % 10 == 9, p.clear(i, 1000, 0).chapterComplete)
        val last = p.clear(59, 1000, 2)
        assertTrue(last.gameComplete)
        assertFalse(p.clear(59, 900, 0).gameComplete)
        assertEquals(59, p.count(Medal.GOLD) - 1)
    }

    @Test
    fun corruptValuesAreClamped() {
        store.putInt("last", 9999)
        store.putInt("s.sfxVol", -40)
        assertEquals(59, progress().lastRoom)
        assertEquals(0, Settings(store).sfxVolume)
    }

    @Test
    fun settingsRoundTrip() {
        Settings(store).apply { dpad = true; padOnRight = true; musicVolume = 35; ghost = false }.save()
        val s = Settings(store)
        assertTrue(s.dpad && s.padOnRight && !s.ghost)
        assertEquals(35, s.musicVolume)
    }

    @Test
    fun timesReadNaturally() {
        assertEquals("0:07.0", formatTime(7049))
        assertEquals("1:23.4", formatTime(83400))
    }
}
