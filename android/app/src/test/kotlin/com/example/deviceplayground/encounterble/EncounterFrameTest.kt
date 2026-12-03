package com.example.deviceplayground.encounterble

import org.junit.Assert.*
import org.junit.Test

/** Android SDK に依存しないパケットと試行内の重複判定を確認する。 */
class EncounterFrameTest {
    @Test fun legacyPayloadAndUnsignedTokenRoundTrip() {
        val token = byteArrayOf(0, 127, -1, -128, 3, 4, 5, 6)
        val frame = EncounterFrame.encode(token)
        assertEquals("007fff8003040506", EncounterFrame.decode(frame))
        assertEquals(30, 3 + 2 + 16 + frame.size)
    }

    @Test fun rejectsUnsupportedOrTruncatedFrames() {
        for (size in listOf(0, 1, 8, 10, 32)) assertNull(EncounterFrame.decode(ByteArray(size)))
        assertNull(EncounterFrame.decode(ByteArray(9) { 2 }))
        assertNull(EncounterFrame.decode(null))
    }

    @Test fun countsRepeatedObservationsByPeerWithinOneTrial() {
        val seen = PeerObservations("self")
        assertNull(seen.receive("self", 12))
        assertNull(seen.receive("remote", -1))
        seen.receive("remote", 40)
        seen.receive("another", 41)
        assertEquals(PeerObservations.Peer("remote", 39, 40, 2), seen.receive("remote", 39))
        assertEquals(2, seen.peers.size)
    }
}
