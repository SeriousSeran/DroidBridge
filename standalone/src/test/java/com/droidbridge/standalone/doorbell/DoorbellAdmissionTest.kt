package com.droidbridge.standalone.doorbell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoorbellAdmissionTest {
    private val now = DoorbellTime(1_000_000, 500_000, 1)
    private val chats = setOf("alice", "bob")
    private val entry = DoorbellArrival("com.whatsapp", "bob", "1", now.wallMillis, true, false)
    private val journal = MemoryJournal()
    private val gate = DoorbellAdmission(journal)

    @Test
    fun requiresLocalArmingAndAcceptsAnyEnrolledChatOnce() {
        assertNull(gate.claim(entry, chats, now))
        assertTrue(gate.arm(now))
        val claim = requireNotNull(gate.claim(entry, chats, now))
        assertEquals(claim, journal.state.lastClaim)
        assertNull(journal.state.window)
        assertNull(gate.claim(entry.copy(chatId = "alice"), chats, now))
        assertTrue(gate.settle(claim, DoorbellDelivery.Delivered))
    }

    @Test
    fun rejectsUnknownGroupSummaryAmbiguousAndOldEvents() {
        assertTrue(gate.arm(now))
        val rejected = listOf(
            entry.copy(packageName = "com.whatsapp.w4b"),
            entry.copy(chatId = "unknown"),
            entry.copy(chatId = null),
            entry.copy(messageId = null),
            entry.copy(directIncoming = false),
            entry.copy(summary = true),
            entry.copy(messageAtMillis = now.wallMillis - 1),
            entry.copy(messageAtMillis = now.wallMillis + 1),
        )
        rejected.forEach { assertNull(gate.claim(it, chats, now)) }
        assertNotNull(gate.claim(entry, chats, now))
    }

    @Test
    fun expiredRebootedOrDisarmedWindowsRejectDelivery() {
        assertTrue(gate.arm(now))
        val expired = now.copy(
            elapsedMillis = now.elapsedMillis + ARM_WINDOW_MILLIS,
            wallMillis = now.wallMillis + ARM_WINDOW_MILLIS,
        )
        assertNull(gate.claim(entry.copy(messageAtMillis = expired.wallMillis), chats, expired))
        assertNull(gate.claim(entry, chats, now.copy(bootCount = 2)))
        assertTrue(gate.disarm())
        assertNull(gate.claim(entry, chats, now))
    }

    @Test
    fun restartMakesPendingClaimUncertainAndReplayRemainsBlockedAfterReview() {
        assertTrue(gate.arm(now))
        assertNotNull(gate.claim(entry, chats, now))
        val restarted = DoorbellAdmission(journal)
        assertTrue(restarted.recover())
        assertEquals(DoorbellDelivery.Uncertain, journal.state.lastClaim?.delivery)
        assertFalse(restarted.arm(now))
        assertTrue(restarted.acknowledgeUncertain())
        assertTrue(restarted.arm(now))
        assertNull(restarted.claim(entry, chats, now))
    }

    @Test
    fun failedJournalWriteNeverHandsAClaimToTransport() {
        assertTrue(gate.arm(now))
        journal.fail = true
        assertNull(gate.claim(entry, chats, now))
        assertNull(journal.state.lastClaim)
    }

    @Test
    fun replayFromFirstChatIsBlockedAfterASecondChatRings() {
        for (chat in listOf("alice", "bob")) {
            assertTrue(gate.arm(now))
            val claim = requireNotNull(gate.claim(entry.copy(chatId = chat), chats, now))
            assertTrue(gate.settle(claim, DoorbellDelivery.Delivered))
        }
        val restarted = DoorbellAdmission(journal)
        assertTrue(restarted.arm(now))
        assertNull(restarted.claim(entry.copy(chatId = "alice"), chats, now))
    }

    @Test
    fun diskJournalPreservesWindowAndRecoversAnInterruptedClaim() {
        val directory = java.nio.file.Files.createTempDirectory("doorbell-test")
        try {
            fun reopen() = DoorbellAdmission(FileDoorbellJournal(directory))
            assertTrue(reopen().arm(now))
            assertNotNull(reopen().claim(entry, chats, now))
            assertTrue(reopen().recover())
            assertEquals(DoorbellDelivery.Uncertain, FileDoorbellJournal(directory).read().lastClaim?.delivery)
            assertTrue(reopen().acknowledgeUncertain())
            assertTrue(reopen().arm(now))
            assertNull(reopen().claim(entry, chats, now))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private class MemoryJournal : DoorbellJournal {
        var state = DoorbellState()
        var fail = false

        override fun read() = state

        override fun write(state: DoorbellState): Boolean {
            if (fail) return false
            this.state = state
            return true
        }
    }
}
