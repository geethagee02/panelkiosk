package io.github.geethagee02.panelkiosk.domain

enum class EventType { ALARM, STATE, NOTE }

/** One entry in the operator event log. Room stores these; the API receives copies. */
data class PanelEvent(
    val clientId: String,
    val machineId: String,
    val type: EventType,
    val message: String,
    val severity: Int,
    val createdAt: Long,
    val synced: Boolean = false,
    val attempts: Int = 0,
    val lastAttemptAt: Long? = null,
    val failedPermanently: Boolean = false,
)

sealed interface Validation {
    data object Ok : Validation
    data class Rejected(val reason: String) : Validation
}

/** What happened when one event was sent. */
enum class SyncOutcome { ACCEPTED, DUPLICATE, TRANSIENT_FAILURE, PERMANENT_FAILURE }

/**
 * Pure rules for the offline-first event queue. Room is the source of truth; these rules decide
 * what is valid to store, what is due to send, and how each send result changes the stored row.
 */
object OfflineQueueRules {
    const val MAX_MESSAGE_LENGTH = 280
    const val MAX_BATCH = 25
    const val MAX_ATTEMPTS = 8
    const val BASE_BACKOFF_MS = 10_000L
    const val MAX_BACKOFF_MS = 15 * 60_000L

    fun validate(type: EventType, message: String, severity: Int): Validation {
        val text = message.trim()
        return when {
            type == EventType.ALARM && text.isEmpty() -> Validation.Rejected("An alarm needs a message")
            text.isEmpty() -> Validation.Rejected("Message is empty")
            text.length > MAX_MESSAGE_LENGTH -> Validation.Rejected("Message is longer than $MAX_MESSAGE_LENGTH characters")
            severity !in 0..3 -> Validation.Rejected("Severity must be 0..3")
            type == EventType.ALARM && severity == 0 -> Validation.Rejected("An alarm needs severity 1..3")
            else -> Validation.Ok
        }
    }

    /** Exponential backoff after [attempts] failed sends: 10 s, 20 s, 40 s … capped at 15 min. */
    fun backoffMs(attempts: Int): Long {
        if (attempts <= 0) return 0
        val shift = (attempts - 1).coerceAtMost(20)
        return (BASE_BACKOFF_MS shl shift).coerceAtMost(MAX_BACKOFF_MS)
    }

    fun isDue(event: PanelEvent, now: Long): Boolean {
        if (event.synced || event.failedPermanently || event.attempts >= MAX_ATTEMPTS) return false
        val last = event.lastAttemptAt ?: return true
        return now - last >= backoffMs(event.attempts)
    }

    /** Due events, alarms first, then oldest first, at most [MAX_BATCH]. */
    fun nextBatch(events: List<PanelEvent>, now: Long): List<PanelEvent> =
        events.filter { isDue(it, now) }
            .sortedWith(compareByDescending<PanelEvent> { it.type == EventType.ALARM }.thenBy { it.createdAt })
            .take(MAX_BATCH)

    /** Maps an HTTP status (null = no response, e.g. API down) to an outcome. */
    fun outcomeFor(httpCode: Int?): SyncOutcome = when {
        httpCode == null -> SyncOutcome.TRANSIENT_FAILURE
        httpCode in 200..299 -> SyncOutcome.ACCEPTED
        httpCode == 409 -> SyncOutcome.DUPLICATE
        httpCode == 408 || httpCode == 429 -> SyncOutcome.TRANSIENT_FAILURE
        httpCode in 400..499 -> SyncOutcome.PERMANENT_FAILURE
        else -> SyncOutcome.TRANSIENT_FAILURE
    }

    fun applyOutcome(event: PanelEvent, outcome: SyncOutcome, now: Long): PanelEvent = when (outcome) {
        SyncOutcome.ACCEPTED, SyncOutcome.DUPLICATE -> event.copy(synced = true, lastAttemptAt = now)
        SyncOutcome.PERMANENT_FAILURE -> event.copy(failedPermanently = true, attempts = event.attempts + 1, lastAttemptAt = now)
        SyncOutcome.TRANSIENT_FAILURE -> event.copy(attempts = event.attempts + 1, lastAttemptAt = now)
    }

    /** True while something is still worth retrying later (WorkManager should return retry()). */
    fun shouldRetryLater(events: List<PanelEvent>): Boolean =
        events.any { !it.synced && !it.failedPermanently && it.attempts < MAX_ATTEMPTS }
}
