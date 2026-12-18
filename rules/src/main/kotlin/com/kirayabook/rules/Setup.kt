package com.kirayabook.rules

enum class PropertyType { RENTAL, PG }

enum class Numbering { HUNDREDS, PLAIN, LETTERS }

/** Defaults by property type (spec: Business rules > Defaults). */
data class PropertyDefaults(
    val cycleMode: CycleMode,
    val dueDay: Int,
    val graceDays: Int,
    val lateFee: LateFeeType,
    /** Deposit suggested at add tenant, in months of rent (0 = owner types it). */
    val depositMonths: Int,
    val noticeDays: Int,
    val electricity: ElectricityMode,
    val split: SplitMethod,
    val bedsPerRoom: Int,
) {
    companion object {
        fun of(type: PropertyType) = when (type) {
            PropertyType.RENTAL -> PropertyDefaults(
                CycleMode.FIXED_DATE, 5, 5, LateFeeType.NONE, 0, 30, ElectricityMode.METER, SplitMethod.BY_DAYS, 1,
            )
            PropertyType.PG -> PropertyDefaults(
                CycleMode.JOINING_DATE, 5, 3, LateFeeType.NONE, 1, 30, ElectricityMode.INCLUDED, SplitMethod.BY_DAYS, 2,
            )
        }
    }
}

data class PlannedRoom(val name: String, val beds: List<String>, val rent: Long)

/** Builds the rooms and beds that "Create rooms" makes (AC-1, AC-2). */
object RoomPlanner {
    fun roomName(i: Int, numbering: Numbering): String = when (numbering) {
        Numbering.HUNDREDS -> (101 + i).toString()
        Numbering.PLAIN -> (1 + i).toString()
        Numbering.LETTERS -> letters(i)
    }

    /** A, B, … Z, AA, AB … */
    fun letters(i: Int): String {
        var n = i
        val sb = StringBuilder()
        do {
            sb.insert(0, 'A' + (n % 26))
            n = n / 26 - 1
        } while (n >= 0)
        return sb.toString()
    }

    fun plan(type: PropertyType, rooms: Int, bedsPerRoom: Int, rent: Long, numbering: Numbering): List<PlannedRoom> {
        val beds = if (type == PropertyType.RENTAL) 1 else bedsPerRoom.coerceIn(1, 8)
        return (0 until rooms.coerceIn(1, 100)).map { i ->
            PlannedRoom(roomName(i, numbering), (0 until beds).map { letters(it) }, rent)
        }
    }
}
