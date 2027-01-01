package mx.starsplayer.music

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class SongCreditGroup { Performers, Composition, Production }
internal enum class SongCreditRole(val group: SongCreditGroup) {
    Artist(SongCreditGroup.Performers), Performer(SongCreditGroup.Performers),
    Vocalist(SongCreditGroup.Performers), Harmony(SongCreditGroup.Performers), Conductor(SongCreditGroup.Performers),
    Composer(SongCreditGroup.Composition), Lyricist(SongCreditGroup.Composition),
    Songwriter(SongCreditGroup.Composition), Arranger(SongCreditGroup.Composition),
    Producer(SongCreditGroup.Production), Engineer(SongCreditGroup.Production),
    Mixer(SongCreditGroup.Production), MasteringEngineer(SongCreditGroup.Production),
    Remixer(SongCreditGroup.Production), Other(SongCreditGroup.Production),
}
internal data class SongCredit(val name: String, val role: SongCreditRole, val explicitRole: String? = null)
internal data class SongCreditsData(val credits: List<SongCredit>, val releaseDate: LocalDate? = null, val audioFormat: SourceAudioFormat? = null)

internal fun songCreditRole(key: String): SongCreditRole? = when (
    key.trim().uppercase(Locale.ROOT).replace(Regex("[ _-]+"), "")
) {
    "ARTIST" -> SongCreditRole.Artist
    "PERFORMER", "PERFORMERS", "MUSICIAN", "MUSICIANS", "INSTRUMENTALIST" -> SongCreditRole.Performer
    "VOCAL", "VOCALS", "VOCALIST", "VOCALISTS", "SINGER", "SINGERS", "LEADVOCALS", "\u6F14\u5531", "\u6B4C\u624B" -> SongCreditRole.Vocalist
    "BACKINGVOCALS", "HARMONY", "HARMONYVOCALS", "\u548C\u58F0" -> SongCreditRole.Harmony
    "COMPOSER", "COMPOSERS", "MUSICBY", "\u4F5C\u66F2" -> SongCreditRole.Composer
    "LYRICIST", "LYRICISTS", "LYRICSBY", "TEXTWRITER", "\u4F5C\u8BCD" -> SongCreditRole.Lyricist
    "SONGWRITER", "SONGWRITERS", "WRITER", "WRITERS", "AUTHOR", "AUTHORS" -> SongCreditRole.Songwriter
    "ARRANGER", "ARRANGEMENT", "\u7F16\u66F2" -> SongCreditRole.Arranger
    "PRODUCER", "PRODUCERS", "EXECUTIVEPRODUCER", "PRODUCTION", "\u5236\u4F5C\u4EBA" -> SongCreditRole.Producer
    "ENGINEER", "RECORDINGENGINEER", "SOUNDENGINEER", "AUDIOENGINEER", "\u5F55\u97F3" -> SongCreditRole.Engineer
    "MIXER", "MIXENGINEER", "MIXINGENGINEER", "MIXEDBY", "DJMIXER", "\u6DF7\u97F3" -> SongCreditRole.Mixer
    "MASTERING", "MASTERINGENGINEER", "MASTEREDBY", "\u6BCD\u5E26" -> SongCreditRole.MasteringEngineer
    "REMIXER", "REMIXEDBY" -> SongCreditRole.Remixer
    else -> null
}
private fun creditNames(value: String): List<String> =
    value.split(';', '\u0000', '\uFF1B', '\u3001', '\n').mapNotNull(::knownMusicMetadata)
private fun MutableList<SongCredit>.addCredit(role: SongCreditRole, names: String, explicit: String? = null) {
    creditNames(names).forEach { add(SongCredit(it, role, explicit)) }
}
private class CreditCollector(private val collectCatalog: Boolean = false) : ArrayList<SongCredit>() {
    var catalogReleaseId: Long? = null
    private var title: String? = null
    private var album: String? = null
    private var albumArtist: String? = null
    private val trackArtists = linkedSetOf<String>()
    var catalogArtistReadComplete = false

    fun catalogTag(key: String, value: String) {
        if (!collectCatalog) return
        val text = value.trim().takeIf(String::isNotBlank) ?: return
        when (key) {
            "TITLE" -> if (title == null) title = text
            "ALBUM" -> if (album == null) album = text
            "ALBUMARTIST" -> if (albumArtist == null) albumArtist = text
            "ARTIST" -> trackArtists += text
        }
    }

