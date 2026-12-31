package io.github.zennmn.lyrickt

/** Keeps two identified singers on fixed sides across languages and timing modes. */
public fun alignLyricVoices(song: LyricSong): List<LyricLine> {
    if (song.timing == "None") return song.lines
    val ids = song.lines.map { (it.agent ?: it.main.agent)?.takeIf { id -> id.isNotEmpty() && id.none(Char::isWhitespace) } }
    val singers = ids.filterNotNull().filter { song.agents[it]?.type != "group" }.distinct()
    if (singers.size != 2) return song.lines
    val (first, second) = singers
    // TTML person is a lead vocalist; other is an auxiliary role, not a second lead.
    // The parser already uses full width for the sole person and only narrows the
    // other voice. Preserve that distinction through the shared display preparation.
    // Untyped IDs still represent independent singers, as in imported line lyrics.
    val leadCount = singers.count { song.agents[it]?.type != "other" }
    val right = if (song.agents[first]?.type == "other" && song.agents[second]?.type != "other") first else second
    return song.lines.mapIndexed { i, line ->
        val singer = ids[i]
        if (singer !in singers) line else line.copy(duetRightAligned = singer == right,
            narrow = leadCount > 1 || song.agents[singer]?.type == "other")
    }
}
