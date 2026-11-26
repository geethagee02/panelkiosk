package io.github.geethagee02.panelkiosk.data

import io.github.geethagee02.panelkiosk.data.local.EventDao
import io.github.geethagee02.panelkiosk.data.local.toDomain
import io.github.geethagee02.panelkiosk.data.local.toEntity
import io.github.geethagee02.panelkiosk.data.remote.PanelApi
import io.github.geethagee02.panelkiosk.data.remote.toDto
import io.github.geethagee02.panelkiosk.domain.EventType
import io.github.geethagee02.panelkiosk.domain.OfflineQueueRules
import io.github.geethagee02.panelkiosk.domain.PanelEvent
import io.github.geethagee02.panelkiosk.domain.Validation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

fun interface SyncScheduler {
    fun requestSync()
}

data class SyncReport(val sent: Int, val failed: Int, val retryLater: Boolean)

/**
 * Offline-first: every event is written to Room first and the UI only ever reads Room.
 * The API gets a copy later, when [syncOnce] runs from the WorkManager worker.
 */
class EventRepository(
    private val dao: EventDao,
    private val api: PanelApi,
    private val scheduler: SyncScheduler,
    private val machineId: String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun recent(limit: Int = 50): Flow<List<PanelEvent>> =
        dao.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }

    val pendingCount: Flow<Int> = dao.observePendingCount()

    suspend fun log(type: EventType, message: String, severity: Int): Validation {
        val validation = OfflineQueueRules.validate(type, message, severity)
        if (validation is Validation.Rejected) return validation
        val event = PanelEvent(
            clientId = UUID.randomUUID().toString(),
            machineId = machineId,
            type = type,
            message = message.trim(),
            severity = severity,
            createdAt = clock(),
        )
        dao.insert(event.toEntity())
        scheduler.requestSync()
        return validation
    }

    suspend fun syncOnce(): SyncReport {
        val now = clock()
        val batch = OfflineQueueRules.nextBatch(dao.unsynced().map { it.toDomain() }, now)
        var sent = 0
        var failed = 0
        for (event in batch) {
            val code = try {
                api.postEvent(event.toDto()).code()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null // API down or no network: keep it queued
            }
            val updated = OfflineQueueRules.applyOutcome(event, OfflineQueueRules.outcomeFor(code), now)
            dao.update(updated.toEntity())
            if (updated.synced) sent++ else failed++
        }
        val retryLater = OfflineQueueRules.shouldRetryLater(dao.unsynced().map { it.toDomain() })
        return SyncReport(sent, failed, retryLater)
    }

    fun syncNowIfQueued() = scheduler.requestSync()

    suspend fun isApiUp(): Boolean = try {
        api.status().ok
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
