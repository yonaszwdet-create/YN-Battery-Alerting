@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.yn.batteryalerting.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yn.batteryalerting.data.BatterySnapshot
import com.yn.batteryalerting.domain.AlertEngine
import com.yn.batteryalerting.domain.AlertLevel
import com.yn.batteryalerting.domain.AlertSettings
import com.yn.batteryalerting.domain.Thresholds
import com.yn.batteryalerting.service.AlarmScheduler
import com.yn.batteryalerting.service.Notifications
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MainScreen(viewModel: MainViewModel, onRequestNotifications: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val battery by viewModel.battery.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("YN Battery Alerting") }) }) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BatteryCard(battery)
            Section("Low battery alerts") {
                SwitchRow(
                    label = if (settings.enabled) "Alerts are on" else "Alerts are off",
                    checked = settings.enabled,
                    onChange = viewModel::setEnabled,
                )
                Text(
                    "Repeats until you connect the charger.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            SetupSection(onRequestNotifications)
            ThresholdSection(settings, viewModel::update)
            RepeatSection(settings, viewModel::update)
            VoiceSection(settings, viewModel::update, viewModel::testVoice)
            MessageSection(settings, viewModel::previewMessage, viewModel::saveMessage)
            SamsungSection()
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun BatteryCard(battery: BatterySnapshot?) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { (battery?.percent ?: 0) / 100f },
                    modifier = Modifier.size(168.dp),
                    strokeWidth = 12.dp,
                )
                Text(
                    battery?.let { "${it.percent}%" } ?: "--",
                    style = MaterialTheme.typography.displayMedium,
                )
            }
            Text(
                when (battery?.charging) {
                    true -> "Charging"
                    false -> "Discharging"
                    null -> "Reading battery…"
                },
                style = MaterialTheme.typography.titleLarge,
            )
            if (battery != null) {
                val details = listOfNotNull(
                    "Health: ${battery.health}",
                    battery.temperatureC?.let { String.format(Locale.US, "%.1f °C", it) },
                    battery.voltageMv?.let { "$it mV" },
                    battery.technology,
                    battery.cycleCount?.let { "$it charge cycles" },
                )
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Lists only the permissions and system settings that still need attention. */
@Composable
private fun SetupSection(onRequestNotifications: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }

    val notifications = remember(refresh) { Notifications.allowed(context) }
    val unrestricted = remember(refresh) {
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
    }
    val exact = remember(refresh) { AlarmScheduler(context).canScheduleExact }
    if (notifications && unrestricted && exact) return

    Section("Finish setup") {
        if (!notifications) {
            Text("Allow notifications so alerts are also shown on screen.")
            OutlinedButton(onClick = onRequestNotifications) { Text("Allow notifications") }
            OutlinedButton(onClick = { context.open(appDetails(context)) }) { Text("Open app settings") }
        }
        if (!unrestricted) {
            Text("Turn off battery optimisation, or repeat alerts can be delayed while the phone sleeps.")
            OutlinedButton(onClick = { requestUnrestricted(context) }) {
                Text("Allow background running")
            }
        }
        if (!exact && Build.VERSION.SDK_INT >= 31) {
            Text("Allow alarms and reminders so alerts repeat on time.")
            OutlinedButton(onClick = {
                context.open(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context)),
                )
            }) { Text("Allow exact alarms") }
        }
    }
}

@Composable
private fun ThresholdSection(
    settings: AlertSettings,
    update: ((AlertSettings) -> AlertSettings) -> Unit,
) {
    Section("Warning thresholds") {
        AlertLevel.entries.forEach { level ->
            val value = settings.thresholds.of(level)
            val name = levelName(level)
            fun set(newValue: Int) = update {
                it.copy(thresholds = it.thresholds.with(level, newValue))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f))
                FilledTonalButton(
                    onClick = { set(value - 1) },
                    modifier = Modifier.semantics { contentDescription = "Lower $name" },
                ) { Text("−") }
                Text("$value%", Modifier.padding(horizontal = 12.dp))
                FilledTonalButton(
                    onClick = { set(value + 1) },
                    modifier = Modifier.semantics { contentDescription = "Raise $name" },
                ) { Text("+") }
            }
        }
        OutlinedButton(onClick = { update { it.copy(thresholds = Thresholds()) } }) {
            Text("Reset to 30 / 20 / 15 / 10 / 5")
        }
    }
}

private fun levelName(level: AlertLevel) = when (level) {
    AlertLevel.LOW -> "Low"
    AlertLevel.STRONG -> "Strong warning"
    AlertLevel.REPEAT -> "Repeat warning"
    AlertLevel.CRITICAL -> "Critical"
    AlertLevel.EMERGENCY -> "Emergency"
}

