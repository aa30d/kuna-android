package org.noelo.kuna.engine.native

import android.content.Context
import android.os.Build
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * The Rust core: Noelo-Lab/kuna's own release build, shipped in the APK as
 * `jniLibs/arm64-v8a/libkuna_core.so`.
 *
 * Android extracts native libraries into `nativeLibraryDir`, which is the one app-visible
 * path the kernel still allows `execve` on, so the decompiler runs as a real process rather
 * than being re-implemented in Kotlin. Everything the app asks for is a plain CLI call whose
 * output is text, which keeps the boundary small and inspectable.
 */
object NativeCore {

    private const val LIBRARY = "libkuna_core.so"

    /** What the native core can do on this device right now. */
    data class Status(
        val binary: File?,
        val version: String?,
        val problem: String?,
    ) {
        val available: Boolean get() = binary != null

        /** Short label for the status bar: the engine actually in use. */
        val label: String
            get() = when {
                available && version != null -> "rust $version"
                available -> "rust core"
                else -> "kotlin fallback"
            }
    }

    data class Result(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val timedOut: Boolean,
    ) {
        val ok: Boolean get() = exitCode == 0 && !timedOut

        /** A copyable one-line reason, preferring the engine's own diagnostic. */
        fun failure(): String {
            if (timedOut) return "the rust core timed out"
            val line = stderr.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
            return line ?: "the rust core exited with code $exitCode"
        }
    }

    @Volatile
    private var cached: Status? = null

    fun status(context: Context): Status =
        cached ?: synchronized(this) { cached ?: detect(context.applicationContext).also { cached = it } }

    fun forget() {
        cached = null
    }

    private fun detect(context: Context): Status {
        val dir = context.applicationInfo?.nativeLibraryDir?.let(::File)
            ?: return Status(null, null, "no native library directory")
        val binary = File(dir, LIBRARY)
        if (!binary.isFile) {
            val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
            return Status(null, null, "the rust core is not packaged for $abi")
        }
        if (!binary.canExecute()) {
            return Status(null, null, "the rust core is not executable on this device")
        }
        val probe = run(binary, listOf("--version"), context.cacheDir, timeoutSeconds = 30)
        if (!probe.ok) return Status(null, null, "the rust core did not start: ${probe.failure()}")
        val version = probe.stdout.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?: probe.stderr.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        return Status(binary, version, null)
    }

    /**
     * Run the core with [args]. [capBytes] bounds what is kept in memory: a decompile of one
     * function is small, and a listing of a huge binary is still only a few thousand lines.
     */
    fun run(
        binary: File,
        args: List<String>,
        workDir: File,
        timeoutSeconds: Long = 300,
        capBytes: Int = 4 shl 20,
    ): Result {
        workDir.mkdirs()
        val command = ArrayList<String>(args.size + 1)
        command.add(binary.absolutePath)
        command.addAll(args)
        val builder = ProcessBuilder(command).directory(workDir)
        builder.environment().apply {
            put("HOME", workDir.absolutePath)
            put("TMPDIR", workDir.absolutePath)
        }
        val process = try {
            builder.start()
        } catch (failure: Throwable) {
            return Result(-1, "", failure.message ?: failure::class.java.simpleName, false)
        }
        val errors = StringBuilder()
        // stderr is drained on its own thread so a chatty failure cannot block stdout.
        val errorPump = Thread {
            runCatching { drain(process.errorStream, errors, 64 shl 10) }
        }.apply { isDaemon = true; start() }
        val output = StringBuilder()
        runCatching { drain(process.inputStream, output, capBytes) }
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()
        errorPump.join(2000)
        val code = if (finished) runCatching { process.exitValue() }.getOrDefault(-1) else -1
        return Result(code, output.toString(), errors.toString(), !finished)
    }

    private fun drain(stream: InputStream, sink: StringBuilder, cap: Int) {
        // A reader, not raw bytes: decoding per chunk would cut multi-byte characters in half.
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { input ->
            val buffer = CharArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                sink.append(buffer, 0, read)
                if (sink.length >= cap) break
            }
        }
    }
}
