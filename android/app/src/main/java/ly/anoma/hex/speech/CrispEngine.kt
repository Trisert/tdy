package ly.anoma.hex.speech

import android.content.Context
import java.io.File

/**
 * Tdy's bridge to CrispASR (Cohere Transcribe 2.0 Nano).
 *
 * `libcrispbridge.so` (built from `cpp/crisp_bridge.c`) links nothing from CrispASR: it dlopens the five prebuilt
 * libraries from [engineDir] and resolves their symbols at run time. The bridge registers its natives on this class
 * in `JNI_OnLoad`, so the class name `ly.anoma.hex.speech.CrispEngine` must stay as it is.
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

    /** Where the five engine libraries live, copied out of the APK's `assets/engine/fast/`. */
    @Synchronized fun engineDir(app: Context): File = File(app.filesDir, "speech/crisp/fast").apply { mkdirs() }

    /**
     * Copies the engine libraries from the APK into [engineDir] once per install or update, as dlopen can only read
     * them from app-private storage. Returns the directory.
     */
    @Synchronized fun installEngine(app: Context): File {
        val out = engineDir(app)
        val stamp = File(app.filesDir, "speech/crisp/engine.stamp")
        val want = "fast " + app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        val names = app.assets.list("engine/fast").orEmpty().filter { it.endsWith(".so") }.sorted()
        check(names.isNotEmpty()) { "No CrispASR engine for this CPU was packaged in the app" }
        if (stamp.exists() && stamp.readText() == want && names.all { File(out, it).length() > 0 }) return out
        for (name in names) {
            val target = File(out, name)
            if (target.length() > 0) continue
            val tmp = File(out, "$name.tmp")
            app.assets.open("engine/fast/$name").use { input -> tmp.outputStream().use { input.copyTo(it) } }
            check(tmp.renameTo(target)) { "Could not install $name" }
        }
        stamp.writeText(want)
        return out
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

    /** A session with the model loaded, or 0 when the engine could not read it. */
    fun open(modelPath: String, threads: Int): Long = nativeOpen(modelPath, threads)

    /** The text of 16 kHz mono signed 16-bit samples, trimmed; null when the engine gave no result. */
    fun transcribeShort(handle: Long, pcm: ShortArray, language: String): String? =
        if (handle == 0L) null else nativeTranscribeShort(handle, pcm, language)?.trim()

    fun close(handle: Long) {
        if (handle != 0L) runCatching { nativeClose(handle) }
    }

    private val REQUIRED_FEATURES = listOf("asimddp", "i8mm", "asimdhp")

    @JvmStatic private external fun nativeLoad(dir: String): String?
    @JvmStatic private external fun nativeOpen(modelPath: String, threads: Int): Long
    @JvmStatic private external fun nativeTranscribeShort(handle: Long, pcm: ShortArray, language: String): String?
    @JvmStatic private external fun nativeClose(handle: Long)
}
