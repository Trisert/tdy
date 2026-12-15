package ly.anoma.hex.speech

import android.content.Context
import android.os.Build
import java.io.File
import ly.anoma.hex.BuildConfig

/**
 * Tdy's bridge to CrispASR (Cohere Transcribe 2.0 Nano).
 *
 * `libcrispbridge.so` (built from `cpp/crisp_bridge.c`) links nothing from CrispASR: it dlopens the six prebuilt
 * libraries from [engineDir] and resolves their symbols at run time. `libggml-vulkan.so` is the patched ggml build
 * with a persistent `VkPipelineCache` (`GGML_VK_PIPELINE_CACHE`), so the first Vulkan transcription of a process
 * loads the compiled pipelines instead of recompiling them. The bridge registers its natives on this class in
 * `JNI_OnLoad`, so the class name `ly.anoma.hex.speech.CrispEngine` must stay as it is.
 *
 * One engine per process: [load] is idempotent. Sessions are not thread-safe and are used from one thread at a time.
 */
internal object CrispEngine {
    private const val TAG = "HexCrisp"

    @Volatile private var bridgeLoaded = false
    @Volatile private var engineLoaded = false

    /** The fast CrispASR build needs int8 dot product, int8 matrix multiply and half-precision (armv8.2+ features). */
    internal fun supported(cpuinfo: String = readCpuinfo()): Boolean {
        val features = cpuinfo.lineSequence()
            .filter { it.startsWith("Features") }
            .flatMap { it.substringAfter(':').trim().split(' ') }
            .toSet()
        return features.containsAll(REQUIRED_FEATURES)
    }

    private fun readCpuinfo(): String = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")

    /** Where the six engine libraries live, copied out of the APK's `assets/engine/fast/` (stored there as `.pack`
     * so the engine compresses in the APK; the install step restores the `.so` names). */
    @Synchronized fun engineDir(app: Context): File = File(app.filesDir, "speech/crisp/fast").apply { mkdirs() }

    /**
     * Copies the engine libraries from the APK into [engineDir] once per install or update, as dlopen can only read
     * them from app-private storage. Overwrites every library when the app update time or engine version changes, so
     * an update that changes the engine never mixes old and new libraries. Returns the directory.
     */
    @Synchronized fun installEngine(app: Context): File {
        val out = engineDir(app)
        val stamp = File(app.filesDir, "speech/crisp/engine.stamp")
        val want = "vk-pipeline-cache-1 " + app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        val entries = app.assets.list("engine/fast").orEmpty().filter { it.endsWith(".pack") }.sorted()
        check(entries.isNotEmpty()) { "No CrispASR engine for this CPU was packaged in the app" }
        val names = entries.map { it.removeSuffix(".pack") }.toSet()
        val stale = out.listFiles()?.any { it.isFile && it.name !in names } == true
        if (stamp.exists() && stamp.readText() == want && !stale && names.all { File(out, it).length() > 0 }) return out
        out.listFiles()?.filter { it.isFile && it.name !in names }?.forEach { it.delete() }
        for (assetName in entries) {
            val name = assetName.removeSuffix(".pack")
            val target = File(out, name)
            val tmp = File(out, "$name.tmp")
            app.assets.open("engine/fast/$assetName").use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (target.exists()) check(target.delete()) { "Could not replace $name" }
            check(tmp.renameTo(target)) { "Could not install $name" }
        }
        stamp.writeText(want)
        // The cache filename carries the app version; drop caches from older versions.
        cacheFile(app)
        return out
    }

    /**
     * The persistent Vulkan pipeline cache for this app version, in app-private storage. The driver validates the
     * file's header/device data (a stale or corrupt file is ignored and rewritten after the next compile); the app
     * version in the name makes an engine update start from a fresh cache instead of risking an old layout.
     */
    @Synchronized fun cacheFile(app: Context): File {
        val dir = File(app.filesDir, "speech/crisp").apply { mkdirs() }
        val name = "vk-pipe-${BuildConfig.VERSION_CODE}.bin"
        dir.listFiles()?.filter { it.isFile && it.name.startsWith("vk-pipe-") && it.name != name }?.forEach { it.delete() }
        return File(dir, name)
    }

    /** Loads the bridge and then the engine libraries from [dir]. Null when ready, else what went wrong. */
    @Synchronized fun load(dir: String): String? {
        if (!bridgeLoaded) {
            try {
                System.loadLibrary("crispbridge")
            } catch (t: Throwable) {
                return "Could not load the bridge: ${t.message ?: t.javaClass.simpleName}"
            }
            bridgeLoaded = true
        }
        if (engineLoaded) return null
        val problem = nativeLoad(dir)
        if (problem == null) engineLoaded = true
        return problem
    }

    /** A session with the model loaded, or 0 when the engine could not read it. With [useVulkan] the bridge opens
     * the Vulkan backend (loading [cachePath] if it exists) and falls back to CPU if the GPU session cannot open. */
    fun open(modelPath: String, threads: Int, useVulkan: Boolean = false, cachePath: String? = null): Long =
        nativeOpen(modelPath, threads, if (useVulkan) 1 else 0, cachePath)

    /** Saves the Vulkan pipeline cache to [path]; 0 on success, negative on error. */
    fun saveCache(path: String): Int = nativeSaveCache(path)

    /** Whether the Vulkan backend is expected to work here: the fast CPU features (the engine binary needs them)
     * plus the one GPU the pipeline cache was measured on (Exynos 2400 / Xclipse 940). Other phones stay on CPU. */
    internal fun vulkanSupported(cpuinfo: String = readCpuinfo(), hardware: String = Build.HARDWARE,
                                 board: String = Build.BOARD): Boolean =
        supported(cpuinfo) && (hardware == "s5e9945" || board == "erd9945")

    /** The text of 16 kHz mono signed 16-bit samples, trimmed; null when the engine gave no result. */
    fun transcribeShort(handle: Long, pcm: ShortArray, language: String): String? =
        if (handle == 0L) null else nativeTranscribeShort(handle, pcm, language)?.trim()

    fun close(handle: Long) {
        if (handle != 0L) runCatching { nativeClose(handle) }
    }

    private val REQUIRED_FEATURES = listOf("asimddp", "i8mm", "asimdhp")

    @JvmStatic private external fun nativeLoad(dir: String): String?
    @JvmStatic private external fun nativeOpen(modelPath: String, threads: Int, useVulkan: Int, cachePath: String?): Long
    @JvmStatic private external fun nativeSaveCache(path: String): Int
    @JvmStatic private external fun nativeTranscribeShort(handle: Long, pcm: ShortArray, language: String): String?
    @JvmStatic private external fun nativeClose(handle: Long)
}