@Composable
private fun MessageSection(
    settings: AlertSettings,
    onPreview: (AlertLevel, String) -> Unit,
    onSave: (AlertLevel, String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<AlertLevel?>(null) }

    Section("Voice messages") {
        AlertLevel.entries.forEach { level ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("${levelName(level)} (${settings.thresholds.of(level)}%)")
                    Text(
                        settings.customMessages[level] ?: AlertEngine.defaultTemplate(level),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = { editing = level },
                    modifier = Modifier.semantics {
                        contentDescription = "Edit ${levelName(level)} message"
                    },
                ) { Text("Edit") }
            }
        }
    }

    val level = editing ?: return
    var text by rememberSaveable(level) {
        mutableStateOf(settings.customMessages[level] ?: AlertEngine.defaultTemplate(level))
    }
    AlertDialog(
        onDismissRequest = { editing = null },
        title = { Text("${levelName(level)} message") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(AlertEngine.MAX_MESSAGE_LENGTH) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = {
                        Text("Type ${AlertEngine.PERCENT} where the battery level should be spoken.")
                    },
                )
                OutlinedButton(onClick = { onPreview(level, text) }) { Text("Listen") }
                TextButton(onClick = { text = AlertEngine.defaultTemplate(level) }) {
                    Text("Use default text")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(level, text)
                editing = null
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
    )
}

@Composable
private fun RepeatSection(
    settings: AlertSettings,
    update: ((AlertSettings) -> AlertSettings) -> Unit,
) {
    Section("Repeat interval") {
        SettingSlider(
            value = settings.repeatMinutes.toFloat(),
            range = 1f..60f,
            label = { "Every ${it.roundToInt()} min" },
            onCommit = { v -> update { it.copy(repeatMinutes = v.roundToInt()) } },
        )
        SettingSlider(
            value = settings.emergencyRepeatMinutes.toFloat(),
            range = 1f..10f,
            label = {
                val minutes = it.roundToInt().coerceAtMost(settings.repeatMinutes)
                "At ${settings.thresholds.emergency}% and below: every $minutes min"
            },
            onCommit = { v -> update { it.copy(emergencyRepeatMinutes = v.roundToInt()) } },
        )
    }
}

@Composable
private fun VoiceSection(
    settings: AlertSettings,
    update: ((AlertSettings) -> AlertSettings) -> Unit,
    onTest: () -> Unit,
) {
    val context = LocalContext.current
    Section("Sound and voice") {
        SettingSlider(
            value = settings.speechRate,
            range = 0.5f..1.5f,
            label = { "Speed ${(it * 100).roundToInt()}%" },
            onCommit = { v -> update { it.copy(speechRate = v) } },
        )
        SettingSlider(
            value = settings.pitch,
            range = 0.5f..1.5f,
            label = { "Pitch ${(it * 100).roundToInt()}%" },
            onCommit = { v -> update { it.copy(pitch = v) } },
        )
        SettingSlider(
            value = settings.volume,
            range = 0.2f..1f,
            label = { "Voice volume ${(it * 100).roundToInt()}%" },
            onCommit = { v -> update { it.copy(volume = v) } },
        )
        SwitchRow("Play even in silent mode (alarm volume)", settings.useAlarmStream) { on ->
            update { it.copy(useAlarmStream = on) }
        }
        SwitchRow("Chime before speaking", settings.chime) { on -> update { it.copy(chime = on) } }
        SwitchRow("Vibrate", settings.vibrate) { on -> update { it.copy(vibrate = on) } }
        Button(onClick = onTest, modifier = Modifier.fillMaxWidth()) { Text("Test voice alert") }
        OutlinedButton(onClick = { context.open(Intent(Settings.ACTION_SOUND_SETTINGS)) }) {
            Text("Phone volume settings")
        }
        OutlinedButton(onClick = { context.open(Intent("com.android.settings.TTS_SETTINGS")) }) {
            Text("Voice engine settings")
        }
    }
}

@Composable
private fun SamsungSection() {
    if (!Build.MANUFACTURER.equals("samsung", ignoreCase = true)) return
    val context = LocalContext.current
    Section("Samsung phones") {
        Text(
            "1. App info → Battery → Unrestricted.\n" +
                "2. Settings → Battery → Background usage limits → Never sleeping apps → " +
                "add YN Battery Alerting.\n" +
                "Menu names vary a little between One UI versions.",
        )
        OutlinedButton(onClick = { context.open(appDetails(context)) }) { Text("Open app info") }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

/** A slider that saves only when the finger is lifted. */
@Composable
private fun SettingSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var position by remember(value) { mutableFloatStateOf(value) }
    Text(label(position))
    Slider(
        value = position,
        onValueChange = { position = it },
        onValueChangeFinished = { onCommit(position) },
        valueRange = range,
    )
}

private fun packageUri(context: Context): Uri = Uri.parse("package:${context.packageName}")

private fun appDetails(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

// Allowed for this app: repeating user-configured alerts need to run while the phone sleeps.
@SuppressLint("BatteryLife")
private fun requestUnrestricted(context: Context) {
    context.open(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context)),
    )
}

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "This setting is not available on this phone.", Toast.LENGTH_LONG).show()
    }
}
