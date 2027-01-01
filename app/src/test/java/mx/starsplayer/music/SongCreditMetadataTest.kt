package mx.starsplayer.music

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SongCreditMetadataTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun n(value: Int, little: Boolean = false) = ByteBuffer.allocate(4)
        .order(if (little) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN).putInt(value).array()
    private fun atom(name: String, payload: ByteArray) =
        n(8 + payload.size) + name.toByteArray(Charsets.ISO_8859_1) + payload
    private fun data(value: String) = atom("data", n(1) + n(0) + value.toByteArray())
    private fun freeform(key: String, value: String) = atom("----", atom("mean", n(0) + "com.apple.iTunes".toByteArray()) +
        atom("name", n(0) + key.toByteArray()) + data(value))
    private fun read(bytes: ByteArray): List<SongCredit> {
        val file = tmp.newFile()
        file.writeBytes(bytes)
        return Files.newByteChannel(file.toPath()).use(::readEmbeddedSongCredits)
    }

    private fun readCatalog(bytes: ByteArray): CatalogTextTags {
        val file = tmp.newFile()
        file.writeBytes(bytes)
        return Files.newByteChannel(file.toPath()).use(::readEmbeddedCatalogTags)
    }

    @Test fun mp4PlaylistIdIsActualUnsignedReleaseIdentity() {
        val releaseData = atom("data", n(21) + n(0) + ByteBuffer.allocate(8).putLong(6774674834L).array())
        val table = atom("\u00a9alb", data("Release")) + atom("aART", data("Artist")) + atom("plID", releaseData)
        val file = tmp.newFile()
        file.writeBytes(atom("moov", atom("ilst", table)))
        assertEquals(CatalogAlbumEvidence("Release", "Artist", 6774674834L),
            Files.newByteChannel(file.toPath()).use(::readEmbeddedAlbumEvidence))
    }

    @Test fun readsCanonicalMp4DisplayTagsAndDoesNotUseSortOrPersonnelAliases() {
        val table = atom("\u00a9nam", data("Actual title")) + atom("\u00a9alb", data("Actual album")) +
            atom("\u00a9ART", data("Singer")) + atom("aART", data("Album artist")) +
            atom("soar", data("Sort alias")) + freeform("ARTISTS", "Alternative alias") +
            freeform("PERFORMER", "Other performer")
        assertEquals(CatalogTextTags("Actual title", "Actual album", "Singer", "Album artist"),
            readCatalog(atom("moov", atom("udta", atom("meta", n(0) + atom("ilst", table))))))
    }

    @Test fun repeatedVorbisArtistsAndCanonicalDisplayTagsAreAvailableWithoutAndroid() {
        val fields = listOf("title=Actual title", "ALBUM=Actual album", "ARTIST=First",
            "ARTIST=Second", "album_artist=Album artist", "SORT_ARTIST=Sort alias")
        val comments = n(0, true) + n(fields.size, true) + fields.fold(ByteArray(0)) { acc, value ->
            acc + n(value.toByteArray().size, true) + value.toByteArray()
        }
        val file = "fLaC".toByteArray() + byteArrayOf(0x84.toByte()) + n(comments.size).copyOfRange(1,4) + comments
        assertEquals(CatalogTextTags("Actual title", "Actual album", "First\u0000Second", "Album artist"),
            readCatalog(file))
    }

    @Test fun id3v23UsesOfficialDisplayFramesRatherThanFilename() {
        fun frame(name: String, value: String): ByteArray {
            val body = byteArrayOf(3) + value.toByteArray()
            return name.toByteArray() + n(body.size) + byteArrayOf(0,0) + body
        }
        val payload = frame("TIT2", "Actual title") + frame("TALB", "Actual album") +
            frame("TPE1", "Singer") + frame("TPE2", "Album artist") + frame("TSOP", "Sort alias")
        val size = payload.size
        val synchsafe = byteArrayOf((size shr 21).toByte(), (size shr 14 and 127).toByte(),
            (size shr 7 and 127).toByte(), (size and 127).toByte())
        val file = "ID3".toByteArray() + byteArrayOf(3,0,0) + synchsafe + payload
        assertEquals(CatalogTextTags("Actual title", "Actual album", "Singer", "Album artist"), readCatalog(file))
    }

    @Test fun itunesComposerAndFreeformLyricistAreExplicitAndLyricsAreNotCredits() {
        val table = atom("\u00a9ART", data("Singer")) + atom("\u00a9wrt", data("Composer")) +
            freeform("LYRICIST", "Writer") + freeform("PRODUCER", "Producer") + atom("\u00a9lyr", data("words"))
        val file = atom("ftyp", "M4A ".toByteArray()) + atom("mdat", ByteArray(30)) +
            atom("moov", atom("udta", atom("meta", n(0) + atom("ilst", table))))
        assertEquals(listOf(
            SongCredit("Singer", SongCreditRole.Artist),
            SongCredit("Composer", SongCreditRole.Composer),
            SongCredit("Writer", SongCreditRole.Lyricist),
            SongCredit("Producer", SongCreditRole.Producer),
        ), read(file))
    }

    @Test fun repeatedVorbisCommentsRetainEachWriterAndIgnoreAlbumArtist() {
        val fields = listOf("ARTIST=Singer", "ALBUMARTIST=Album", "LYRICIST=One", "LYRICIST=Two", "COMPOSER=Music", "PRODUCER=Producer")
        val comments = n(0, true) + n(fields.size, true) + fields.fold(ByteArray(0)) { acc, value ->
            acc + n(value.toByteArray().size, true) + value.toByteArray()
        }
        val payload = "fLaC".toByteArray() + byteArrayOf(0x84.toByte()) + n(comments.size).copyOfRange(1,4) + comments
        assertEquals(listOf(
            SongCredit("Singer", SongCreditRole.Artist),
            SongCredit("One", SongCreditRole.Lyricist),
            SongCredit("Two", SongCreditRole.Lyricist),
            SongCredit("Music", SongCreditRole.Composer),
            SongCredit("Producer", SongCreditRole.Producer)
        ), read(payload))
    }

    @Test fun id3ComposerLyricistAndInvolvedPeopleDoNotInventAWriter() {
        fun frame(name:String, value:String):ByteArray {
            val body=byteArrayOf(3)+value.toByteArray()
            return name.toByteArray()+n(body.size)+byteArrayOf(0,0)+body
        }
        val payload = frame("TPE1","Singer") + frame("TCOM","Composer") + frame("TEXT","Lyricist") +
            frame("TIPL","Producer\u0000Producer Name")
        val size=payload.size
        val synchsafe=byteArrayOf((size shr 21).toByte(), (size shr 14 and 127).toByte(),
            (size shr 7 and 127).toByte(), (size and 127).toByte())
        val tagged="ID3".toByteArray()+byteArrayOf(3,0,0)+synchsafe+payload
        assertEquals(listOf(
            SongCredit("Singer",SongCreditRole.Artist),SongCredit("Composer",SongCreditRole.Composer),
            SongCredit("Lyricist",SongCreditRole.Lyricist),SongCredit("Producer Name",SongCreditRole.Producer)
        ),read(tagged))
    }

    @Test fun explicitSortArtistAliasMergesPerformerIntoRealDisplayArtist() {
        val artist = "\u963FYueYue"
        val table = atom("\u00a9ART", data(artist)) + freeform("PERFORMER", "YueYue") +
            atom("soar", data("YueYue")) + atom("soaa", data("Other Alias")) +
            atom("\u00a9wrt", data("Composer")) + atom("soco", data("Composer Sort"))
        val song = DeviceSong(2306L, "Song", listOf(artist), 2000L, 1L, "Album", composer = "Composer")
        val actual = mergeSongCredits(song, read(atom("moov", atom("ilst", table))))
        assertEquals(listOf(SongCredit(artist, SongCreditRole.Performer), SongCredit("Composer", SongCreditRole.Composer)), actual)
    }

    @Test fun sortNamesNeverIntroducePeopleOrMergeAmbiguousArtists() {
        val artists = atom("\u00a9ART", data("First;Second"))
        val table = artists + freeform("PERFORMER", "Alias") + atom("soar", data("Alias")) + atom("soco", data("SortOnly"))
        val actual = read(atom("moov", atom("ilst", table)))
        assertEquals(listOf(SongCredit("First", SongCreditRole.Artist), SongCredit("Second", SongCreditRole.Artist),
            SongCredit("Alias", SongCreditRole.Performer)), actual)
        assertEquals(emptyList<SongCredit>(), read(atom("moov", atom("ilst", atom("soar", data("SortOnly"))))))
    }

    @Test fun primaryDisplayArtistsAndComposerDoNotAppendSecondaryOrIndexedSortNames() {
        val artist = "\u77e5\u66f4\u9e1f"
        val table = freeform("ARTISTS", "Robin;Unexpected alias") +
            atom("soar", data("Robin, HOYO-MiX")) +
            atom("\u00a9ART", data("$artist, HOYO-MiX")) +
            atom("\u00a9wrt", data("Actual composer")) + atom("soco", data("Composer sort")) +
            freeform("LYRICIST", "Real writer") + freeform("PRODUCER", "Real producer")
        val song = DeviceSong(4151L, "Song", listOf("Robin", "HOYO-MiX", "Index alias"),
            2000L, 1L, "Album", composer = "Composer sort")
        val actual = mergeSongCredits(song, read(atom("moov", atom("ilst", table))))
        assertEquals(listOf(
            SongCredit(artist, SongCreditRole.Artist),
            SongCredit("HOYO-MiX", SongCreditRole.Artist),
            SongCredit("Actual composer", SongCreditRole.Composer),
            SongCredit("Real writer", SongCreditRole.Lyricist),
            SongCredit("Real producer", SongCreditRole.Producer),
        ), actual)
    }

    @Test fun secondaryArtistFieldIsNeverUsedEvenWhenPrimaryArtistIsMissing() {
        val table = freeform("ARTISTS", "First;Second") + atom("soar", data("Sort only"))
        assertEquals(emptyList<SongCredit>(), read(atom("moov", atom("ilst", table))))
        assertEquals("", readCatalog(atom("moov", atom("ilst", table))).artist)
        val primary = atom("\u00a9ART", data("First")) + atom("\u00a9ART", data("Second"))
        assertEquals(listOf(SongCredit("First", SongCreditRole.Artist),
            SongCredit("Second", SongCreditRole.Artist)),
            read(atom("moov", atom("ilst", primary + freeform("ARTISTS", "Other alias")))))
    }

    @Test fun completedVorbisCommentWithoutPrimaryArtistIsAuthoritativelyEmpty() {
        val fields = listOf("TITLE=Song (feat. Guest)", "ARTISTS=Alternate artist", "SORT_ARTIST=Sort name", "ALBUMARTIST=Album artist", "PERFORMER=Other performer")
        val comments = n(0, true) + n(fields.size, true) + fields.fold(ByteArray(0)) { acc, value ->
            acc + n(value.toByteArray().size, true) + value.toByteArray()
        }
        val file = "fLaC".toByteArray() + byteArrayOf(0x84.toByte()) + n(comments.size).copyOfRange(1,4) + comments
        assertEquals("", readCatalog(file).artist)
        assertEquals("", readCatalog(file).album)
        assertEquals("Album artist", readCatalog(file).albumArtist)
        assertNull(readCatalog("unsupported data".toByteArray()).artist)
        assertNull(readCatalog("unsupported data".toByteArray()).album)
        assertNull(readCatalog(file.copyOf(file.size - 1)).artist)
        assertNull(readCatalog(file.copyOf(file.size - 1)).album)
    }

    @Test fun flacWithLegacyId3PrefixUsesOnlyNativePrimaryArtistAndAlbum() {
        fun frame(key: String, value: String): ByteArray {
            val body = byteArrayOf(3) + value.toByteArray()
            return key.toByteArray() + n(body.size) + byteArrayOf(0,0) + body
        }
        val obsolete = frame("TPE1", "Legacy Artist") + frame("TALB", "Legacy Album")
        val prefix = "ID3".toByteArray() + byteArrayOf(3,0,0) + n(obsolete.size) + obsolete
        val fields = listOf("TITLE=Song", "ARTIST=Native Artist")
        val comments = n(0, true) + n(fields.size, true) + fields.fold(ByteArray(0)) { acc, value ->
            acc + n(value.toByteArray().size, true) + value.toByteArray()
        }
        val file = prefix + "fLaC".toByteArray() + byteArrayOf(0x84.toByte()) + n(comments.size).copyOfRange(1,4) + comments
        assertEquals("Native Artist", readCatalog(file).artist)
        assertEquals("", readCatalog(file).album)
        assertEquals(listOf(SongCredit("Native Artist", SongCreditRole.Artist)), read(file))
        assertNull(songCreditRole("ARTISTS"))
    }

    @Test fun explicitSeparateRoleIsPreservedWithoutReintroducingIndexAliases() {
        val song = DeviceSong(4152L, "Song", listOf("Localized artist", "Sort spelling"),
            2000L, 1L, "Album", composer = "Fallback")
        val actual = mergeSongCredits(song, listOf(
            SongCredit("Localized artist", SongCreditRole.Artist),
            SongCredit("Another performer", SongCreditRole.Performer),
            SongCredit("Actual composer", SongCreditRole.Composer),
        ))
        assertEquals(listOf(
            SongCredit("Localized artist", SongCreditRole.Artist),
            SongCredit("Another performer", SongCreditRole.Performer),
            SongCredit("Actual composer", SongCreditRole.Composer),
        ), actual)
    }

    @Test fun actualIndexedArtistsExpandMatchingCombinedTagsWithoutDuplicates() {
        val song = DeviceSong(4111L, "Song", listOf("HOYO-MiX", "MIREI"), 2000L, 1L, "Album",
            composer = "Wen & Ruby Qu")
        val raw = listOf(
            SongCredit("HOYO-MiX", SongCreditRole.Artist),
            SongCredit("MIREI", SongCreditRole.Artist),
            SongCredit("HOYO-MiX, MIREI", SongCreditRole.Artist),
            SongCredit("HOYO-MiX & MIREI", SongCreditRole.Performer),
            SongCredit("Wen & Ruby Qu", SongCreditRole.Composer),
            SongCredit("Wen/Ruby Qu", SongCreditRole.Lyricist),
            SongCredit("Wen/Ruby Qu", SongCreditRole.Songwriter),
        )
        val result = mergeSongCredits(song, raw)
        assertEquals(listOf(SongCredit("HOYO-MiX", SongCreditRole.Performer),
            SongCredit("MIREI", SongCreditRole.Performer)), result.filter { it.role.group == SongCreditGroup.Performers })
        assertEquals(listOf("Wen", "Ruby Qu"), result.filter { it.role == SongCreditRole.Composer }.map { it.name })
        assertEquals(listOf("Wen", "Ruby Qu"), result.filter { it.role == SongCreditRole.Lyricist }.map { it.name })
        assertEquals(8, result.size)
    }

    @Test fun explicitSongwritersSplitButUnfamiliarCompositePerformersDoNot() {
        val song = DeviceSong(4112L, "Song", listOf("Artist"), 2000L, 1L, "Album", composer = "Band & Group")
        val result = mergeSongCredits(song, listOf(
            SongCredit("Artist", SongCreditRole.Artist),
            SongCredit("Band & Group", SongCreditRole.Composer),
            SongCredit("Other & Person", SongCreditRole.Performer),
        ))
        assertEquals(listOf("Band", "Group"), result.filter { it.role == SongCreditRole.Composer }.map { it.name })
        assertEquals(listOf("Other & Person"), result.filter { it.role == SongCreditRole.Performer }.map { it.name })
    }

    @Test fun artistIndexDoesNotClaimVocalsAndComposerIndexIsFallback() {
        val song=DeviceSong(123L,"Song (feat. Guess)",listOf("Singer"),2000L,1L,"Album",composer="Fallback")
        val indexOnly=mergeSongCredits(song,emptyList())
        assertEquals(listOf(SongCredit("Singer",SongCreditRole.Artist),SongCredit("Fallback",SongCreditRole.Composer)), indexOnly)
        val actual=mergeSongCredits(song,listOf(SongCredit("Singer",SongCreditRole.Vocalist),SongCredit("Actual",SongCreditRole.Composer)))
        assertEquals(listOf(SongCredit("Singer",SongCreditRole.Vocalist),SongCredit("Actual",SongCreditRole.Composer)),actual)
        assertFalse(actual.any { it.name=="Guess" })
    }

    @Test fun orderedSortArtistListLocalizesOneCorroboratedAlias() {
        val display = "\u77e5\u66f4\u9e1f"
        val table = atom("\u00a9ART", data("$display, HOYO-MiX, Chevy")) +
            freeform("ARTISTS", "Robin") + freeform("PERFORMER", "Robin, HOYO-MiX & Chevy") +
            atom("soar", data("Robin, HOYO-MiX & Chevy"))
        val song = DeviceSong(4150L, "Song", listOf(display, "HOYO-MiX", "Chevy"), 2000L, 1L, "Album")
        val credits = mergeSongCredits(song, read(atom("moov", atom("ilst", table))))
        assertEquals(listOf(display, "HOYO-MiX", "Chevy").toSet(), credits.map { it.name }.toSet())
        assertEquals(3, credits.size)
        assertEquals(setOf(SongCreditRole.Performer), credits.map { it.role }.toSet())
    }
}
