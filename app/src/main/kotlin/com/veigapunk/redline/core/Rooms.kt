package com.veigapunk.redline.core

class RoomDef(val name: String, val map: String, val fill: RoomBuilder.() -> Unit)

class ChapterDef(val name: String, val line: String, val rooms: List<RoomDef>)

/** The full room list in play order. */
object Rooms {
    const val PER_CHAPTER = 10

    val chapters = listOf(
        ChapterDef("Ignition", "Drones keep their rhythm. So can you.", ignition),
        ChapterDef("Power Draw", "Every cell, then the gate.", powerDraw),
        ChapterDef("Rotary", "Walk with the arm, not into it.", rotary),
        ChapterDef("Clearance", "The long way is the only way.", clearance),
        ChapterDef("Live Wire", "Light means wait.", liveWire),
        ChapterDef("Pressure", "The walls have a schedule.", pressure),
    )

    val count = chapters.sumOf { it.rooms.size }

    fun def(room: Int) = chapters[room / PER_CHAPTER].rooms[room % PER_CHAPTER]
    fun name(room: Int) = def(room).name

    fun load(room: Int, overdrive: Double = 1.0): Level {
        val d = def(room)
        val b = RoomBuilder(room / PER_CHAPTER, room, d.name, d.map, overdrive)
        d.fill(b)
        return b.build()
    }
}
