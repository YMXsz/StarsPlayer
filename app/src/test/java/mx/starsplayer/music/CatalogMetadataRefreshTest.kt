package mx.starsplayer.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogMetadataRefreshTest {
    private val labels = MissingMusicLabels("Unknown Song", "Unknown Artist", "Unknown Album")
    private val indexed = DeviceSong(7959, "The Blessing", listOf("YOASOBI"), 240_000, 17, "The Blessing - Single")
    private val stamp = CatalogMetadataStamp(100, 8192, 4, "/Music/track.m4a", 100_000, 8192)
    private fun row(
        track: DeviceSong = indexed,
        fileStamp: CatalogMetadataStamp = stamp,
        ambiguousTitle: Boolean = false,
        ambiguousAlbum: Boolean = false,
    ) = PendingCatalogMetadata(track, "track.m4a", fileStamp, ambiguousTitle, ambiguousAlbum)

    @Test fun fileTagsOverrideNormalLookingButStaleIndexedTitleAndAlbum() {
        val displayed = row().display(CatalogTextTags("\u795D\u798F", "\u795D\u798F - Single"), labels)
        assertEquals("\u795D\u798F", displayed.title)
        assertEquals("\u795D\u798F - Single", displayed.album)
        assertEquals(indexed.artists, displayed.artists)
        assertEquals(indexed.id, displayed.id)
        assertEquals(indexed.albumId, displayed.albumId)
        assertFalse(displayed.albumTitleMissing)
        assertEquals(listOf(displayed), rankHubSearch(HubCatalog(listOf(displayed)), "\u795D\u798F").tracks)
    }

    @Test fun modifiedFileInvalidatesCacheEvenWhenMediaStoreGenerationIsStale() {
        val edited = stamp.copy(fileModified = 102_345)
        assertFalse(stamp.indexedFileChanged)
        assertTrue(edited.indexedFileChanged)
        assertTrue(row(fileStamp = edited).needsImmediateRead)
        assertNotEquals(stamp.fingerprint("db-v1"), edited.fingerprint("db-v1"))
        assertNotEquals(edited.fingerprint("db-v1"), edited.copy(generation = 5).fingerprint("db-v1"))
        assertNotEquals(edited.fingerprint("db-v1"), edited.fingerprint("db-v2"))
        assertTrue(stamp.copy(fileSize = 8193).indexedFileChanged)
        assertNull(CatalogMetadataStamp(0, 0, 0, null, 0, 0).fingerprint("db-v1"))
        assertFalse(row().needsImmediateRead)
    }

    @Test fun absentTagsKeepReliableIndexValuesButNotFilenameFallbacks() {
        assertEquals(indexed, row().display(CatalogTextTags(null, null), labels).copy(missingLabels = indexed.missingLabels))
        val ambiguous = row(ambiguousTitle = true, ambiguousAlbum = true)
        assertTrue(ambiguous.needsImmediateRead)
        val empty = ambiguous.display(CatalogTextTags(null, null), labels)
        assertEquals(labels.song, empty.title)
        assertEquals(labels.album, empty.album)
        assertTrue(empty.albumTitleMissing)
        // A transient provider/file-open failure is different from a successfully
        // decoded missing tag; keep the indexed information available and retry later.
        assertEquals(indexed.title, ambiguous.display(null, labels).title)
    }

    @Test fun cacheRoundTripRetainsExplicitTitleAndNullableFields() {
        val tags = CatalogTextTags("Title | \u795D\u798F: Mix", null)
        assertEquals(tags, CatalogTextTags.decode(tags.encode()))
        assertEquals(CatalogTextTags(null, ""), CatalogTextTags.decode(CatalogTextTags(null, "").encode()))
        assertNull(CatalogTextTags.decode("invalid"))
    }

    @Test fun missingVendorArtistsReadActualTagsEvenWhenFileStampMatches() {
        val weak = indexed.copy(artists = listOf("<unknown>"))
        val candidate = row(track = weak)
        assertTrue(candidate.needsImmediateRead)
        val repaired = candidate.display(CatalogTextTags(null, null, "Lead\u0000Guest", "Album Artist"), labels)
        assertEquals(indexed.title, repaired.title)
        assertEquals(listOf("Lead", "Guest"), repaired.artists)
        assertEquals("Album Artist", repaired.albumArtist)
        assertEquals(repaired, rankHubSearch(HubCatalog(listOf(repaired)), "Lead").tracks.single())
    }

    @Test fun corruptedProviderArtistRequiresTargetedReadEvenWithValidSiblings() {
        val singerA = "\u9ec4\u9f84"
        val singerB = "\u9ec4\u9704\u4e91"
        val corrupted = indexed.copy(artists = listOf(singerA, singerB, "\uFFFD\uFFFD\uFFFD\uFFFD"))
        assertTrue(row(track = corrupted).needsImmediateRead)
        // Provider parsing can already have discarded invalid siblings; the raw
        // corruption flag still forces inspection of the embedded primary tag.
        val cleaned = row(track = corrupted.copy(artists = listOf(singerA, singerB)))
        assertFalse(cleaned.needsImmediateRead)
        val candidate = cleaned.copy(corruptedArtist = true)
        assertTrue(candidate.needsImmediateRead)
        val primary = CatalogTextTags(null, null, "$singerA/$singerB")
        assertEquals(listOf(singerA, singerB), candidate.display(primary, labels).artists)
        assertEquals(listOf(singerA, singerB), row(track = corrupted).display(null, labels).artists)
    }

    @Test fun corruptedTagRecordsDoNotPassForCleanCachedArtistMetadata() {
        val bad = CatalogTextTags("Song", "Album", "Lead/\uFFFD\uFFFD", "\uFFFD")
        val cached = CatalogTextTags.decode(bad.encode())!!
        assertTrue(cached.hasCorruptedArtist)
        val sanitized = cached.withoutCorruptedArtists()
        assertFalse(sanitized.hasCorruptedArtist)
        assertEquals("Lead", sanitized.artist)
        assertNull(sanitized.albumArtist)
        assertFalse(CatalogTextTags.decode(sanitized.encode())!!.hasCorruptedArtist)
        assertEquals("Actual artist", bad.fillMissing(CatalogTextTags(null, null, "Actual artist")).artist)
        // Once direct primary tokens have been recovered, do not replace them
        // with a different roster from a less authoritative fallback.
        assertEquals("Lead", sanitized.fillMissing(CatalogTextTags(null, null, "Secondary artist")).artist)
    }

    @Test fun entirelyCorruptedTagsFallBackToCleanIndexedArtistsOrMissingLabel() {
        val bad = CatalogTextTags(null, null, "\uFFFD\uFFFD")
        assertEquals(indexed.artists, row().display(bad.withoutCorruptedArtists(), labels).artists)
        val unavailable = indexed.copy(artists = listOf("\uFFFD\uFFFD"))
        val displayed = row(track = unavailable).display(bad, labels)
        assertTrue(displayed.artists.isEmpty())
        assertEquals(labels.artist, displayed.artist)
        assertTrue(row().display(bad.withoutCorruptedArtists(authoritative = true), labels).artists.isEmpty())
    }

    @Test fun explicitlyAbsentPrimaryArtistNeverFallsBackToAndroidOrAlbumArtist() {
        val native = CatalogTextTags("Song (feat. Guest)", "Album", "", "Album artist")
        val fallback = CatalogTextTags("Song", "Album", "Merged provider artist", "Album artist")
        val merged = native.fillMissing(fallback)
        assertEquals("", merged.artist)
        val result = row().display(merged, labels)
        assertTrue(result.artists.isEmpty())
        assertTrue(result.indexedArtists.isEmpty())
        assertEquals(labels.artist, result.artist)
        assertTrue(HubCatalog(listOf(result)).artists.isEmpty())
        assertEquals(indexed.artists, row().display(null, labels).artists)
    }

    @Test fun folderAlbumIsOnlyClearedWhenEmbeddedAlbumIsActuallyAbsent() {
        val provider = indexed.copy(album = "MusicFolder")
        val candidate = row(track = provider, fileStamp = stamp.copy(path = "/Music/MusicFolder/track.flac"), ambiguousAlbum = true)
        assertTrue(candidate.possibleFolderAlbum)
        assertTrue(candidate.needsImmediateRead)
        assertEquals(provider.album, candidate.display(null, labels).album)
        val retriever = CatalogTextTags(indexed.title, "MusicFolder", indexed.artist)
        val actual = CatalogTextTags(indexed.title, "", indexed.artist)
        assertEquals("", actual.album)
        val corrected = candidate.display(actual.fillMissing(retriever), labels)
        assertEquals(labels.album, corrected.album)
        assertTrue(corrected.albumTitleMissing)
        assertEquals(0L, corrected.albumId)
        assertTrue(row().display(CatalogTextTags(null, ""), labels).albumTitleMissing)
        assertEquals(0L, row().display(CatalogTextTags(null, ""), labels).albumId)
        val genuine = CatalogTextTags(indexed.title, "MusicFolder", indexed.artist)
        assertEquals("MusicFolder", candidate.display(genuine.fillMissing(retriever), labels).album)
        // Unsupported/no confirmed tags cannot prove the actual album is missing.
        assertEquals(provider.album, candidate.display(CatalogTextTags(indexed.title, null), labels).album)
    }

    @Test fun successfulEmbeddedReadRepairsAnAmbiguousFilenameAndUnknownArtist() {
        val weak = indexed.copy(title = "track", album = "", artists = emptyList())
        val candidate = row(track = weak, ambiguousTitle = true, ambiguousAlbum = true)
        val tags = CatalogTextTags("Actual Song", "Actual Album", "Actual Singer", "Album Artist")
        val displayed = candidate.display(tags, labels)
        assertEquals("Actual Song", displayed.title)
        assertEquals("Actual Singer", displayed.artist)
        assertEquals("Actual Album", displayed.album)
        assertEquals(displayed, rankHubSearch(HubCatalog(listOf(displayed)), "Actual Song").tracks.single())
        assertEquals(labels.song, candidate.display(CatalogTextTags(null, null), labels).title)
        assertEquals(tags, CatalogTextTags.decode(tags.encode()))
        assertNull(CatalogTextTags.decode("~|~")) // schema-v1 values must not be reused
    }

    @Test fun complementarySourcesFillOnlyTheirMissingFields() {
        val native = CatalogTextTags("Source title", null, null, "Source album artist")
        val alternative = CatalogTextTags("Other title", "Actual album", "Actual artist", "Other album artist")
        assertEquals(CatalogTextTags("Source title", "Actual album", "Actual artist", "Source album artist"),
            native.fillMissing(alternative))
    }

    @Test fun refreshedSnapshotUpdatesSamePlayingAndHistoryIdentitiesWithoutReplacingQueue() {
        val next = indexed.copy(id = 7960, title = "Next Song")
        val updated = row().display(CatalogTextTags("\u795D\u798F", null), labels)
        val queue = PlaybackQueue(order = listOf(indexed, next), history = listOf(indexed))
        val refreshed = queue.refresh(listOf(updated, next), newMediaIds = emptySet())
        assertEquals(updated, refreshed.current)
        assertEquals(listOf(next), refreshed.upcoming)
        assertEquals(listOf(updated), refreshed.history)
    }
    @Test fun deferredCompilationRetainsAlreadyResolvedTitleAlbumAndArtist() {
        val initial = row().display(CatalogTextTags("Actual title", "Actual album", "Actual artist"), labels)
        val request = CatalogCompilationRequest(indexed.id, 100, 8192, 4)
        val verification = PendingCatalogVerification(row(), displayTags = false, compilation = request)
        assertEquals(initial.copy(isCompilation = true), verification.apply(initial, null, true, labels))
        assertEquals(initial, verification.apply(initial, null, false, labels))
        assertEquals(initial, verification.apply(initial, null, null, labels))
    }

    @Test fun knownCompilationSurvivesDeferredTextCorrection() {
        val known = indexed.copy(isCompilation = true)
        val verified = PendingCatalogVerification(row(track = known), displayTags = true, compilation = null)
        val updated = verified.apply(known, CatalogTextTags("Edited", "Updated"), false, labels)
        assertTrue(updated.isCompilation)
        assertEquals("Edited", updated.title)
        assertEquals("Updated", updated.album)
    }

    @Test fun compilationCacheRequestRejectsUnversionedAndUnstampedFiles() {
        val request = CatalogCompilationRequest(indexed.id, 100, 8192, 4)
        assertEquals("version:100:8192:4:", request.fingerprint("version"))
        assertNull(request.fingerprint(""))
        assertNull(request.copy(generation = 0).fingerprint("version"))
        assertNotEquals(request.fingerprint("version"), request.copy(size = 8193).fingerprint("version"))
    }

}
