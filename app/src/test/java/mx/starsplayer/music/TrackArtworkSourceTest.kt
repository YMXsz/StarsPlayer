package mx.starsplayer.music

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.*
import org.junit.Test

class TrackArtworkSourceTest {
    private fun song(id: Long, album: String = "", stamp: String = "") =
        DeviceSong(id, "Track", listOf("Artist"), 1000, 77, album, artworkStamp = stamp)

    @Test fun missingAlbumsNeverShareProviderArtworkOrIdentity() {
        val a = trackArtworkIdentity(song(1))
        val b = trackArtworkIdentity(song(2))
        assertNull(a.fallbackAlbumId)
        assertNull(b.fallbackAlbumId)
        assertNotEquals(a, b)
        assertEquals(77L, trackArtworkIdentity(song(3, "Real album")).fallbackAlbumId)
        assertNotEquals(trackArtworkIdentity(song(3, "Album", "1")), trackArtworkIdentity(song(3, "Album", "2")))
        assertNotEquals(trackArtworkIdentity(song(3, "Album")), trackArtworkIdentity(song(4, "Album")))
    }

    private fun picture(type: Int, image: ByteArray, mime: String = "image/jpeg"): ByteArray =
        ByteArrayOutputStream().also { raw ->
            DataOutputStream(raw).use { out ->
                out.writeInt(type)
                out.writeInt(mime.length); out.writeBytes(mime)
                out.writeInt(0) // description
                repeat(4) { out.writeInt(0) } // advisory width/height/depth/colors
                out.writeInt(image.size); out.write(image)
            }
        }.toByteArray()

    private fun metadata(vararg blocks: Pair<Int, ByteArray>): ByteArray =
        ByteArrayOutputStream().also { raw ->
            DataOutputStream(raw).use { out ->
                out.writeBytes("fLaC")
                blocks.forEachIndexed { i, (type, bytes) ->
                    out.writeByte(type or if (i == blocks.lastIndex) 0x80 else 0)
                    out.writeByte(bytes.size shr 16); out.writeByte(bytes.size shr 8); out.writeByte(bytes.size)
                    out.write(bytes)
                }
            }
        }.toByteArray()

    @Test fun flacUsesFrontCoverEvenWithZeroAdvisoryDimensions() {
        val front = byteArrayOf(1, 2, 3)
        val alternate = byteArrayOf(4, 5, 6)
        val bytes = metadata(0 to ByteArray(34), 6 to picture(4, alternate), 6 to picture(3, front))
        assertArrayEquals(front, readFlacArtwork(bytes.inputStream())!!.picture)
    }

    @Test fun noPictureAndUnsupportedFormatAreDistinct() {
        assertNull(readFlacArtwork(metadata(0 to ByteArray(34)).inputStream())!!.picture)
        assertNull(readFlacArtwork("not FLAC".byteInputStream()))
        assertNull(readFlacArtwork(metadata(6 to picture(3, byteArrayOf(1), "-->")).inputStream())!!.picture)
    }

    @Test fun albumlessTracksRemainSongsWithoutAlbumNavigation() {
        val a = song(1)
        val b = song(2)
        val catalog = HubCatalog(listOf(a, b))
        assertTrue(catalog.albums.isEmpty())
        assertEquals(listOf(a, b), catalog.artists.single().tracks)
        assertEquals(a, catalog.byId[1])
        assertNull(catalog.playerArtistMenuDestinations(a).album)
    }
}
