package mx.starsplayer.music

internal data class StarsSystemBarAppearance(
    val lightStatus: Boolean,
    val lightNavigation: Boolean,
) {
    companion object {
        fun forWelcome() = StarsSystemBarAppearance(lightStatus = true, lightNavigation = true)

        /** Window icons use the same page theme as the content text. Scroll and cover color are irrelevant. */
        fun forPageTheme(darkTheme: Boolean, playerCollapsed: Boolean, welcomeVisible: Boolean): StarsSystemBarAppearance {
            val darkIcons = !darkTheme && playerCollapsed
            return forContent(lightStatus = darkIcons, lightNavigation = darkIcons, welcomeVisible = welcomeVisible)
        }

        fun forContent(
            lightStatus: Boolean,
            lightNavigation: Boolean,
            welcomeVisible: Boolean,
        ) = if (welcomeVisible) forWelcome() else StarsSystemBarAppearance(lightStatus, lightNavigation)
    }
}