    fun catalogTags(): CatalogTextTags = CatalogTextTags(
        title, album ?: if (catalogArtistReadComplete) "" else null,
        trackArtists.takeIf { it.isNotEmpty() }?.joinToString("\u0000")
            ?: if (catalogArtistReadComplete) "" else null,
        albumArtist,
    )

    val artistSortNames = mutableListOf<String>()
    val composerSortNames = mutableListOf<String>()
    // Sort metadata can unify an existing non-artist credit with its canonical
    // spelling; it cannot add or rename a primary ARTIST identity.
    fun creditNamesWithAliases(): List<SongCredit> {
        val primary = toList()
        fun alias(role: SongCreditRole, sortNames: List<String>): Pair<String, String>? {
            val names = primary.filter { it.role == role }.map { it.name }.distinctBy { it.lowercase(Locale.ROOT) }
            val aliases = sortNames.distinctBy { it.lowercase(Locale.ROOT) }
            return if (names.size == 1 && aliases.size == 1 && !names[0].equals(aliases[0], true))
                aliases[0] to names[0] else null
        }
        val performerAlias = alias(SongCreditRole.Artist, artistSortNames)
        val composerAlias = alias(SongCreditRole.Composer, composerSortNames)
        // One localized display name can differ in an otherwise identical
        // ordered artist list. The explicit sort list confirms that alias,
        // rather than creating an additional credited person.
        val sortParts = artistSortNames.distinctBy { it.creditIdentity() }.singleOrNull()
            ?.let(::candidateCreditParts).orEmpty()
        val canonicalLists = primary.filter { it.role == SongCreditRole.Artist }
            .map { candidateCreditParts(it.name) }.filter { parts ->
                parts.size > 1 && parts.size == sortParts.size &&
                    parts.indices.count { !parts[it].equals(sortParts[it], true) } == 1
            }.distinctBy { it.map(String::creditIdentity) }
        val canonical = canonicalLists.singleOrNull()
        val localizedAlias = canonical?.let { parts ->
            val i = parts.indices.single { !parts[it].equals(sortParts[it], true) }
            sortParts[i] to parts[i]
        }
        return primary.map { credit ->
            if (credit.role == SongCreditRole.Artist) return@map credit
            if (credit.role.group == SongCreditGroup.Performers && localizedAlias != null) {
                val parts = candidateCreditParts(credit.name)
                if (parts.size == sortParts.size && parts.indices.all { parts[it].equals(sortParts[it], true) })
                    return@map credit.copy(name = canonical!!.joinToString(", "))
                if (credit.name.equals(localizedAlias.first, true))
                    return@map credit.copy(name = localizedAlias.second)
            }
            val a = when (credit.role.group) {
                SongCreditGroup.Performers -> performerAlias
                SongCreditGroup.Composition -> composerAlias
                SongCreditGroup.Production -> null
            }
            if (a != null && credit.name.equals(a.first, true)) credit.copy(name = a.second) else credit
        }.distinctBy { Triple(it.name.lowercase(Locale.ROOT), it.role, it.explicitRole) }
    }
}
private fun MutableList<SongCredit>.addTag(key: String, value: String) {
    val normalized = key.trim().uppercase(Locale.ROOT).replace(Regex("[ _-]+"), "")
    if (this is CreditCollector) catalogTag(normalized, value)
    if (this is CreditCollector) when (normalized) {
        "ARTISTS" -> return
        "ARTISTSORT", "SORTARTIST", "ARTISTSORTORDER" -> { artistSortNames += creditNames(value); return }
        "COMPOSERSORT", "SORTCOMPOSER", "COMPOSERSORTORDER" -> { composerSortNames += creditNames(value); return }
    }
    songCreditRole(key)?.let { addCredit(it, value) }
}

/** Soft separators are ambiguous in isolation: a band might itself have "&" in its name.
 * Resolve a compound artist only against the actual independently indexed artist names.
 * For writers, require two differently delimited tags or individually explicit matching names. */
