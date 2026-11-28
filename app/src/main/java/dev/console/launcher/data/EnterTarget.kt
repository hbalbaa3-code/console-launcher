package dev.console.launcher.data

/** What Enter in the search box runs. Exactly one row shows the ↵ key cap for it. */
enum class EnterTarget { NONE, CALL, COMMAND, APP, DIAL, ACTION, WEB }

object Enter {
    /**
     * The rule, in order: a "call X" or a command always wins; then a strong app match (name,
     * word or initials); then a typed number (the dialer); then the top app if no settings
     * screen also matches; then that settings screen; then the web. An empty box runs nothing.
     * [topAppTier] is the best app's [Search] tier, or null if no app matches.
     */
    fun choose(
        query: String,
        isCall: Boolean,
        isCommand: Boolean,
        topAppTier: Int?,
        isNumber: Boolean,
        hasActions: Boolean,
        hasWeb: Boolean,
    ): EnterTarget = when {
        isCall -> EnterTarget.CALL
        isCommand -> EnterTarget.COMMAND
        query.isBlank() -> EnterTarget.NONE
        topAppTier != null && topAppTier in 0..Search.STRONG -> EnterTarget.APP
        isNumber -> EnterTarget.DIAL
        topAppTier != null && !hasActions -> EnterTarget.APP
        hasActions -> EnterTarget.ACTION
        hasWeb -> EnterTarget.WEB
        else -> EnterTarget.NONE
    }
}
