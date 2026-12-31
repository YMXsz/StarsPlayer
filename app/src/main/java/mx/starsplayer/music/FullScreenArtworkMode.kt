package mx.starsplayer.music

/** The display policy is separate from image/movie dimensions and library data. */
internal enum class FullScreenArtworkMode(val storedValue: String, val titleRes: Int) {
    Always("always", R.string.full_screen_artwork_always),
    Tap("tap", R.string.full_screen_artwork_tap),
    Off("off", R.string.full_screen_artwork_off);

    companion object {
        fun decode(value: String?): FullScreenArtworkMode =
            entries.firstOrNull { it.storedValue == value } ?: Off
    }
}

internal const val FullScreenArtworkPreferenceKey = "full_screen_artwork_mode"

internal fun FullScreenArtworkMode.displaysFullScreen(tapped: Boolean, hasArtwork: Boolean): Boolean =
    hasArtwork && when (this) {
        FullScreenArtworkMode.Always -> true
        FullScreenArtworkMode.Tap -> tapped
        FullScreenArtworkMode.Off -> false
    }
/** Video artwork is editorial by definition; static artwork follows its own preference. */
internal fun FullScreenArtworkMode.displaysPlayerArtwork(tapped: Boolean, hasArtwork: Boolean, hasMovie: Boolean): Boolean =
    hasArtwork && (hasMovie || displaysFullScreen(tapped, true))
