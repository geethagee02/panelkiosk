package io.github.geethagee02.panelkiosk.domain

import io.github.geethagee02.panelkiosk.domain.OfflineQueueRules.MAX_ATTEMPTS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineQueueRulesTest {

    private fun event(
        id: String,
        type: EventType = EventType.NOTE,
        createdAt: Long = 0,
        attempts: Int = 0,
        lastAttemptAt: Long? = null,
        synced: Boolean = false,
    ) = PanelEvent(id, "CNC-01", type, "msg $id", if (type == EventType.ALARM) 2 else 0, createdAt, synced, attempts, lastAttemptAt)

    @Test fun `rejects an empty alarm`() {
        assertEquals(Validation.Rejected("An alarm needs a message"), OfflineQueueRules.validate(EventType.ALARM, "   ", 2))
        assertTrue(OfflineQueueRules.validate(EventType.NOTE, "", 0) is Validation.Rejected)
    }

    @Test fun `validates length and severity`() {
        assertEquals(Validation.Ok, OfflineQueueRules.validate(EventType.ALARM, "Coolant low", 2))
        assertTrue(OfflineQueueRules.validate(EventType.NOTE, "x".repeat(281), 0) is Validation.Rejected)
        assertTrue(OfflineQueueRules.validate(EventType.NOTE, "ok", 4) is Validation.Rejected)
        assertTrue(OfflineQueueRules.validate(EventType.ALARM, "no severity", 0) is Validation.Rejected)
    }

    @Test fun `backoff doubles and caps`() {
        assertEquals(0L, OfflineQueueRules.backoffMs(0))
        assertEquals(10_000L, OfflineQueueRules.backoffMs(1))
        assertEquals(20_000L, OfflineQueueRules.backoffMs(2))
        assertEquals(40_000L, OfflineQueueRules.backoffMs(3))
        assertEquals(OfflineQueueRules.MAX_BACKOFF_MS, OfflineQueueRules.backoffMs(50))
    }

    @Test fun `due respects synced attempts and backoff`() {
        assertTrue(OfflineQueueRules.isDue(event("a"), now = 0))
        assertFalse(OfflineQueueRules.isDue(event("b", synced = true), now = 0))
        assertFalse(OfflineQueueRules.isDue(event("c", attempts = MAX_ATTEMPTS, lastAttemptAt = 0), now = Long.MAX_VALUE))
        val failedOnce = event("d", attempts = 1, lastAttemptAt = 1_000)
        assertFalse(OfflineQueueRules.isDue(failedOnce, now = 10_999))
        assertTrue(OfflineQueueRules.isDue(failedOnce, now = 11_000))
    }

    @Test fun `batch sends alarms first then oldest and caps size`() {
        val events = listOf(
            event("note-old", createdAt = 1),
            event("alarm-new", type = EventType.ALARM, createdAt = 9),
            event("note-new", createdAt = 5),
            event("done", createdAt = 0, synced = true),
        )
        assertEquals(listOf("alarm-new", "note-old", "note-new"), OfflineQueueRules.nextBatch(events, now = 10).map { it.clientId })

        val many = (1..40).map { event("e$it", createdAt = it.toLong()) }
        assertEquals(OfflineQueueRules.MAX_BATCH, OfflineQueueRules.nextBatch(many, now = 0).size)
    }

    @Test fun `maps http results to outcomes`() {
        assertEquals(SyncOutcome.TRANSIENT_FAILURE, OfflineQueueRules.outcomeFor(null))
        assertEquals(SyncOutcome.ACCEPTED, OfflineQueueRules.outcomeFor(201))
        assertEquals(SyncOutcome.DUPLICATE, OfflineQueueRules.outcomeFor(409))
        assertEquals(SyncOutcome.TRANSIENT_FAILURE, OfflineQueueRules.outcomeFor(429))
        assertEquals(SyncOutcome.PERMANENT_FAILURE, OfflineQueueRules.outcomeFor(400))
        assertEquals(SyncOutcome.TRANSIENT_FAILURE, OfflineQueueRules.outcomeFor(503))
    }

    @Test fun `applying outcomes updates the stored row`() {
        val e = event("a")
        assertTrue(OfflineQueueRules.applyOutcome(e, SyncOutcome.ACCEPTED, 5).synced)
        assertTrue(OfflineQueueRules.applyOutcome(e, SyncOutcome.DUPLICATE, 5).synced)

        val transient = OfflineQueueRules.applyOutcome(e, SyncOutcome.TRANSIENT_FAILURE, 5)
        assertEquals(1, transient.attempts)
        assertEquals(5L, transient.lastAttemptAt)
        assertFalse(transient.synced)

        val permanent = OfflineQueueRules.applyOutcome(e, SyncOutcome.PERMANENT_FAILURE, 5)
        assertTrue(permanent.failedPermanently)
        assertFalse(OfflineQueueRules.isDue(permanent, Long.MAX_VALUE))
    }

    @Test fun `retry later only while something can still be sent`() {
        assertTrue(OfflineQueueRules.shouldRetryLater(listOf(event("a", attempts = 1))))
        assertFalse(OfflineQueueRules.shouldRetryLater(listOf(event("b", synced = true))))
        assertFalse(OfflineQueueRules.shouldRetryLater(listOf(event("c", attempts = MAX_ATTEMPTS))))
    }
}
