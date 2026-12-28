package com.veigapunk.redline.game

/** What the game needs from the device. Tests plug in silent versions. */
interface AudioPort {
    /** Plays a [Sfx]; [step] raises the pitch for pickup streaks. */
    fun play(sfx: Int, step: Int = 0)

    /** Selects the chapter's variation of the score; [intensity] 0 is the menu mix, 1 is in-room. */
    fun score(chapter: Int, intensity: Float)
    fun volumes(sfx: Float, music: Float)
}

interface HapticPort {
    fun tick()
    fun bump()
    fun thud()
}

object Silent : AudioPort, HapticPort {
    override fun play(sfx: Int, step: Int) = Unit
    override fun score(chapter: Int, intensity: Float) = Unit
    override fun volumes(sfx: Float, music: Float) = Unit
    override fun tick() = Unit
    override fun bump() = Unit
    override fun thud() = Unit
}

object Sfx {
    const val TAP = 0
    const val CELL = 1
    const val KEY = 2
    const val DOOR = 3
    const val TELEPORT = 4
    const val RELAY = 5
    const val DEATH = 6
    const val GATE_OPEN = 7
    const val GATE_LOCKED = 8
    const val CLEAR = 9
    const val START = 10
    const val COUNT = 11
}