private val sharedCreditSeparators = Regex("\\s*,\\s*|\\s*\\uFF0C\\s*|\\s+&\\s+|\\s*/\\s*|\\s*\\u3001\\s*")
private val explicitCompositionSeparators = Regex("\\s+&\\s+|\\s*/\\s*")
private fun candidateCreditParts(value: String): List<String> =
    value.split(sharedCreditSeparators).mapNotNull(::knownMusicMetadata)
private fun String.creditIdentity(): String = lowercase(Locale.ROOT)
private fun List<String>.creditIdentitySet(): Set<String> = map { it.creditIdentity() }.toSet()

private fun expandCreditNames(song: DeviceSong, embedded: List<SongCredit>): List<SongCredit> {
    val indexedArtists = song.artists.mapNotNull(::knownMusicMetadata).distinctBy { it.creditIdentity() }
    val indexedByName = indexedArtists.associateBy { it.creditIdentity() }
    val primaryArtists = embedded.filter { it.role == SongCreditRole.Artist }.flatMap { credit ->
        val name = credit.name
        val parts = candidateCreditParts(name)
        when {
            name.creditIdentity() in indexedByName -> listOf(name)
            parts.size > 1 && parts.all { it.creditIdentity() in indexedByName } -> parts
            // Same display-field splitting as the library, even if the
            // OS index is stale or includes localized sort spellings.
            else -> splitArtists(name).ifEmpty { listOf(name) }
        }
    }
    val artists = primaryArtists.ifEmpty { indexedArtists }.distinctBy { it.creditIdentity() }
    val artistsByName = artists.associateBy { it.creditIdentity() }
    val compositionValues = (embedded.filter { it.role.group == SongCreditGroup.Composition }.map { it.name } +
        if (embedded.none { it.role == SongCreditRole.Composer }) creditNames(song.composer) else emptyList())
        .distinctBy { it.creditIdentity() }
    val compositionCandidates = compositionValues.associateWith(::candidateCreditParts)
    return embedded.flatMap { credit ->
        val parts = candidateCreditParts(credit.name)
        val expanded = when {
            credit.role.group == SongCreditGroup.Performers -> {
                val exact = artistsByName[credit.name.creditIdentity()]
                if (exact != null) listOf(exact)
                else if (parts.size > 1 && parts.all { it.creditIdentity() in artistsByName })
                    parts.map { artistsByName.getValue(it.creditIdentity()) }
                else listOf(credit.name)
            }
            credit.role.group == SongCreditGroup.Composition && explicitCompositionSeparators.containsMatchIn(credit.name) ->
                credit.name.split(explicitCompositionSeparators).mapNotNull(::knownMusicMetadata)
            credit.role.group == SongCreditGroup.Composition && parts.size > 1 -> {
                val identitySet = parts.creditIdentitySet()
                val confirmed = parts.all { part -> compositionValues.any { it.equals(part, true) } } ||
                    compositionCandidates.any { (other, otherParts) ->
                        !other.equals(credit.name, true) && otherParts.size > 1 &&
                            otherParts.creditIdentitySet() == identitySet
                    }
                if (confirmed) parts else listOf(credit.name)
            }
            else -> listOf(credit.name)
        }
        expanded.map { credit.copy(name = it) }
    }
}

/** The index artist/composer values are fallbacks only; don't infer performance type or roles. */
internal fun mergeSongCredits(song: DeviceSong, embedded: List<SongCredit>): List<SongCredit> {
    val explicit = expandCreditNames(song, embedded)
    val indexedComposer = if (embedded.none { it.role == SongCreditRole.Composer }) {
        val raw = buildList { addCredit(SongCreditRole.Composer, song.composer) }
        expandCreditNames(song, embedded + raw).filter { it.role == SongCreditRole.Composer }
    } else emptyList()
    return buildList {
        addAll(explicit)
        val explicitPerformers = explicit.filter { it.role.group == SongCreditGroup.Performers }
            .map { it.name.creditIdentity() }.toSet()
        // The index is only a missing-field fallback. Appending it after a
        // successful embedded ARTIST read resurrects sort/translated names.
        if (embedded.none { it.role == SongCreditRole.Artist }) {
            song.artists.mapNotNull(::knownMusicMetadata).filter { it.creditIdentity() !in explicitPerformers }
                .forEach { add(SongCredit(it, SongCreditRole.Artist)) }
        }
        addAll(indexedComposer)
    }.filter { item ->
        item.role != SongCreditRole.Artist || explicit.none {
            it.role != SongCreditRole.Artist && it.role.group == SongCreditGroup.Performers && it.name.equals(item.name, true)
        }
    }.distinctBy { Triple(it.name.creditIdentity(), it.role, it.explicitRole?.creditIdentity()) }
        .sortedBy { it.role.group.ordinal * 100 + it.role.ordinal }
}

