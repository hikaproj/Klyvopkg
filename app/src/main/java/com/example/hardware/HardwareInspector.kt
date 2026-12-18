package com.example.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.system.Os
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

data class CpuCoreFreq(
    val coreIndex: Int,
    val curKhz: Long,
    val minKhz: Long,
    val maxKhz: Long,
    val governor: String
)

data class ThermalZoneReading(
    val type: String,
    val tempCelsius: Float
)

data class SensorItemInfo(
    val name: String,
    val vendor: String,
    val type: Int,
    val typeName: String,
    val powerMa: Float,
    val maxRange: Float,
    val resolution: Float
)

data class HardwareSnapshot(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val board: String,
    val hardware: String,
    val socManufacturer: String,
    val socModel: String,
    val cpuCores: Int,
    val cpuArchitecture: String,
    val cpuImplementer: String,
    val cpuFeatures: String,
    val bogomips: String,
    val supportedAbis: List<String>,
    val coreFreqs: List<CpuCoreFreq>,
    val androidVersion: String,
    val apiLevel: Int,
    val securityPatch: String,
    val buildId: String,
    val bootloader: String,
    val fingerprint: String,
    val kernelRelease: String,
    val kernelVersion: String,
    val javaVmVersion: String,
    val glVendor: String,
    val glRenderer: String,
    val glVersion: String,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val densityDpi: Int,
    val screenInches: Double,
    val refreshRateHz: Float,
    val supportedRefreshRates: List<Float>,
    val hdrSupported: Boolean,
    val wideColorGamut: Boolean,
    val ramTotalBytes: Long,
    val ramAvailableBytes: Long,
    val swapTotalBytes: Long,
    val internalTotalBytes: Long,
    val internalFreeBytes: Long,
    val batteryLevelPct: Int,
    val batteryStatus: String,
    val batteryHealth: String,
    val batteryTempC: Float,
    val batteryVoltageMv: Int,
    val batteryCurrentMa: Int,
    val batteryTech: String,
    val thermalZones: List<ThermalZoneReading>,
    val sensors: List<SensorItemInfo>,
    val partitions: List<String>
)

class HardwareInspector(private val context: Context) {

    suspend fun collectSnapshot(): HardwareSnapshot = withContext(Dispatchers.IO) {
        val cpuInfo = parseProcCpuInfo()
        val memInfo = parseProcMemInfo()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)

