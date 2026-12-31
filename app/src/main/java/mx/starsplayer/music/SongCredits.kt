package mx.starsplayer.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioMixedText as Text
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
private fun SongCreditRole.localizedTitle(): String = stringResource(when(this) {
    SongCreditRole.Artist -> R.string.song_credit_artist
    SongCreditRole.Performer -> R.string.song_credit_performer
    SongCreditRole.Vocalist -> R.string.song_credit_vocal
    SongCreditRole.Harmony -> R.string.song_credit_harmony
    SongCreditRole.Conductor -> R.string.song_credit_conductor
    SongCreditRole.Composer -> R.string.song_credit_composer
    SongCreditRole.Lyricist -> R.string.song_credit_lyricist
    SongCreditRole.Songwriter -> R.string.song_credit_songwriter
    SongCreditRole.Arranger -> R.string.song_credit_arranger
    SongCreditRole.Producer -> R.string.song_credit_producer
    SongCreditRole.Engineer -> R.string.song_credit_engineer
    SongCreditRole.Mixer -> R.string.song_credit_mixer
    SongCreditRole.MasteringEngineer -> R.string.song_credit_mastering
    SongCreditRole.Remixer -> R.string.song_credit_remixer
    SongCreditRole.Other -> R.string.song_credit_other
})
@Composable
private fun SongCreditGroup.localizedTitle(): String = stringResource(when(this) {
    SongCreditGroup.Performers -> R.string.song_credits_performers
    SongCreditGroup.Composition -> R.string.song_credits_composition
    SongCreditGroup.Production -> R.string.song_credits_production
})