internal suspend fun loadSongCredits(context: Context, song: DeviceSong, mediaRevision: Int = 0): SongCreditsData =
    withContext(Dispatchers.IO) {
        var embedded = emptyList<SongCredit>()
        var date: LocalDate? = null
        val audioKey = song.sourceAudioKey(mediaRevision)
        var audio = sourceAudioHeaders.get(audioKey)?.format
        try {
            context.contentResolver.openFileDescriptor(playerMediaUri(song.id), "r")?.let { fd ->
                ParcelFileDescriptor.AutoCloseInputStream(fd).use { stream ->
                    embedded = runCatching { readEmbeddedSongCredits(stream.channel) }.getOrDefault(emptyList())
                    date = runCatching { readEmbeddedReleaseDate(stream.channel) }.getOrNull()
                    if (audio == null) audio = sourceAudioHeaders.load(audioKey) {
                        runCatching { CheckedSourceAudio(readSourceAudioFormat(stream.channel)) }.getOrNull()
                    }?.format
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Missing source still leaves index credits. */ }
        SongCreditsData(mergeSongCredits(song, embedded), date, audio)
    }

private const val CreditTagLimit = 2 * 1024 * 1024
private class CreditInput(private val channel: SeekableByteChannel) {
    val length = channel.size()
    var budget = 8192
    fun read(pos: Long, count: Int): ByteArray? {
        if (pos < 0 || count !in 0..CreditTagLimit || pos > length - count || budget-- <= 0) return null
        val buffer = ByteBuffer.allocate(count)
        channel.position(pos)
        while (buffer.hasRemaining()) if (channel.read(buffer) <= 0) return null
        return buffer.array()
    }
}
private fun ByteArray.tagAt(start: Int, count: Int): String =
    if (start < 0 || start > size - count) "" else String(this, start, count, Charsets.ISO_8859_1)
private fun ByteArray.numAt(start: Int, count: Int, little: Boolean = false, bits: Int = 8): Long? {
    if (start < 0 || start > size-count || count !in 1..8) return null
    var value = 0L
    for (i in 0 until count) {
        val b = this[start + if (little) count-i-1 else i].toInt() and ((1 shl bits)-1)
        value = (value shl bits) or b.toLong()
    }
    return value
}
private fun ByteArray.cleanText() = toString(Charsets.UTF_8).trim('\u0000','\uFEFF',' ','\r','\n','\t')
internal fun readEmbeddedSongCredits(channel: SeekableByteChannel): List<SongCredit> =
    collectEmbeddedMetadata(channel).creditNamesWithAliases()

/** Independent of MediaMetadataRetriever and the OEM MediaStore scanner. */
internal fun readEmbeddedCatalogTags(channel: SeekableByteChannel): CatalogTextTags =
    collectEmbeddedMetadata(channel, collectCatalog = true).catalogTags()

/** iTunes plID identifies the release, unlike MediaStore's mutable album row. */
internal fun readEmbeddedAlbumEvidence(channel: SeekableByteChannel): CatalogAlbumEvidence {
    val collector = collectEmbeddedMetadata(channel, collectCatalog = true)
    val tags = collector.catalogTags()
    return CatalogAlbumEvidence(tags.album?.takeIf(String::isNotBlank), tags.albumArtist, collector.catalogReleaseId)
}

private fun collectEmbeddedMetadata(channel: SeekableByteChannel, collectCatalog: Boolean = false): CreditCollector {
    val input = CreditInput(channel)
    val out = CreditCollector(collectCatalog)
    val header = input.read(0,minOf(12L,input.length).toInt()) ?: return out
    when {
        header.tagAt(0,3) == "ID3" -> {
            // A legacy ID3 prefix on FLAC is not a second artist roster.
            // Prefer native Vorbis comments exclusively for catalog metadata;
            // the obsolete prefix cannot manufacture additional artists/albums.
            val size = header.numAt(6,4,bits=7)
            if (size != null) {
                val offset = 10L + size + if (header[5].toInt() and 0x10 != 0 && header[3].toInt() == 4) 10L else 0L
                if (input.read(offset,4)?.tagAt(0,4) == "fLaC") {
                    if (!collectCatalog) {
                        val legacy = CreditCollector(false)
                        readId3Credits(input,0,input.length,legacy)
                        // Retain independent non-artist personnel from the
                        // prefix, without merging its artist roster or aliases.
                        out.addAll(legacy.creditNamesWithAliases().filter { it.role != SongCreditRole.Artist })
                    }
                    readFlacCredits(input,out,offset)
                    return out
                }
            }
            readId3Credits(input,0,input.length,out)
        }
        header.tagAt(0,4) == "fLaC" -> readFlacCredits(input,out)
        header.tagAt(0,4) == "OggS" -> readOggCredits(input,out)
        header.tagAt(0,4) == "RIFF" && header.tagAt(8,4) == "WAVE" -> readWaveCredits(input,out)
        header.tagAt(4,4) in setOf("ftyp","moov","mdat","free","wide","skip") -> readMp4Credits(input,0,input.length,0,out)
    }
    return out
}
private fun readVorbisCredits(data: ByteArray, offset: Int, out: MutableList<SongCredit>) {
    var pos = offset
    fun next(): Int? {
        val n = data.numAt(pos,4,little=true) ?: return null
        pos += 4
        return n.takeIf { it <= Int.MAX_VALUE }?.toInt()
    }
    val vendor = next() ?: return
    if (vendor > data.size-pos) return
    pos += vendor
    val count = next() ?: return
    if (count > 4096) return
    repeat(count) {
        val size = next() ?: return
        if (size > data.size-pos) return
        val text = String(data,pos,size,Charsets.UTF_8)
        if ('=' in text) out.addTag(text.substringBefore('='),text.substringAfter('='))
        pos += size
    }
    if (out is CreditCollector) out.catalogArtistReadComplete = true
}
private fun readFlacCredits(input: CreditInput, out: MutableList<SongCredit>, offset: Long = 0L) {
    var pos = offset + 4L
    repeat(128) {
        val h = input.read(pos,4) ?: return
        val size = h.numAt(1,3)?.toInt() ?: return
        pos += 4
        if (size > input.length-pos) return
        val flags = h[0].toInt() and 255
        if (flags and 127 == 4) {
            if (size <= CreditTagLimit) input.read(pos,size)?.let { readVorbisCredits(it,0,out) }
            return
        }
        pos += size
        if (flags and 128 != 0) {
            if (out is CreditCollector && flags and 127 != 4) out.catalogArtistReadComplete = true
            return
        }
    }
}
private fun readOggCredits(input: CreditInput, out: MutableList<SongCredit>) {
    var pos = 0L
    val packet = ByteArrayOutputStream()
    var serial: Long? = null
    repeat(128) {
        val h = input.read(pos,27) ?: return
        if (h.tagAt(0,4) != "OggS") return
        val s = h.numAt(14,4,little=true)
        if (serial == null) serial = s
        val segs = input.read(pos+27,h[26].toInt() and 255) ?: return
        pos += 27L+segs.size
        if (s != serial) { pos += segs.sumOf { it.toInt() and 255 }; return@repeat }
        for (part in segs) {
            val count = part.toInt() and 255
            if (count + packet.size() > CreditTagLimit) return
            packet.write(input.read(pos,count) ?: return)
            pos += count
            if (count < 255) {
                val b = packet.toByteArray()
                packet.reset()
                when {
                    b.tagAt(0,8) == "OpusTags" -> { readVorbisCredits(b,8,out); return }
                    b.tagAt(0,7) == "\u0003vorbis" -> { readVorbisCredits(b,7,out); return }
                }
            }
        }
    }
}
private data class CreditAtom(val kind: String,val payload: Long,val end: Long)
private fun CreditInput.atoms(start: Long,end: Long): Sequence<CreditAtom> = sequence {
    var pos = start
    repeat(4096) {
        if (pos > end-8) return@sequence
        val h = read(pos,8) ?: return@sequence
        val short = h.numAt(0,4) ?: return@sequence
        val hs = if(short==1L)16 else 8
        val size = when(short) {
            0L -> end-pos
            1L -> read(pos+8,8)?.numAt(0,8) ?: return@sequence
            else -> short
        }
        if (size < hs || size > end-pos) return@sequence
        yield(CreditAtom(h.tagAt(4,4),pos+hs,pos+size)); pos += size
    }
}
private fun CreditInput.atomText(atom: CreditAtom): String? {
    val size = atom.end-atom.payload
    if (size !in 9L..CreditTagLimit.toLong()) return null
    val flags = read(atom.payload,8)?.numAt(0,4)?.and(0xffffff) ?: return null
    if (flags !in setOf(0L,1L,2L)) return null
    return read(atom.payload+8,(size-8).toInt())?.toString(if(flags==2L)Charsets.UTF_16BE else Charsets.UTF_8)
        ?.trim('\u0000','\uFEFF',' ','\r','\n','\t')?.takeIf(String::isNotBlank)
}
private fun readMp4Credits(input: CreditInput,start: Long,end: Long,depth: Int,out: MutableList<SongCredit>) {
    if (depth>8) return
    for (atom in input.atoms(start,end)) {
        when(atom.kind) {
            "moov","udta","ilst" -> {
                if (atom.kind == "ilst") markCompleteMp4ArtistContainer(input, atom, out)
                readMp4Credits(input,atom.payload,atom.end,depth+1,out)
            }
            "meta" -> {
                val children = input.atoms(atom.payload+4,atom.end).toList()
                val keys = children.firstOrNull { it.kind=="keys" }?.let { a ->
                    val count = input.read(a.payload+4,4)?.numAt(0,4)?.toInt()?.coerceIn(0,4096) ?: 0
                    var index=a.payload+8
                    buildList {
                        repeat(count) {
                            val h=input.read(index,8) ?: return@buildList
                            val length=h.numAt(0,4) ?: return@buildList
                            if(length !in 8L..4096L || length>a.end-index) return@buildList
                            add(input.read(index+8,(length-8).toInt())?.cleanText().orEmpty())
                            index+=length
                        }
                    }
                }.orEmpty()
                for(child in children.filter { it.kind=="ilst" }) {
                    markCompleteMp4ArtistContainer(input, child, out)
                    readMp4Credits(input,child.payload,child.end,depth+1,out)
                    if(keys.isNotEmpty()) for(entry in input.atoms(child.payload,child.end)) {
                        val idx=entry.kind.fold(0) { acc,ch -> (acc shl 8) or ch.code }-1
                        val key=keys.getOrNull(idx)?.substringAfterLast('.') ?: continue
                        for(data in input.atoms(entry.payload,entry.end).filter { it.kind=="data" })
                            input.atomText(data)?.let { out.addTag(key,it) }
                    }
                }
            }
            "----" -> {
                val children=input.atoms(atom.payload,atom.end).toList()
                val key=children.firstOrNull { it.kind=="name" && it.end-it.payload in 5L..4096L }
                    ?.let { input.read(it.payload+4,(it.end-it.payload-4).toInt())?.cleanText() }
                if(key!=null) for(data in children.filter { it.kind=="data" }) input.atomText(data)?.let { out.addTag(key,it) }
            }
            "plID" -> if (out is CreditCollector) {
                for (data in input.atoms(atom.payload,atom.end).filter { it.kind=="data" }) {
                    val length = data.end - data.payload - 8
                    if (length in 1L..8L) {
                        input.read(data.payload+8,length.toInt())?.numAt(0,length.toInt())
                            ?.takeIf { it>0 }?.let { out.catalogReleaseId = it }
                    }
                }
            }
            "soar", "soco" -> {
                val aliasKey = if (atom.kind == "soar") "SORT_ARTIST" else "SORT_COMPOSER"
                for (data in input.atoms(atom.payload, atom.end).filter { it.kind == "data" })
                    input.atomText(data)?.let { out.addTag(aliasKey, it) }
            }
            else -> {
                val role=when(atom.kind) {
                    "\u00a9ART" -> SongCreditRole.Artist
                    "\u00a9wrt","\u00a9com" -> SongCreditRole.Composer
                    "\u00a9lyc" -> SongCreditRole.Lyricist
                    "\u00a9con" -> SongCreditRole.Conductor
                    "\u00a9prd" -> SongCreditRole.Producer
                    else -> null
                }
                val catalogKey = when (atom.kind) {
                    "\u00a9nam" -> "TITLE"
                    "\u00a9alb" -> "ALBUM"
                    "\u00a9ART" -> "ARTIST"
                    "aART" -> "ALBUMARTIST"
                    else -> null
                }
                if(role!=null || catalogKey!=null) for(data in input.atoms(atom.payload,atom.end).filter { it.kind=="data" })
                    input.atomText(data)?.let {
                        if (catalogKey != null && out is CreditCollector) out.catalogTag(catalogKey, it)
                        if (role != null) out.addCredit(role,it)
                    }
            }
        }
    }
}
private fun markCompleteMp4ArtistContainer(input: CreditInput, atom: CreditAtom, out: MutableList<SongCredit>) {
    if (out !is CreditCollector) return
    val entries = input.atoms(atom.payload, atom.end).toList()
    if (entries.lastOrNull()?.end == atom.end || atom.payload == atom.end) out.catalogArtistReadComplete = true
}
private fun readWaveCredits(input: CreditInput,out: MutableList<SongCredit>) {
    var pos=12L
    repeat(256) {
        if (pos == input.length) {
            if (out is CreditCollector) out.catalogArtistReadComplete = true
            return
        }
        val h=input.read(pos,8) ?: return
        val size=h.numAt(4,4,little=true) ?: return
        val start=pos+8
        if(size>input.length-start) return
        if(h.tagAt(0,4).equals("id3 ",true)) readId3Credits(input,start,start+size,out)
        if(h.tagAt(0,4)=="LIST" && size>=4 && input.read(start,4)?.tagAt(0,4)=="INFO") {
            var p=start+4
            while(p<=start+size-8) {
                val sub=input.read(p,8) ?: return
                val len=sub.numAt(4,4,little=true) ?: return
                if(len>start+size-p-8) return
                val role=when(sub.tagAt(0,4)) {
                    "IART" -> SongCreditRole.Artist
                    "IMUS" -> SongCreditRole.Composer
                    "IWRI" -> SongCreditRole.Songwriter
                    "IENG" -> SongCreditRole.Engineer
                    else -> null
                }
                val catalogKey = when (sub.tagAt(0,4)) {
                    "INAM" -> "TITLE"
                    "IPRD" -> "ALBUM"
                    "IART" -> "ARTIST"
                    else -> null
                }
                if((role!=null || catalogKey!=null) && len<=4096) input.read(p+8,len.toInt())?.cleanText()?.let {
                    if (catalogKey != null && out is CreditCollector) out.catalogTag(catalogKey, it)
                    if (role != null) out.addCredit(role,it)
                }
                p+=8+len+(len and 1L)
            }
        }
        pos=start+size+(size and 1L)
    }
}
private fun decodeId3Credit(frame: ByteArray): String? {
    if(frame.size<2) return null
    val charset=when(frame[0].toInt()) {
        0->Charsets.ISO_8859_1; 1->Charsets.UTF_16; 2->Charsets.UTF_16BE; 3->Charsets.UTF_8; else->return null
    }
    return String(frame,1,frame.size-1,charset).trim('\u0000','\uFEFF')
}
private fun unsyncCredits(bytes: ByteArray): ByteArray {
    val out=ByteArrayOutputStream(bytes.size)
    var i=0
    while(i<bytes.size) {
        val b=bytes[i++].toInt() and 255
        out.write(b)
        if(b==255 && i<bytes.size && bytes[i]==0.toByte()) i++
    }
    return out.toByteArray()
}
private fun readId3Credits(input: CreditInput,start: Long,end: Long,out: MutableList<SongCredit>) {
    val h=input.read(start,10) ?: return
    if(h.tagAt(0,3)!="ID3") return
    val version=h[3].toInt()
    val flags=h[5].toInt() and 255
    val size=h.numAt(6,4,bits=7)?.toInt() ?: return
    if(version !in 2..4 || size !in 0..CreditTagLimit || size>end-start-10) return
    if(version==2 && flags and 64!=0) return
    if (size == 0) {
        if (out is CreditCollector) out.catalogArtistReadComplete = true
        return
    }
    val bytes=input.read(start+10,size) ?: return
    val tag=if(version<4 && flags and 128!=0) unsyncCredits(bytes) else bytes
    var pos=if(version>=3 && flags and 64!=0) {
        val len=tag.numAt(0,4,bits=if(version==4)7 else 8) ?: return
        if(len>tag.size) return
        len.toInt()+if(version==3)4 else 0
    } else 0
    val hs=if(version==2)6 else 10
    val ns=if(version==2)3 else 4
    var artistFrameUnreadable = false
    while(pos<=tag.size-hs) {
        val name=tag.tagAt(pos,ns)
        if (name.all { it == '\u0000' } && (pos until tag.size).all { tag[it] == 0.toByte() }) {
            if (out is CreditCollector && !artistFrameUnreadable) out.catalogArtistReadComplete = true
            return
        }
        if(!name.all { it in 'A'..'Z' || it in '0'..'9' }) return
        val count=tag.numAt(pos+ns,if(version==2)3 else 4,bits=if(version==4)7 else 8) ?: return
        val payload=pos+hs
        if(count<1 || count>tag.size-payload) return
        val next=payload+count.toInt()
        val format=if(version>=3)tag[pos+9].toInt() and 255 else 0
        val blocked=if(version==4)0x4d else 0xe0
        val primaryArtistFrame = name in setOf("TPE1", "TP1", "TALB", "TAL")
        if (primaryArtistFrame && format and blocked != 0) artistFrameUnreadable = true
        if(format and blocked==0) {
            val role=when(name) {
                "TPE1","TP1"->SongCreditRole.Artist
                "TCOM","TCM"->SongCreditRole.Composer
                "TEXT","TXT"->SongCreditRole.Lyricist
                "TPE3","TP3"->SongCreditRole.Conductor
                "TPE4","TP4"->SongCreditRole.Remixer
                else->null
            }
            val catalogKey = when (name) {
                "TIT2","TT2" -> "TITLE"
                "TALB","TAL" -> "ALBUM"
                "TPE1","TP1" -> "ARTIST"
                "TPE2","TP2" -> "ALBUMARTIST"
                else -> null
            }
            if(role!=null || catalogKey!=null || name in setOf("TXXX","TXX","TIPL","IPLS","IPL","TMCL","TSOP","TSOC")) {
                val segment=tag.copyOfRange(payload,next)
                val decoded=decodeId3Credit(if(version==4 && (format and 2!=0 || flags and 128!=0))unsyncCredits(segment) else segment)
                if (primaryArtistFrame && decoded == null) artistFrameUnreadable = true
                if(decoded!=null) {
                    if (catalogKey!=null && out is CreditCollector) out.catalogTag(catalogKey, decoded)
                    if(role!=null) out.addCredit(role,decoded)
                    else if(catalogKey!=null) Unit
                    else if (name == "TSOP" || name == "TSOC") out.addTag(if (name == "TSOP") "SORT_ARTIST" else "SORT_COMPOSER", decoded)
                    else if(name=="TXXX" || name=="TXX") {
                        if('\u0000' in decoded) out.addTag(decoded.substringBefore('\u0000'),decoded.substringAfter('\u0000'))
                    } else {
                        val values=decoded.split('\u0000')
                        for(i in 0 until values.size-1 step 2) {
                            val explicit=values[i].trim().takeIf(String::isNotBlank) ?: continue
                            val recognized=songCreditRole(explicit)
                            if(recognized!=null) out.addCredit(recognized,values[i+1])
                            else out.addCredit(if(name=="TMCL")SongCreditRole.Performer else SongCreditRole.Other,values[i+1],explicit)
                        }
                    }
                }
            }
        }
        pos=next
    }
    if (pos <= tag.size && (pos until tag.size).all { tag[it] == 0.toByte() }) {
        if (out is CreditCollector && !artistFrameUnreadable) out.catalogArtistReadComplete = true
    }
}
