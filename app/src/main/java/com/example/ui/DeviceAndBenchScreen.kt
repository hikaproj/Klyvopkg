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
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

    val cpuzLabel = remember(langCode) { vm.t("device_cpuz") }
    val benchLabel = remember(langCode) { vm.t("device_bench") }
    val availableTabs = buildList {
        if (BuildConfig.FEATURE_CPUZ) add(cpuzLabel)
        if (BuildConfig.FEATURE_BENCHMARK) add(benchLabel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        PixelPillTabs(
            tabs = availableTabs,
            selectedIndex = subTab.coerceIn(0, (availableTabs.size - 1).coerceAtLeast(0)),
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(10.dp))

        val label = availableTabs.getOrNull(subTab) ?: ""
        when (label) {
            cpuzLabel -> CpuZHardwareTab(vm)
            benchLabel -> BenchmarkTab(vm)
        }
    }
}

@Composable
private fun CpuZHardwareTab(vm: KlyvoViewModel) {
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
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val s: HardwareSnapshot? = snap
        if (s == null) {
            Text("Collecting hardware info...")
            return@Column
        }

        // OEM + SoC Header with Vector Manufacturer Logos
        PixelSectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ManufacturerLogoBadge(vendorName = s.manufacturer, size = 50.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text("${s.manufacturer} ${s.model}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("SoC: ${s.socManufacturer} ${s.socModel}", style = MaterialTheme.typography.bodySmall)
                }
                ManufacturerLogoBadge(vendorName = s.socManufacturer, size = 44.dp)
                IconButton(onClick = { vm.refreshHardware() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = vm.t("common_refresh"))
                }
            }
        }

        PixelSectionCard(title = "SoC & CPU Cores (${s.cpuCores} cores)") {
            PixelKeyValueRow("SoC", "${s.socManufacturer} ${s.socModel}")
            PixelKeyValueRow("Architecture", s.cpuArchitecture)
            PixelKeyValueRow("Implementer", s.cpuImplementer)
            PixelKeyValueRow("ABIs", s.supportedAbis.joinToString(", "))
            PixelKeyValueRow("BogoMIPS", s.bogomips)
            if (s.cpuFeatures.isNotBlank()) {
                PixelKeyValueRow("ISA Features", s.cpuFeatures)
            }
            Spacer(Modifier.height(6.dp))
            s.coreFreqs.forEach { core ->
                val max = core.maxKhz.coerceAtLeast(1L)
                val frac = (core.curKhz.toFloat() / max.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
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

        PixelSectionCard(title = "GPU & Display") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ManufacturerLogoBadge(vendorName = s.glVendor, size = 36.dp)
                Column {
                    Text(s.glRenderer, style = MaterialTheme.typography.titleSmall)
                    Text("${s.glVendor} • ${s.glVersion}", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            PixelKeyValueRow("Resolution", "${s.screenWidthPx} x ${s.screenHeightPx} px (${s.densityDpi} dpi)")
            PixelKeyValueRow("Size / Refresh", "${s.screenInches}\" • ${s.refreshRateHz.toInt()} Hz (modes: ${s.supportedRefreshRates.joinToString { "${it.toInt()}Hz" }})")
            PixelKeyValueRow("HDR / Wide Gamut", "HDR=${s.hdrSupported}, WideColor=${s.wideColorGamut}")
        }

        PixelSectionCard(title = "Device & Android OS") {
            PixelKeyValueRow("Model / Device", "${s.brand} ${s.model} (${s.device})")
            PixelKeyValueRow("Board / Hardware", "${s.board} / ${s.hardware}")
            PixelKeyValueRow("Android / API", "Android ${s.androidVersion} (API ${s.apiLevel})")
            PixelKeyValueRow("Security Patch", s.securityPatch)
            PixelKeyValueRow("Bootloader", s.bootloader)
            PixelKeyValueRow("Build ID", s.buildId)
            PixelKeyValueRow("Kernel", s.kernelRelease)
            PixelKeyValueRow("ART / VM", s.javaVmVersion)
            PixelKeyValueRow("Fingerprint", s.fingerprint)
        }

        PixelSectionCard(title = "Memory, Storage & Partitions") {
            val ramUsed = (s.ramTotalBytes - s.ramAvailableBytes).coerceAtLeast(0L)
            val ramPct = if (s.ramTotalBytes > 0) ramUsed.toFloat() / s.ramTotalBytes else 0f
            Text("RAM: ${formatBytes(ramUsed)} / ${formatBytes(s.ramTotalBytes)} (Avail: ${formatBytes(s.ramAvailableBytes)})", style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { ramPct }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            PixelKeyValueRow("Swap Total", formatBytes(s.swapTotalBytes))
            PixelKeyValueRow("Internal Storage", "${formatBytes(s.internalFreeBytes)} free / ${formatBytes(s.internalTotalBytes)}")
            if (s.partitions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Block Mounts (${s.partitions.size}):", style = MaterialTheme.typography.labelMedium)
                s.partitions.take(8).forEach { m ->
                    Text(m, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        PixelSectionCard(title = "Battery & Thermal Zones") {
            PixelKeyValueRow("Charge", "${s.batteryLevelPct}% (${s.batteryStatus})")
            PixelKeyValueRow("Health / Tech", "${s.batteryHealth} / ${s.batteryTech}")
            PixelKeyValueRow("Temp / Voltage", "${s.batteryTempC} °C • ${s.batteryVoltageMv} mV • ${s.batteryCurrentMa} mA")
            s.thermalZones.forEach { tz ->
                PixelKeyValueRow("Thermal: ${tz.type}", "${"%.1f".format(tz.tempCelsius)} °C")
            }
        }

        PixelSectionCard(title = "Sensors (${s.sensors.size})") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Live Sensor Stream", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = liveSensors, onCheckedChange = { liveSensors = it })
            }
            if (liveSensors && sensorReadings.isNotEmpty()) {
                sensorReadings.forEach { (type, vals) ->
                    PixelKeyValueRow("Live Type $type", vals)
                }
            }
            Spacer(Modifier.height(6.dp))
            s.sensors.take(25).forEach { sen ->
                PixelKeyValueRow(sen.name, "${sen.vendor} • ${sen.powerMa} mA")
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
            PixelSectionCard(title = "Running ${running!!.labelEn} Benchmark...") {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            }
        }

        val suites = listOf(
            Triple(BenchmarkSuiteType.CPU, Icons.Filled.Memory, "Single & Multi-thread SHA-256, matrix & prime compute"),
            Triple(BenchmarkSuiteType.GPU, Icons.Filled.Speed, "OpenGL ES 2.0 1080x1080 offscreen shaded triangle pipeline"),
            Triple(BenchmarkSuiteType.STORAGE, Icons.Filled.SdStorage, "32 MB fsync sequential R/W & 4K random IOPS"),
            Triple(BenchmarkSuiteType.DISPLAY, Icons.Filled.DisplaySettings, "90-frame Choreographer VSync pacing & P99 jank"),
            Triple(BenchmarkSuiteType.CAMERA, Icons.Filled.CameraAlt, "Camera2 sensor capability, RAW, FPS range & hardware level")
        )

        suites.forEach { (type, icon, desc) ->
            PixelSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${type.labelJa} (${type.labelEn})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        enabled = running == null,
                        onClick = {
                            if (type == BenchmarkSuiteType.CAMERA) {
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    vm.runBenchmark(type, true)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            } else {
                                vm.runBenchmark(type, false)
                            }
                        },
                        modifier = Modifier.testTag("run_bench_${type.name.lowercase()}")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Run")
                    }
                }
                if (type == BenchmarkSuiteType.DISPLAY) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { showDisplayTestDialog = true }) {
                        Text("Open Color Gradient & Uniformity Test")
                    }
                }
            }
        }

        PixelSectionCard(title = "Benchmark History (${history.size})") {
            if (history.isEmpty()) {
                Text("No benchmark runs recorded yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                history.take(20).forEach { rec ->
                    val ts = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(rec.timestampMs))
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${rec.type.labelEn}: ${rec.score} pts", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text(ts, style = MaterialTheme.typography.labelSmall)
                        }
                        Text(rec.primaryMetric, style = MaterialTheme.typography.bodySmall)
                        Text(rec.details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showDisplayTestDialog) {
        AlertDialog(
            onDismissRequest = { showDisplayTestDialog = false },
            title = { Text("Display Color Gradient & Grayscale Test") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp))
                            .background(Brush.horizontalGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)))
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp))
                            .background(Brush.horizontalGradient(listOf(Color.Black, Color.DarkGray, Color.Gray, Color.LightGray, Color.White)))
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showDisplayTestDialog = false }) { Text(vm.t("common_close")) } }
        )
    }
}