@Composable
internal fun SongCreditsBody(
    song: DeviceSong,
    list: LazyListState,
    top: Dp,
    bottom: Dp,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onLyrics: () -> Unit,
    editor: SongCreditRosterEditor,
    mediaRevision: Int = 0,
) {
    val context = LocalContext.current
    val editing = editor.editingSongId == song.id
    val editAmount = animateFloatAsState(if (editing) 1f else 0f, tween(280), label = "Credit roster editing")
    var dialog by remember(song.id) { mutableStateOf<CreditRosterDialog?>(null) }
    LaunchedEffect(editing) { if (!editing) dialog = null }
    val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    val loaded by produceState(SongCreditsData(mergeSongCredits(song, emptyList())) to false, song.id, mediaRevision) {
        value = loadSongCredits(context, song, mediaRevision) to true
    }
    val info = loaded.first
    val automatic = editor.automatic(song.id, info.credits)
    val raw = remember(info.credits) { defaultCreditRoster(info.credits) }
    if (loaded.second) SideEffect { editor.register(song.id, automatic, raw) }
    val sections = editor.sections(song.id, automatic)
    val hasLyrics by produceState(false, song.id, mediaRevision) {
        value = findPlayerLyricsDocument(context, song) != null
    }
    val dark = GlasmioTheme.colors.isDark
    val ink = GlasmioTheme.colors.content
    val muted = GlasmioTheme.colors.secondaryContent
    val ground = if (dark) Color(0xFF1C1C1E) else Color(0xFFEEEDF5)
    val card = if (dark) Color(0xFF2C2C2E) else Color(0xFFFEFEFE)
    val playFill = if (dark) Color(0xFF3A3A3C) else Color(0xFFDADAE2)
    RegisterStatusBarMaskGround(list, rememberUpdatedState(ground))
    val date = remember(info.releaseDate, song.year, locale) {
        info.releaseDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
            ?: song.year.takeIf { it > 0 }?.toString()
    }
    val subtitle = remember(song, date) {
        listOfNotNull(song.artist.takeIf { song.artists.isNotEmpty() },
            song.album.takeUnless { song.albumTitleMissing }, date?.let { if (locale.language == "zh") it.toCharArray().joinToString("\u2060") else it }).joinToString(" · ")
    }

    val landscape = isPhoneLandscapeLayout()
    StarsScrollableBody(modifier.fillMaxSize().background(ground)) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = top + if (landscape) PhoneLandscapeCollectionBodyTop else
                TopChromeControlOffset + TopChromeControlHeight + 10.dp,
                bottom = bottom + 22.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "song-credits-header") {
                if (landscape) {
                    val artworkSide = (phoneLandscapeViewportHeight() * .42f).coerceIn(100.dp, 148.dp)
                    Row(Modifier.fillMaxWidth().padding(phoneLandscapePageSides(18.dp).contentPadding(0.dp))
                        .padding(bottom = 25.dp), horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Bottom) {
                        ListArtworkThumbnail(albumArtworkUri(song.albumId), Modifier.size(artworkSide), corner = 7.dp, pixels = 512)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text(song.title, color = ink, fontSize = 22.sp, lineHeight = 26.sp,
                                fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (subtitle.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(subtitle, color = muted, fontSize = 12.sp, lineHeight = 16.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(19.dp))
                            StarsPlaybackPill(shuffle = false, Modifier.width(188.dp).height(40.dp),
                                fill = playFill, ink = ink, iconSize = 19.dp, gap = 7.dp, labelSize = 16.sp, onClick = onPlay)
                        }
                    }
                } else Column(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ListArtworkThumbnail(albumArtworkUri(song.albumId),
                        Modifier.size(148.dp), corner = 7.dp, pixels = 512)
                    Spacer(Modifier.height(14.dp))
                    Text(song.title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center)
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(subtitle, Modifier.fillMaxWidth(.86f), color = muted, fontSize = 11.sp, lineHeight = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(14.dp))
                    StarsPlaybackPill(shuffle = false, Modifier.width(188.dp).height(40.dp),
                        fill = playFill, ink = ink, iconSize = 19.dp, gap = 7.dp, labelSize = 16.sp,
                        onClick = onPlay)
                    Spacer(Modifier.height(25.dp))
                }
            }
            if (hasLyrics) item(key = "song-credits-lyrics") {
                SongCreditsCard(card) {
                    Row(Modifier.fillMaxWidth().starsButtonAction(onClick = onLyrics)
                        .heightIn(min = 43.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        SfIcon("quote.bubble", null, size = 19.dp, tint = ink)
                        Spacer(Modifier.width(15.dp))
                        Text(stringResource(R.string.song_credits_view_lyrics), Modifier.weight(1f),
                            color = ink, fontSize = 14.sp)
                        SfIcon("chevron.right", null, size = 12.dp, tint = muted)
                    }
                }
            }
            sections.forEach { section ->
                item(key = "credit:" + section.id) {
                    CreditEditVisibility(editing || section.people.isNotEmpty()) {
                        Spacer(Modifier.height(if (landscape) 14.dp else 23.dp))
                        Row(Modifier.fillMaxWidth().padding(phoneLandscapePageSides(18.dp).contentPadding(11.dp)),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(section.displayTitle(), Modifier.weight(1f).semantics { heading() }, color = muted,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            AnimatedVisibility(editing && section.group == null && section.people.isEmpty(),
                                enter = fadeIn(tween(280)), exit = fadeOut(tween(280))) {
                                Text(stringResource(R.string.song_credit_remove_category),
                                    Modifier.starsButtonAction(enabled = editing, onClick = { editor.removeSection(section.id) }).padding(4.dp),
                                    color = Color(0xFFE84249), fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SongCreditsCard(card) {
                            CreditRosterPeople(section, song.id, editing, editAmount, editor, locale, card, ink, muted,
                                list, top, bottom) { person -> dialog = CreditRosterDialog.Person(section, person) }
                            CreditEditVisibility(editing) {
                                if (section.people.isNotEmpty()) CreditSeparator(muted)
                                CreditRosterAddRow(stringResource(R.string.song_credit_add_person), enabled = editing) {
                                    dialog = CreditRosterDialog.Person(section, null)
                                }
                            }
                        }
                    }
                }
            }
            item(key = "credit-add-category") {
                CreditEditVisibility(editing) {
                    Spacer(Modifier.height(if (landscape) 14.dp else 23.dp))
                    SongCreditsCard(card) {
                        CreditRosterAddRow(stringResource(R.string.song_credit_add_category), enabled = editing) { dialog = CreditRosterDialog.Category }
                    }
                }
            }
            val format = info.audioFormat
            val quality = format?.quality
            item(key = "song-credits-reset-quality") {
                CreditEditVisibility(editing) {
                    Spacer(Modifier.height(if (landscape) 14.dp else 23.dp))
                    SongCreditsCard(card) {
                        Row(Modifier.fillMaxWidth().starsButtonAction(enabled = editing, feedback = false, onClick = editor::resetPage)
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.song_credit_reset_page), Modifier.weight(1f),
                                color = if (dark) Color(0xFFFF6961) else Color(0xFFD71920),
                                fontSize = 15.sp, lineHeight = 20.sp)
                        }
                    }
                }
                if (format != null && quality != null) CreditEditVisibility(!editing) {
                    Spacer(Modifier.height(if (landscape) 14.dp else 23.dp))
                    SongCreditsHeading(stringResource(R.string.song_credits_audio_quality), muted)
                    Spacer(Modifier.height(8.dp))
                    SongCreditsCard(card) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(27.dp).clip(CircleShape).background(muted),
                                contentAlignment = Alignment.Center) {
                                Icon(painterResource(R.drawable.ic_playback_lossless), null,
                                    modifier = Modifier.size(17.dp), tint = Color.White)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(audioQualityName(quality), color = ink, fontSize = 14.sp)
                                val rate = remember(format.sampleRate, locale) { audioSampleRateKhz(format.sampleRate, locale) }
                                Text(stringResource(R.string.playback_quality_resolution, format.bits, rate, format.codec.label),
                                    color = muted, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    if (editing) dialog?.let { request -> CreditRosterEditorDialog(request, editor) { dialog = null } }
}

@Composable
private fun CreditEditVisibility(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(visible,
        enter = expandVertically(tween(280), expandFrom = Alignment.Top) + fadeIn(tween(280)),
        exit = shrinkVertically(tween(280), shrinkTowards = Alignment.Top) + fadeOut(tween(280))) {
        Column(content = content)
    }
}
@Composable
private fun SongCreditsHeading(title: String, muted: Color) {
    Box(Modifier.fillMaxWidth().padding(phoneLandscapePageSides(18.dp).contentPadding(11.dp))) {
        Text(title, Modifier.semantics { heading() }, color = muted, fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold)
    }
}
@Composable
private fun SongCreditsCard(ground: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(phoneLandscapePageSides(18.dp).contentPadding(0.dp))
        .clip(RoundedCornerShape(23.dp)).background(ground), content = content)
}
@Composable
private fun CreditSeparator(muted: Color, leading: Dp = 15.dp) {
    Box(Modifier.fillMaxWidth().padding(start = leading, end = 15.dp).height(.8.dp).background(muted.copy(alpha = .20f)))
}
