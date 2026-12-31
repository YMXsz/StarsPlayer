package mx.starsplayer.music

import org.junit.Assert.*
import org.junit.Test

class SearchKeyboardIntentTest {
    @Test fun openingCanBeConsumedOnlyOnceAndRemountDoesNotReissueIt() {
        val initial = SearchKeyboardIntent()
        assertNull(initial.pending)
        val requested = initial.request()
        val token = checkNotNull(requested.pending)
        val consumed = requested.consume(token)
        assertNull(consumed.pending)
        assertNull(consumed.consume(token).pending)
        assertNotEquals(token, consumed.request().pending)
    }

    @Test fun overlayCancelsPendingRequest() {
        val requested = SearchKeyboardIntent().request()
        assertNull(requested.cancel().pending)
        assertNotNull(requested.cancel().request().pending)
    }

    @Test fun staleConsumerCannotConsumeNewRequest() {
        val first = SearchKeyboardIntent().request()
        val second = first.request()
        assertEquals(second.pending, second.consume(checkNotNull(first.pending)).pending)
    }
}
