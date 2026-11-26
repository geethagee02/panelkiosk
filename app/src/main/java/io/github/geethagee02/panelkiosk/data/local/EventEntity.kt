package io.github.geethagee02.panelkiosk.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.geethagee02.panelkiosk.domain.EventType
import io.github.geethagee02.panelkiosk.domain.PanelEvent

@Entity(tableName = "events", indices = [Index("synced"), Index("createdAt")])
data class EventEntity(
    @PrimaryKey val clientId: String,
    val machineId: String,
    val type: String,
    val message: String,
    val severity: Int,
    val createdAt: Long,
    val synced: Boolean,
    val attempts: Int,
    val lastAttemptAt: Long?,
    val failedPermanently: Boolean,
)

fun EventEntity.toDomain() = PanelEvent(
    clientId = clientId,
    machineId = machineId,
    type = EventType.valueOf(type),
    message = message,
    severity = severity,
    createdAt = createdAt,
    synced = synced,
    attempts = attempts,
    lastAttemptAt = lastAttemptAt,
    failedPermanently = failedPermanently,
)

fun PanelEvent.toEntity() = EventEntity(
    clientId = clientId,
    machineId = machineId,
    type = type.name,
    message = message,
    severity = severity,
    createdAt = createdAt,
    synced = synced,
    attempts = attempts,
    lastAttemptAt = lastAttemptAt,
    failedPermanently = failedPermanently,
)
