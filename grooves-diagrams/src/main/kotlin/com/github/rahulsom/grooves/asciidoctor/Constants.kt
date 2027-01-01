package com.github.rahulsom.grooves.asciidoctor

/**
 * Dimensions and styles shared by the event diagram renderer.
 */
object Constants {
    const val INSET = 16
    const val EVENT_SPACE = 42
    const val EVENT_RADIUS = 11

    // A 12-by-20 step puts the outlines of the 22px event circles in contact.
    const val STACK_STEP_X = 12
    const val STACK_STEP_Y = 20
    const val LANE_HEIGHT = 76
    const val FIRST_TRACK_Y = 48

    val CSS: String by lazy {
        Constants::class.java
            .getResourceAsStream("/esdiag.css")!!
            .bufferedReader()
            .use { it.readText().substringBefore("/*# sourceMappingURL=") }
            .trim()
    }
}