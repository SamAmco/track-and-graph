package com.samco.trackandgraph.settings

import java.time.DayOfWeek
import java.time.Duration

interface TngSettings {
    val firstDayOfWeek: DayOfWeek
    val startTimeOfDay: Duration
}

val mockSettings = object : TngSettings {
    override val firstDayOfWeek = DayOfWeek.MONDAY
    override val startTimeOfDay = Duration.ofSeconds(0)
}
