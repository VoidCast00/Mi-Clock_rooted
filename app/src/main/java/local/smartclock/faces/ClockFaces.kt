package local.smartclock.faces

/** Registry of available clock faces. */
object ClockFaces {
    /** Every face shown in the picker, in picker order. Add new faces here. */
    val all: List<ClockFace> = listOf(
        ClassicFace,
        FlipFace,
        AnalogFace,
        WordsFace,
        CalendarFace,
        SkyFace,
        WeatherFace,
        PhotoFace,
    )

    /** Until a face is picked: the weather outside, the most useful look on a bedside table. */
    val default: ClockFace get() = WeatherFace

    /** The face with this id, or [default] if it no longer exists. */
    fun byId(id: String?): ClockFace = all.firstOrNull { it.id == id } ?: default
}
