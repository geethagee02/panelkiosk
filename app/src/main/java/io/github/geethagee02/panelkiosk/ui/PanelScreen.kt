package io.github.geethagee02.panelkiosk.ui

import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.geethagee02.panelkiosk.R
import io.github.geethagee02.panelkiosk.domain.EventType
import io.github.geethagee02.panelkiosk.domain.MachineSnapshot
import io.github.geethagee02.panelkiosk.domain.MachineState
import io.github.geethagee02.panelkiosk.domain.PanelEvent
import io.github.geethagee02.panelkiosk.ui.theme.PanelColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** HMI-style operator screen for one machine, laid out for a landscape tablet. */
@Composable
fun PanelScreen(
    state: PanelUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onMaintenance: () -> Unit,
    onResetAlarm: () -> Unit,
    onRaiseAlarm: (String) -> Unit,
    onAddNote: (String) -> Unit,
    onClearError: () -> Unit,
    onEnterKiosk: () -> Unit,
    onExitKiosk: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(PanelColors.Background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopBar(state, onEnterKiosk, onExitKiosk)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StateTile(state.machine)
                AlarmPanel(state.machine, onResetAlarm)
                Controls(state.machine.state, onStart, onStop, onMaintenance)
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OperatorInput(state.inputError, onRaiseAlarm, onAddNote, onClearError)
                EventLog(state.events, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TopBar(state: PanelUiState, onEnterKiosk: () -> Unit, onExitKiosk: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("~/panelkiosk", color = PanelColors.Ok, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(12.dp))
        Text(state.machine.machineId, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        SyncBanner(state.apiOnline, state.pendingSync)
        Spacer(Modifier.size(12.dp))
        KioskButton(state.kioskActive, onEnterKiosk, onExitKiosk)
    }
}

/** The one classic XML layout in the app (res/layout/view_sync_banner.xml), hosted in Compose. */
@Composable
private fun SyncBanner(apiOnline: Boolean?, pending: Int) {
    val text = when (apiOnline) {
        null -> "API: checking…"
        true -> if (pending == 0) "API online · all synced" else "API online · syncing $pending"
        false -> "API offline · $pending queued"
    }
    val dot = when (apiOnline) {
        null -> PanelColors.Muted
        true -> if (pending == 0) PanelColors.Ok else PanelColors.Warn
        false -> PanelColors.Bad
    }
    AndroidView(
        factory = { context -> LayoutInflater.from(context).inflate(R.layout.view_sync_banner, null, false) },
        update = { view ->
            view.findViewById<TextView>(R.id.sync_text).text = text
            view.findViewById<View>(R.id.sync_dot).setBackgroundColor(dot.toArgb())
        },
    )
}

@Composable
private fun KioskButton(active: Boolean, onEnter: () -> Unit, onExit: () -> Unit) {
    val label = if (active) "KIOSK ON · hold to exit" else "ENTER KIOSK"
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) PanelColors.Warn else PanelColors.SurfaceHigh)
            .pointerInput(active) {
                detectTapGestures(
                    onTap = { if (!active) onEnter() },
                    onLongPress = { if (active) onExit() },
                )
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(label, color = if (active) Color.Black else PanelColors.Text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun stateColor(state: MachineState) = when (state) {
    MachineState.RUNNING -> PanelColors.Ok
    MachineState.IDLE -> PanelColors.Muted
    MachineState.ALARM -> PanelColors.Bad
    MachineState.MAINTENANCE -> PanelColors.Info
}

@Composable
private fun Card(color: Color = PanelColors.Surface, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun StateTile(m: MachineSnapshot) {
    val color = stateColor(m.state)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(color))
            Spacer(Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                Text(m.state.name, color = color, style = MaterialTheme.typography.displaySmall)
                Text(
                    "frames ok ${m.framesOk} · bad ${m.framesBad}",
                    color = PanelColors.Muted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Metric("RPM", m.spindleRpm.toString())
            Metric("TEMP", "${m.temperatureC}°C")
            Metric("PARTS", m.partCount.toString())
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column(Modifier.padding(start = 20.dp), horizontalAlignment = Alignment.End) {
        Text(label, color = PanelColors.Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun AlarmPanel(m: MachineSnapshot, onReset: () -> Unit) {
    val alarm = m.activeAlarm
    Card(color = if (alarm != null) Color(0xFF3A1D1F) else PanelColors.Surface) {
        if (alarm == null) {
            Text("No active alarms", color = PanelColors.Muted, style = MaterialTheme.typography.bodyLarge)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ALARM E${alarm.code} · severity ${alarm.severity}", color = PanelColors.Bad, fontWeight = FontWeight.Bold)
                    Text(alarm.text, style = MaterialTheme.typography.headlineSmall)
                    Text("since ${time(alarm.since)}", color = PanelColors.Muted, style = MaterialTheme.typography.labelSmall)
                }
                BigButton("RESET", PanelColors.Warn, onReset)
            }
        }
    }
}

@Composable
private fun Controls(state: MachineState, onStart: () -> Unit, onStop: () -> Unit, onMaintenance: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BigButton("START", PanelColors.Ok, onStart, Modifier.weight(1f), enabled = state == MachineState.IDLE)
        BigButton("STOP", PanelColors.Bad, onStop, Modifier.weight(1f), enabled = state == MachineState.RUNNING)
        BigButton(
            if (state == MachineState.MAINTENANCE) "END MAINT." else "MAINT.",
            PanelColors.Info,
            onMaintenance,
            Modifier.weight(1f),
            enabled = state != MachineState.ALARM,
        )
    }
}

@Composable
private fun BigButton(label: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(72.dp),
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.Black,
            disabledContainerColor = PanelColors.SurfaceHigh,
            disabledContentColor = PanelColors.Muted,
        ),
    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun OperatorInput(error: String?, onAlarm: (String) -> Unit, onNote: (String) -> Unit, onClearError: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val supporting: (@Composable () -> Unit)? =
        if (error == null) null else { { Text(error, color = PanelColors.Bad) } }
    Card {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; if (error != null) onClearError() },
                label = { Text("Operator message") },
                singleLine = true,
                isError = error != null,
                supportingText = supporting,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("RAISE ALARM", PanelColors.Bad, { onAlarm(text); if (text.isNotBlank()) text = "" }, Modifier.weight(1f))
                BigButton("ADD NOTE", PanelColors.Info, { onNote(text); if (text.isNotBlank()) text = "" }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EventLog(events: List<PanelEvent>, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(PanelColors.Surface).padding(12.dp)) {
        Column {
            Text("$ tail events.log", color = PanelColors.Ok, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            if (events.isEmpty()) {
                Text("No events yet", color = PanelColors.Muted)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(events, key = { it.clientId }) { e -> EventRow(e) }
            }
        }
    }
}

@Composable
private fun EventRow(e: PanelEvent) {
    val typeColor = when (e.type) {
        EventType.ALARM -> PanelColors.Bad
        EventType.STATE -> PanelColors.Info
        EventType.NOTE -> PanelColors.Text
    }
    val sync = when {
        e.synced -> "✓" to PanelColors.Ok
        e.failedPermanently -> "✕" to PanelColors.Bad
        else -> "…" to PanelColors.Warn
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(time(e.createdAt), color = PanelColors.Muted, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.size(8.dp))
        Text(e.type.name.padEnd(5), color = typeColor, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(8.dp))
        Text(e.message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(sync.first, color = sync.second)
    }
}

private fun time(ms: Long): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))
