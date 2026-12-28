package dev.kinoko.app.data

import java.io.File

/**
 * Native Blood core bridge (`libkinoko_blood.so` + `libkinoko_jni.so`).
 * Runs natively on Android arm64-v8a and Linux x64 JVM tests; falls back gracefully on
 * unsupported ABIs (e.g. x86 emulators) so the app never crashes.
 */
object BloodCore {
    val available: Boolean = load()

    val version: String
        get() = if (available) runCatching { nativeVersion().toString(Charsets.UTF_8) }.getOrDefault("kotlin-fallback") else "kotlin-fallback"

    fun buildTranscriptJson(historyJson: String): String? =
        if (!available) null else runCatching {
            nativeBuildTranscript(historyJson.toByteArray(Charsets.UTF_8)).toString(Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun applyEventJson(stateJson: String, eventJson: String): String? =
        if (!available) null else runCatching {
            nativeApplyEvent(stateJson.toByteArray(Charsets.UTF_8), eventJson.toByteArray(Charsets.UTF_8)).toString(Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun summarizeTool(name: String, argsJson: String): String? =
        if (!available) null else runCatching {
            nativeSummarizeTool(name.toByteArray(Charsets.UTF_8), argsJson.toByteArray(Charsets.UTF_8)).toString(Charsets.UTF_8)
        }.getOrNull()

    private fun load(): Boolean {
        // 1. Android APK (jniLibs/arm64-v8a) or java.library.path
        val direct = runCatching {
            System.loadLibrary("kinoko_blood")
            System.loadLibrary("kinoko_jni")
            true
        }.getOrDefault(false)
        if (direct) return true
        // 2. Host JVM unit tests (blood-core/build/host/)
        val candidates = listOf(
            File("blood-core/build/host"),
            File("../blood-core/build/host"),
        )
        for (dir in candidates) {
            val blood = File(dir, "libkinoko_blood.so")
            val jni = File(dir, "libkinoko_jni.so")
            if (blood.isFile && jni.isFile) {
                val ok = runCatching {
                    System.load(blood.absolutePath)
                    System.load(jni.absolutePath)
                    true
                }.getOrDefault(false)
                if (ok) return true
            }
        }
        return false
    }

    private external fun nativeVersion(): ByteArray
    private external fun nativeBuildTranscript(historyUtf8: ByteArray): ByteArray
    private external fun nativeApplyEvent(stateUtf8: ByteArray, eventUtf8: ByteArray): ByteArray
    private external fun nativeSummarizeTool(nameUtf8: ByteArray, argsUtf8: ByteArray): ByteArray
}