        val (glVendor, glRenderer, glVersion) = probeOpenGlInfo()

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = context.resources.displayMetrics
        @Suppress("DEPRECATION")
        val display = wm.defaultDisplay
        val widthPx = dm.widthPixels
        val heightPx = dm.heightPixels
        val xIn = widthPx / dm.xdpi.coerceAtLeast(1f)
        val yIn = heightPx / dm.ydpi.coerceAtLeast(1f)
        val inches = (hypot(xIn.toDouble(), yIn.toDouble()) * 10.0).roundToInt() / 10.0
        val refreshRate = display?.refreshRate ?: 60f
        val supportedRates = display?.supportedModes?.map { it.refreshRate }?.distinct()?.sorted() ?: listOf(refreshRate)
        val hdrSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            (display?.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true)
        } else false
        val wideColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.resources.configuration.isScreenWideColorGamut
        } else false

        val stat = StatFs(Environment.getDataDirectory().path)
        val cores = Runtime.getRuntime().availableProcessors()
        val coreFreqs = (0 until cores).map { idx -> readCoreFreq(idx) }

        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val statusCode = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, 0) ?: 0
        val healthCode = batIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0
        val tempTenth = batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = batIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion"
        val currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)

        val uname = try { Os.uname() } catch (_: Exception) { null }
        val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER else ""
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else ""

        val sensorMgr = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensors = sensorMgr.getSensorList(Sensor.TYPE_ALL).map { s ->
            SensorItemInfo(
                name = s.name,
                vendor = s.vendor,
                type = s.type,
                typeName = s.stringType.ifBlank { "type_${s.type}" },
                powerMa = s.power,
                maxRange = s.maximumRange,
                resolution = s.resolution
            )
        }

        HardwareSnapshot(
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            model = Build.MODEL,
            device = Build.DEVICE,
            board = Build.BOARD,
            hardware = Build.HARDWARE,
            socManufacturer = socMfg.ifBlank { inferSocVendor(cpuInfo["Hardware"] ?: Build.HARDWARE) },
            socModel = socModel.ifBlank { cpuInfo["Hardware"] ?: Build.HARDWARE },
            cpuCores = cores,
            cpuArchitecture = cpuInfo["CPU architecture"] ?: System.getProperty("os.arch").orEmpty(),
            cpuImplementer = cpuInfo["CPU implementer"] ?: cpuInfo["vendor_id"] ?: "ARM/Generic",
            cpuFeatures = cpuInfo["Features"] ?: cpuInfo["flags"] ?: "",
            bogomips = cpuInfo["BogoMIPS"] ?: cpuInfo["bogomips"] ?: "-",
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            coreFreqs = coreFreqs,
            androidVersion = Build.VERSION.RELEASE,
            apiLevel = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            buildId = Build.DISPLAY,
            bootloader = Build.BOOTLOADER,
            fingerprint = Build.FINGERPRINT,
            kernelRelease = uname?.release ?: System.getProperty("os.version").orEmpty(),
            kernelVersion = uname?.version ?: "",
            javaVmVersion = System.getProperty("java.vm.version").orEmpty(),
            glVendor = glVendor,
            glRenderer = glRenderer,
            glVersion = glVersion,
            screenWidthPx = widthPx,
            screenHeightPx = heightPx,
            densityDpi = dm.densityDpi,
            screenInches = inches,
            refreshRateHz = refreshRate,
            supportedRefreshRates = supportedRates,
            hdrSupported = hdrSupported,
            wideColorGamut = wideColor,
            ramTotalBytes = memInfo["MemTotal"] ?: mi.totalMem,
            ramAvailableBytes = memInfo["MemAvailable"] ?: mi.availMem,
            swapTotalBytes = memInfo["SwapTotal"] ?: 0L,
            internalTotalBytes = stat.totalBytes,
            internalFreeBytes = stat.availableBytes,
            batteryLevelPct = pct,
            batteryStatus = batteryStatusLabel(statusCode),
            batteryHealth = batteryHealthLabel(healthCode),
            batteryTempC = tempTenth / 10f,
            batteryVoltageMv = voltageMv,
            batteryCurrentMa = currentUa / 1000,
            batteryTech = tech,
            thermalZones = readThermalZones(),
            sensors = sensors,
            partitions = readMounts()
        )
    }

    private fun readCoreFreq(idx: Int): CpuCoreFreq {
        val base = "/sys/devices/system/cpu/cpu$idx/cpufreq"
        fun readLong(name: String): Long = try {
            File("$base/$name").readText().trim().toLongOrNull() ?: 0L
        } catch (_: Exception) { 0L }
        val gov = try {
            File("$base/scaling_governor").readText().trim()
        } catch (_: Exception) { "N/A" }
        return CpuCoreFreq(
            coreIndex = idx,
            curKhz = readLong("scaling_cur_freq"),
            minKhz = readLong("cpuinfo_min_freq"),
            maxKhz = readLong("cpuinfo_max_freq"),
            governor = gov
        )
    }

    private fun parseProcCpuInfo(): Map<String, String> {
        val map = linkedMapOf<String, String>()
        try {
            File("/proc/cpuinfo").readLines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim()
                    val v = line.substring(idx + 1).trim()
                    if (!map.containsKey(k) && v.isNotEmpty()) map[k] = v
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun parseProcMemInfo(): Map<String, Long> {
        val map = linkedMapOf<String, Long>()
        try {
            File("/proc/meminfo").readLines().forEach { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val key = parts[0].trimEnd(':')
                    val kb = parts[1].toLongOrNull() ?: return@forEach
                    map[key] = kb * 1024L
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun readThermalZones(): List<ThermalZoneReading> {
        val list = mutableListOf<ThermalZoneReading>()
        try {
            val dir = File("/sys/class/thermal")
            dir.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.sortedBy { it.name }?.take(16)?.forEach { z ->
                val type = runCatching { File(z, "type").readText().trim() }.getOrDefault(z.name)
                val raw = runCatching { File(z, "temp").readText().trim().toFloatOrNull() }.getOrNull()
                if (raw != null && raw > 0f) {
                    val c = if (raw > 1000f) raw / 1000f else raw
                    list.add(ThermalZoneReading(type, c))
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun readMounts(): List<String> {
        return try {
            File("/proc/mounts").readLines()
                .filter { it.startsWith("/dev/") }
                .take(24)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun probeOpenGlInfo(): Triple<String, String, String> {
        return try {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val vers = IntArray(2)
            EGL14.eglInitialize(dpy, vers, 0, vers, 1)
            val configAttr = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            EGL14.eglChooseConfig(dpy, configAttr, 0, configs, 0, 1, numConfig, 0)
            val surf = EGL14.eglCreatePbufferSurface(
                dpy, configs[0],
                intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE), 0
            )
            val ctx = EGL14.eglCreateContext(
                dpy, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
            )
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
            val version = GLES20.glGetString(GLES20.GL_VERSION) ?: "OpenGL ES"
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglTerminate(dpy)
            Triple(vendor, renderer, version)
        } catch (_: Exception) {
            Triple("Unknown", "OpenGL ES", "N/A")
        }
    }

    private fun inferSocVendor(hw: String): String {
        val l = hw.lowercase()
        return when {
            l.contains("qcom") || l.contains("qualcomm") || l.contains("sm") || l.contains("sdm") -> "Qualcomm"
            l.contains("mt") || l.contains("mediatek") -> "MediaTek"
            l.contains("exynos") || l.contains("s5e") -> "Samsung"
            l.contains("tensor") || l.contains("gs") || l.contains("zuma") -> "Google"
            l.contains("kirin") || l.contains("hi") -> "HiSilicon"
            l.contains("unisoc") || l.contains("ums") -> "UNISOC"
            else -> Build.MANUFACTURER
        }
    }

    private fun batteryStatusLabel(code: Int): String = when (code) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
        BatteryManager.BATTERY_STATUS_FULL -> "Full"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
        else -> "Unknown"
    }

    private fun batteryHealthLabel(code: Int): String = when (code) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        else -> "Unknown"
    }
}
