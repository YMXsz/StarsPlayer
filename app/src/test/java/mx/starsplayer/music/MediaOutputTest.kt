package mx.starsplayer.music

import android.media.AudioDeviceInfo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaOutputTest {
    @Test fun routeGlyphSizesMatchOpticalControlSizes() {
        assertEquals(20.dp, mediaOutputIconSize(OutputGlyph.Local, idle = false))
        assertEquals(22.dp, mediaOutputIconSize(OutputGlyph.Headphones, idle = false))
        assertEquals(26.dp, mediaOutputIconSize(OutputGlyph.BluetoothSpeaker, idle = false))
        assertEquals(18.dp, mediaOutputIconSize(OutputGlyph.Local, idle = true))
    }

    @Test fun identifiesHeadphonesOnlyWhenRecognizable() {
        assertEquals(OutputGlyph.Headphones, outputGlyph(AudioDeviceInfo.TYPE_BLE_HEADSET, "Unknown"))
        assertEquals(OutputGlyph.Headphones, outputGlyph(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "iQOO TWS Air2"))
        assertEquals(OutputGlyph.Headphones, outputGlyph(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "AirPods Pro"))
        assertEquals(OutputGlyph.BluetoothSpeaker, outputGlyph(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Living Room"))
        assertEquals(OutputGlyph.BluetoothSpeaker, outputGlyph(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "TWS Speaker"))
        assertEquals(OutputGlyph.BluetoothSpeaker, outputGlyph(AudioDeviceInfo.TYPE_BLE_SPEAKER, "Buds"))
        assertEquals(OutputGlyph.Local, outputGlyph(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "vivo"))
        assertEquals(OutputGlyph.Headphones, outputGlyph(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "Wired"))
    }
}
