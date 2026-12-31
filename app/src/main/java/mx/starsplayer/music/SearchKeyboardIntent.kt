package mx.starsplayer.music

/** An explicit search-opening request is a one-shot event owned by navigation,
 * not by the text field's lifetime or the foreground page's focus state. */
internal data class SearchKeyboardIntent(
    private val latest: Int = 0,
    private val handled: Int = 0,
) {
    val pending: Int? get() = latest.takeIf { it != handled }
    fun request() = copy(latest = latest + 1)
    fun consume(token: Int) = if (token == latest) copy(handled = latest) else this
    fun cancel() = copy(handled = latest)
}
