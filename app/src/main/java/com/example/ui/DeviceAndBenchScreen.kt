package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.hardware.BenchmarkSuiteType
import com.example.hardware.HardwareSnapshot
import com.example.hardware.ManufacturerLogoBadge
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.DateFormat
import java.util.Date

@Composable
fun DeviceAndBenchScreen(vm: KlyvoViewModel) {
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    var subTab by remember { mutableIntStateOf(0) }
    if (subTab != 0) BackHandler { subTab = 0 }

    val hardwareLabel = remember(langCode) { vm.t("device_hardware") }
    val benchLabel = remember(langCode) { vm.t("device_bench") }
    val availableTabs = buildList {
        if (BuildConfig.FEATURE_HARDWARE) add(hardwareLabel)
        if (BuildConfig.FEATURE_BENCHMARK) add(benchLabel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        EditorialRuleTabs(
            tabs = availableTabs,
            selectedIndex = subTab.coerceIn(0, (availableTabs.size - 1).coerceAtLeast(0)),
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(10.dp))

        val label = availableTabs.getOrNull(subTab) ?: ""
        when (label) {
            hardwareLabel -> HardwareSpecsTab(vm)
            benchLabel -> BenchmarkTab(vm)
        }
    }
}

@Composable
private fun HardwareSpecsTab(vm: KlyvoViewModel) {
    val context = LocalContext.current
    val snap by vm.hardwareSnapshot.collectAsStateWithLifecycle()
    var liveSensors by remember { mutableStateOf(false) }
    val sensorReadings = remember { mutableStateMapOf<Int, String>() }

    DisposableEffect(liveSensors) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                sensorReadings[event.sensor.type] = event.values.take(3).joinToString(", ") { "%.2f".format(it) }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        if (liveSensors) {
            listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_LIGHT, Sensor.TYPE_PRESSURE).forEach { type ->
                sm.getDefaultSensor(type)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            }
        }
        onDispose {
            sm.unregisterListener(listener)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val s: HardwareSnapshot? = snap
        if (s == null) {
            Text(vm.t("device_collecting"))
            return@Column
        }

        EditorialBand {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ManufacturerLogoBadge(vendorName = s.manufacturer, size = 50.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text("${s.manufacturer} ${s.model}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("SoC: ${s.socManufacturer} ${s.socModel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ManufacturerLogoBadge(vendorName = s.socManufacturer, size = 44.dp)
                IconButton(onClick = { vm.refreshHardware() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = vm.t("common_refresh"))
                }
            }
        }

        EditorialPanel(title = "${vm.t("device_soc_cpu")} (${s.cpuCores})", indexLabel = "HW-01") {
            EditorialSpecRow("SoC", "${s.socManufacturer} ${s.socModel}")
            EditorialSpecRow("Architecture", s.cpuArchitecture)
            EditorialSpecRow("Implementer", s.cpuImplementer)
            EditorialSpecRow("ABIs", s.supportedAbis.joinToString(", "))
            EditorialSpecRow("BogoMIPS", s.bogomips, showDivider = s.cpuFeatures.isNotBlank())
            if (s.cpuFeatures.isNotBlank()) {
                EditorialSpecRow("ISA Features", s.cpuFeatures, showDivider = false)
            }
            Spacer(Modifier.height(8.dp))
            s.coreFreqs.forEach { core ->
                val max = core.maxKhz.coerceAtLeast(1L)
                val frac = (core.curKhz.toFloat() / max.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("CPU${core.coreIndex}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(48.dp))
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${core.curKhz / 1000}/${core.maxKhz / 1000} MHz (${core.governor})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                    )
                }
            }
        }

        EditorialPanel(title = vm.t("device_gpu_disp"), indexLabel = "HW-02") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ManufacturerLogoBadge(vendorName = s.glVendor, size = 36.dp)
                Column {
                    Text(s.glRenderer, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${s.glVendor} • ${s.glVersion}", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            EditorialSpecRow("Resolution", "${s.screenWidthPx} x ${s.screenHeightPx} px (${s.densityDpi} dpi)")
            EditorialSpecRow("Size / Refresh", "${s.screenInches}\" • ${s.refreshRateHz.toInt()} Hz (${s.supportedRefreshRates.joinToString { "${it.toInt()}Hz" }})")
            EditorialSpecRow("HDR / Wide Gamut", "HDR=${s.hdrSupported}, WideColor=${s.wideColorGamut}", showDivider = false)
        }

        EditorialPanel(title = vm.t("device_os"), indexLabel = "HW-03") {
            EditorialSpecRow("Model / Device", "${s.brand} ${s.model} (${s.device})")
            EditorialSpecRow("Board / Hardware", "${s.board} / ${s.hardware}")
            EditorialSpecRow("Android / API", "Android ${s.androidVersion} (API ${s.apiLevel})")
            EditorialSpecRow("Security Patch", s.securityPatch)
            EditorialSpecRow("Bootloader", s.bootloader)
            EditorialSpecRow("Build ID", s.buildId)
            EditorialSpecRow("Kernel", s.kernelRelease)
            EditorialSpecRow("ART / VM", s.javaVmVersion)
            EditorialSpecRow("Fingerprint", s.fingerprint, showDivider = false)
        }

        EditorialPanel(title = vm.t("device_mem_storage"), indexLabel = "HW-04") {
            val ramUsed = (s.ramTotalBytes - s.ramAvailableBytes).coerceAtLeast(0L)
            val ramPct = if (s.ramTotalBytes > 0) ramUsed.toFloat() / s.ramTotalBytes else 0f
            Text("RAM: ${formatBytes(ramUsed)} / ${formatBytes(s.ramTotalBytes)} (Avail: ${formatBytes(s.ramAvailableBytes)})", style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { ramPct }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            EditorialSpecRow("Swap Total", formatBytes(s.swapTotalBytes))
            EditorialSpecRow("Internal Storage", "${formatBytes(s.internalFreeBytes)} / ${formatBytes(s.internalTotalBytes)}", showDivider = s.partitions.isNotEmpty())
            if (s.partitions.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Block Mounts (${s.partitions.size}):", style = MaterialTheme.typography.labelMedium)
                s.partitions.take(8).forEach { m ->
                    Text(m, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        EditorialPanel(title = vm.t("device_battery_thermal"), indexLabel = "HW-05") {
            EditorialSpecRow("Charge", "${s.batteryLevelPct}% (${s.batteryStatus})")
            EditorialSpecRow("Health / Tech", "${s.batteryHealth} / ${s.batteryTech}")
            EditorialSpecRow("Temp / Voltage", "${s.batteryTempC} °C • ${s.batteryVoltageMv} mV • ${s.batteryCurrentMa} mA", showDivider = s.thermalZones.isNotEmpty())
            s.thermalZones.forEachIndexed { i, tz ->
                EditorialSpecRow("Thermal: ${tz.type}", "${"%.1f".format(tz.tempCelsius)} °C", showDivider = i < s.thermalZones.lastIndex)
            }
        }

        EditorialPanel(title = "${vm.t("device_sensors")} (${s.sensors.size})", indexLabel = "HW-06") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(vm.t("device_live_sensor"), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = liveSensors, onCheckedChange = { liveSensors = it })
            }
            if (liveSensors && sensorReadings.isNotEmpty()) {
                sensorReadings.forEach { (type, vals) ->
                    EditorialSpecRow("Live Type $type", vals)
                }
            }
            Spacer(Modifier.height(6.dp))
            s.sensors.take(25).forEachIndexed { i, sen ->
                EditorialSpecRow(sen.name, "${sen.vendor} • ${sen.powerMa} mA", showDivider = i < minOf(24, s.sensors.lastIndex))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BenchmarkTab(vm: KlyvoViewModel) {
    val context = LocalContext.current
    val running by vm.runningBenchmark.collectAsStateWithLifecycle()
    val progress by vm.benchmarkProgress.collectAsStateWithLifecycle()
    val history by vm.benchmarkHistory.collectAsStateWithLifecycle()
    var showDisplayTestDialog by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.runBenchmark(BenchmarkSuiteType.CAMERA, hasCameraPermission = granted)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (running != null) {
            EditorialPanel(title = "${vm.t("device_running")} (${vm.t("bench_${running!!.name.lowercase()}_title")})") {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            }
        }

        val suites = listOf(
            BenchmarkSuiteType.CPU to Icons.Filled.Memory,
            BenchmarkSuiteType.GPU to Icons.Filled.Speed,
            BenchmarkSuiteType.STORAGE to Icons.Filled.SdStorage,
            BenchmarkSuiteType.DISPLAY to Icons.Filled.DisplaySettings,
            BenchmarkSuiteType.CAMERA to Icons.Filled.CameraAlt
        )

        suites.forEach { (type, icon) ->
            val keyBase = "bench_${type.name.lowercase()}"
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vm.t("${keyBase}_title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(vm.t("${keyBase}_desc"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            enabled = running == null,
                            shape = RoundedCornerShape(8.dp),
                            onClick = {
                                if (type == BenchmarkSuiteType.CAMERA) {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                    if (granted) vm.runBenchmark(type, true)
                                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    vm.runBenchmark(type, false)
                                }
                            },
                            modifier = Modifier.testTag("run_bench_${type.name.lowercase()}")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(vm.t("device_run"))
                        }
                    }
                    if (type == BenchmarkSuiteType.DISPLAY) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showDisplayTestDialog = true }, shape = RoundedCornerShape(8.dp)) {
                            Text(vm.t("device_display_test"))
                        }
                    }
                }
            }
        }

        EditorialPanel(title = "${vm.t("device_bench_history")} (${history.size})", indexLabel = "LOG") {
            if (history.isEmpty()) {
                Text(vm.t("device_no_history"), style = MaterialTheme.typography.bodySmall)
            } else {
                history.take(20).forEachIndexed { idx, rec ->
                    val ts = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(rec.timestampMs))
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${vm.t("bench_${rec.type.name.lowercase()}_title")}: ${rec.score}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(ts, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(rec.primaryMetric, style = MaterialTheme.typography.bodySmall)
                        Text(rec.details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (idx < minOf(19, history.lastIndex)) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showDisplayTestDialog) {
        AlertDialog(
            onDismissRequest = { showDisplayTestDialog = false },
            title = { Text(vm.t("device_color_test_title")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp))
                            .background(Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)))
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp))
                            .background(Brush.horizontalGradient(listOf(Color.Black, Color.DarkGray, Color.Gray, Color.LightGray, Color.White)))
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showDisplayTestDialog = false }) { Text(vm.t("common_close")) } }
        )
    }
}
