package com.example.hardware

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.view.Choreographer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class BenchmarkSuiteType(val labelJa: String, val labelEn: String) {
    CPU("CPU ベンチ", "CPU"),
    GPU("GPU ベンチ", "GPU"),
    STORAGE("ストレージ", "Storage"),
    DISPLAY("ディスプレイ", "Display"),
    CAMERA("カメラ", "Camera")
}

data class BenchmarkRecord(
    val id: String,
    val type: BenchmarkSuiteType,
    val score: Int,
    val primaryMetric: String,
    val details: String,
    val timestampMs: Long
)

class BenchmarkEngine(private val context: Context) {
    private val historyFile = File(context.filesDir, "benchmark_history.json")

    fun loadHistory(): List<BenchmarkRecord> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(historyFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                BenchmarkRecord(
                    id = o.getString("id"),
                    type = BenchmarkSuiteType.valueOf(o.getString("type")),
                    score = o.getInt("score"),
                    primaryMetric = o.getString("primaryMetric"),
                    details = o.getString("details"),
                    timestampMs = o.getLong("timestampMs")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRecord(record: BenchmarkRecord): List<BenchmarkRecord> {
        val updated = (listOf(record) + loadHistory()).take(100)
        saveAll(updated)
        return updated
    }

    fun saveAll(records: List<BenchmarkRecord>) {
        val arr = JSONArray()
        records.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("type", r.type.name)
                put("score", r.score)
                put("primaryMetric", r.primaryMetric)
                put("details", r.details)
                put("timestampMs", r.timestampMs)
            })
        }
        historyFile.writeText(arr.toString(2))
    }

    suspend fun runCpuBenchmark(onProgress: (Float) -> Unit): BenchmarkRecord = withContext(Dispatchers.Default) {
        onProgress(0.1f)
        val t0 = System.nanoTime()
        runCpuWorkload(iterations = 180)
        val singleMs = (System.nanoTime() - t0) / 1_000_000.0
        onProgress(0.5f)

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val t1 = System.nanoTime()
        coroutineScope {
            (0 until cores).map {
                async(Dispatchers.Default) { runCpuWorkload(iterations = 140) }
            }.awaitAll()
        }
        val multiMs = (System.nanoTime() - t1) / 1_000_000.0
        onProgress(1f)

        val singleScore = (120_000.0 / singleMs.coerceAtLeast(1.0)).toInt()
        val multiScore = ((120_000.0 * cores) / multiMs.coerceAtLeast(1.0)).toInt()
        val totalScore = (singleScore + multiScore) / 2
        BenchmarkRecord(
            id = "cpu_${System.currentTimeMillis()}",
            type = BenchmarkSuiteType.CPU,
            score = totalScore,
            primaryMetric = "Single: $singleScore / Multi ($cores threads): $multiScore",
            details = "Single=${singleMs.toInt()}ms | Multi=${multiMs.toInt()}ms (SHA-256 + Trig + Prime sieve)",
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun runCpuWorkload(iterations: Int): Long {
        var acc = 0L
        val md = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(1024) { (it and 0xFF).toByte() }
        for (iter in 0 until iterations) {
            val digest = md.digest(block)
            block[0] = digest[0]
            var primes = 0
            for (n in 2..1200) {
                var isPrime = true
                var d = 2
                while (d * d <= n) {
                    if (n % d == 0) { isPrime = false; break }
                    d++
                }
                if (isPrime) primes++
            }
            val trig = (sin(iter * 0.13) * cos(iter * 0.27) * 1000.0).toLong()
            acc += primes + trig
        }
        return acc
    }

    suspend fun runGpuBenchmark(onProgress: (Float) -> Unit): BenchmarkRecord = withContext(Dispatchers.Default) {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val vers = IntArray(2)
        EGL14.eglInitialize(dpy, vers, 0, vers, 1)
        val cfgAttr = intArrayOf(
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numCfg = IntArray(1)
        EGL14.eglChooseConfig(dpy, cfgAttr, 0, configs, 0, 1, numCfg, 0)
        val surf = EGL14.eglCreatePbufferSurface(
            dpy, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 1080, EGL14.EGL_HEIGHT, 1080, EGL14.EGL_NONE), 0
        )
        val ctx = EGL14.eglCreateContext(
            dpy, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        EGL14.eglMakeCurrent(dpy, surf, surf, ctx)

        val vShader = """
            attribute vec2 aPos;
            uniform float uAngle;
            varying vec2 vUv;
            void main() {
                float c = cos(uAngle);
                float s = sin(uAngle);
                gl_Position = vec4(aPos.x * c - aPos.y * s, aPos.x * s + aPos.y * c, 0.0, 1.0);
                vUv = aPos * 0.5 + 0.5;
            }
        """.trimIndent()
        val fShader = """
            precision mediump float;
            varying vec2 vUv;
            uniform float uAngle;
            void main() {
                float wave = sin(vUv.x * 16.0 + uAngle) * cos(vUv.y * 16.0 - uAngle);
                gl_FragColor = vec4(vUv.x, abs(wave), vUv.y, 1.0);
            }
        """.trimIndent()

        val prog = linkProgram(vShader, fShader)
        val triCount = 400
        val coords = FloatArray(triCount * 6)
        val rnd = Random(42)
        for (i in 0 until triCount) {
            val cx = rnd.nextFloat() * 1.6f - 0.8f
            val cy = rnd.nextFloat() * 1.6f - 0.8f
            coords[i * 6] = cx; coords[i * 6 + 1] = cy + 0.14f
            coords[i * 6 + 2] = cx - 0.14f; coords[i * 6 + 3] = cy - 0.14f
            coords[i * 6 + 4] = cx + 0.14f; coords[i * 6 + 5] = cy - 0.14f
        }
        val vbo = ByteBuffer.allocateDirect(coords.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(coords); position(0)
        }

        GLES20.glViewport(0, 0, 1080, 1080)
        GLES20.glUseProgram(prog)
        val aPos = GLES20.glGetAttribLocation(prog, "aPos")
        val uAngle = GLES20.glGetUniformLocation(prog, "uAngle")
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, vbo)

        val frames = 90
        val tStart = System.nanoTime()
        for (f in 0 until frames) {
            GLES20.glClearColor(0.04f, 0.08f, 0.18f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUniform1f(uAngle, f * 0.12f)
            for (pass in 0 until 6) {
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, triCount * 3)
            }
            GLES20.glFinish()
            if (f % 10 == 0) onProgress((f + 1f) / frames)
        }
        val elapsedSec = (System.nanoTime() - tStart) / 1_000_000_000.0
        val fps = frames / elapsedSec.coerceAtLeast(0.001)
        val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "GLES2"

        GLES20.glDeleteProgram(prog)
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, surf)
        EGL14.eglDestroyContext(dpy, ctx)
        EGL14.eglTerminate(dpy)
        onProgress(1f)

        val score = (fps * 35.0).toInt()
        BenchmarkRecord(
            id = "gpu_${System.currentTimeMillis()}",
            type = BenchmarkSuiteType.GPU,
            score = score,
            primaryMetric = "${"%.1f".format(fps)} FPS (1080x1080 offscreen)",
            details = "Renderer: $renderer | ${frames * 6 * triCount} shaded tris in ${"%.2f".format(elapsedSec)}s",
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun runStorageBenchmark(onProgress: (Float) -> Unit): BenchmarkRecord = withContext(Dispatchers.IO) {
        val testFile = File(context.cacheDir, "klyvo_bench_io.bin")
        val sizeBytes = 32 * 1024 * 1024 // 32 MB
        val chunk = ByteArray(1024 * 1024) { (it and 0xFF).toByte() }
        onProgress(0.15f)

        val wStart = System.nanoTime()
        RandomAccessFile(testFile, "rw").use { raf ->
            repeat(32) { raf.write(chunk) }
            raf.fd.sync()
        }
        val wSec = (System.nanoTime() - wStart) / 1_000_000_000.0
        val seqWriteMb = 32.0 / wSec.coerceAtLeast(0.001)
        onProgress(0.55f)

        val rStart = System.nanoTime()
        val readBuf = ByteArray(1024 * 1024)
        testFile.inputStream().use { inp ->
            while (inp.read(readBuf) > 0) { /* read */ }
        }
        val rSec = (System.nanoTime() - rStart) / 1_000_000_000.0
        val seqReadMb = 32.0 / rSec.coerceAtLeast(0.001)
        onProgress(0.8f)

        val rndOps = 800
        val block4k = ByteArray(4096) { 0x5A }
        val rndStart = System.nanoTime()
        RandomAccessFile(testFile, "rw").use { raf ->
            val rnd = Random(7)
            repeat(rndOps) {
                val pos = (rnd.nextInt(sizeBytes / 4096) * 4096).toLong()
                raf.seek(pos)
                raf.write(block4k)
            }
            raf.fd.sync()
        }
        val rndSec = (System.nanoTime() - rndStart) / 1_000_000_000.0
        val iops4k = (rndOps / rndSec.coerceAtLeast(0.001)).toInt()
        testFile.delete()
        onProgress(1f)

        val score = (seqWriteMb * 2.5 + seqReadMb * 1.5 + iops4k * 0.25).toInt()
        BenchmarkRecord(
            id = "stg_${System.currentTimeMillis()}",
            type = BenchmarkSuiteType.STORAGE,
            score = score,
            primaryMetric = "Write ${"%.1f".format(seqWriteMb)} MB/s | Read ${"%.1f".format(seqReadMb)} MB/s",
            details = "Random 4K Write: $iops4k IOPS (32 MB sync test)",
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun runDisplayBenchmark(onProgress: (Float) -> Unit): BenchmarkRecord = withContext(Dispatchers.Main) {
        val frameDeltasMs = mutableListOf<Double>()
        val targetFrames = 90
        suspendCancellableCoroutine<Unit> { cont ->
            var lastNs = 0L
            var count = 0
            val cb = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    if (lastNs != 0L) {
                        frameDeltasMs.add((frameTimeNanos - lastNs) / 1_000_000.0)
                    }
                    lastNs = frameTimeNanos
                    count++
                    onProgress((count.toFloat() / targetFrames).coerceIn(0f, 1f))
                    if (count < targetFrames && cont.isActive) {
                        Choreographer.getInstance().postFrameCallback(this)
                    } else if (cont.isActive) {
                        cont.resume(Unit)
                    }
                }
            }
            Choreographer.getInstance().postFrameCallback(cb)
        }
        val avgMs = frameDeltasMs.average().takeIf { !it.isNaN() } ?: 16.6
        val fps = 1000.0 / avgMs.coerceAtLeast(1.0)
        val sorted = frameDeltasMs.sorted()
        val p99 = sorted.getOrElse((sorted.size * 0.99).toInt().coerceAtMost(sorted.lastIndex)) { avgMs }
        val jankCount = frameDeltasMs.count { it > avgMs * 1.45 }
        val score = ((fps * 20.0) - jankCount * 5).toInt().coerceAtLeast(100)
        BenchmarkRecord(
            id = "dsp_${System.currentTimeMillis()}",
            type = BenchmarkSuiteType.DISPLAY,
            score = score,
            primaryMetric = "${"%.1f".format(fps)} Hz VSync (${"%.2f".format(avgMs)} ms/frame)",
            details = "P99 frame: ${"%.2f".format(p99)} ms | Janky frames: $jankCount/${frameDeltasMs.size}",
            timestampMs = System.currentTimeMillis()
        )
    }

    suspend fun runCameraBenchmark(hasPermission: Boolean, onProgress: (Float) -> Unit): BenchmarkRecord =
        withContext(Dispatchers.IO) {
            onProgress(0.25f)
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val ids = cm.cameraIdList
            var totalScore = 0
            val summaries = mutableListOf<String>()

            ids.forEachIndexed { idx, id ->
                val chars = cm.getCameraCharacteristics(id)
                val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_BACK -> "Back"
                    CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    else -> "External"
                }
                val hwLevel = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                    else -> "LEGACY"
                }
                val pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val mp = if (pixelSize != null) (pixelSize.width.toLong() * pixelSize.height) / 1_000_000.0 else 0.0
                val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                val maxFps = fpsRanges?.maxOfOrNull { it.upper } ?: 30
                val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
                val hasRaw = CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps
                val levelBonus = when (hwLevel) {
                    "LEVEL_3" -> 450; "FULL" -> 350; "LIMITED" -> 200; else -> 100
                }
                totalScore += levelBonus + (mp * 12).toInt() + maxFps * 4 + if (hasRaw) 120 else 0
                summaries.add("#$id($facing,$hwLevel,${"%.1f".format(mp)}MP,${maxFps}fps${if (hasRaw) ",RAW" else ""})")
                onProgress(0.25f + 0.7f * ((idx + 1f) / ids.size.coerceAtLeast(1)))
            }
            onProgress(1f)
            val permNote = if (hasPermission) "Permission Granted" else "Metadata Probe Only"
            BenchmarkRecord(
                id = "cam_${System.currentTimeMillis()}",
                type = BenchmarkSuiteType.CAMERA,
                score = totalScore.coerceAtLeast(50),
                primaryMetric = "${ids.size} camera sensor(s) | $permNote",
                details = summaries.joinToString(" • ").ifBlank { "No camera hardware reported" },
                timestampMs = System.currentTimeMillis()
            )
        }

    private fun linkProgram(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        return p
    }
}
