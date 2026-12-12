package com.mozian.imposter.ui

/**
 * Every line that talks to the player follows the gender picked on the profile: a boy reads
 * «اعمل روم», a girl reads «اعملي روم». One switch, set once when the profile loads, so no screen
 * has to remember it. Anything that is not addressed to the player (a line about a friend, a room,
 * a count) stays as it is.
 */
object Say {
    // Compose state, not a plain flag: every sentence that reads this is redrawn the moment the
    // player changes the gender, on every screen at once, with no restart.
    private val femaleState = androidx.compose.runtime.mutableStateOf(false)

    val female: Boolean get() = femaleState.value

    fun sync(gender: String?) {
        femaleState.value = gender == "female"
    }

    /** The same sentence in both voices: masculine first, feminine second. */
    fun g(male: String, femaleText: String): String = if (femaleState.value) femaleText else male
}
