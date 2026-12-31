package org.noelo.kuna.engine.native

import java.io.File

/**
 * One opened binary, driven through the Rust core's CLI.
 *
 * The core re-analyses the file on every call, so this class caches what the workbench asks
 * for repeatedly (function listing, the C of each function, the disassembly of each
 * function) and nothing else. All output is plain text, which is what keeps a 60 MB input
 * off the JVM heap: the engine streams its own analysis and hands back one function at a time.
 */
class NativeSession(
    private val binary: File,
    private val workspace: File,
    val input: File,
    val version: String?,
) {

    private var listing: List<Entry>? = null
    private val codeCache = HashMap<Long, String>()
    private val asmCache = HashMap<Long, String>()

    data class Entry(val address: Long, val name: String)

    fun listing(): List<Entry> {
        listing?.let { return it }
        // A big image is analysed from scratch here, which is the expensive call.
        val result = NativeCore.run(
            binary,
            listOf("functions", input.absolutePath),
            workspace,
            timeoutSeconds = 900,
            capBytes = 8 shl 20,
        )
        if (!result.ok) throw NativeFailure(result.failure())
        val entries = ArrayList<Entry>()
        for (line in result.stdout.lineSequence()) {
            if (line.isBlank()) continue
            // `0x401040<TAB>check_pin` or `0x401040<TAB>check_pin<TAB>(alias)`.
            val parts = line.split('\t')
            if (parts.size < 2) continue
            val address = parts[0].trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16) ?: continue
            val name = parts[1].trim().ifEmpty { "sub_%x".format(address) }
            entries.add(Entry(address, name))
        }
        entries.sortBy { it.address }
        listing = entries
        return entries
    }

    fun decompile(address: Long): String {
        codeCache[address]?.let { return it }
        val result = NativeCore.run(
            binary,
            listOf("decompile", input.absolutePath, "0x%x".format(address), "--addr"),
            workspace,
            timeoutSeconds = 600,
        )
        if (!result.ok) throw NativeFailure(result.failure())
        val text = result.stdout
        codeCache[address] = text
        return text
    }

    fun disassemble(address: Long, count: Int = 400): String {
        asmCache[address]?.let { return it }
        val result = NativeCore.run(
            binary,
            listOf(
                "disassemble", input.absolutePath, "0x%x".format(address), "--addr",
                "--count", count.toString(),
            ),
            workspace,
            timeoutSeconds = 600,
        )
        if (!result.ok) throw NativeFailure(result.failure())
        val text = result.stdout
        asmCache[address] = text
        return text
    }

    /** The hexdump view of an address, exactly as `kuna read` prints it. */
    fun read(address: Long, bytes: Int = 512): String {
        val result = NativeCore.run(
            binary,
            listOf("read", input.absolutePath, "0x%x".format(address), "--bytes", bytes.toString()),
            workspace,
            timeoutSeconds = 600,
        )
        if (!result.ok) throw NativeFailure(result.failure())
        return result.stdout
    }

    /**
     * Locals and parameters of one function. The JSON record is pretty-printed one field per
     * line, so a line scan recovers the rows without materialising the whole document.
     */
    fun variables(address: Long): List<StackEntry> {
        val result = NativeCore.run(
            binary,
            listOf("decompile", input.absolutePath, "0x%x".format(address), "--addr", "--json"),
            workspace,
            timeoutSeconds = 900,
            capBytes = 16 shl 20,
        )
        if (!result.ok) throw NativeFailure(result.failure())
        return parseVariables(result.stdout)
    }

    data class StackEntry(val name: String, val type: String, val location: String, val kind: String)

    private fun parseVariables(json: String): List<StackEntry> {
        val rows = ArrayList<StackEntry>()
        var name: String? = null
        var type = ""
        var kind = ""
        var offset: Long? = null
        var argIndex: Int? = null
        fun flush() {
            val current = name
            if (current != null) {
                val location = when {
                    offset != null -> "rsp%+d".format(offset)
                    argIndex != null -> "arg%d".format(argIndex)
                    else -> ""
                }
                rows.add(StackEntry(current, type, location, kind))
            }
            name = null
            type = ""
            kind = ""
            offset = null
            argIndex = null
        }
        for (line in json.lineSequence()) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("\"name\":") -> {
                    flush()
                    name = stringValue(trimmed)
                }
                trimmed.startsWith("\"type\":") -> type = stringValue(trimmed)
                trimmed.startsWith("\"kind\":") -> kind = stringValue(trimmed)
                trimmed.startsWith("\"stack_offset\":") -> offset = numberValue(trimmed)
                trimmed.startsWith("\"arg_index\":") -> argIndex = numberValue(trimmed)?.toInt()
            }
        }
        flush()
        return rows.filter { it.name.isNotEmpty() }
    }

    private fun stringValue(line: String): String {
        val start = line.indexOf('"', line.indexOf(':') + 1)
        if (start < 0) return ""
        val end = line.indexOf('"', start + 1)
        if (end < 0) return ""
        return line.substring(start + 1, end)
    }

    private fun numberValue(line: String): Long? {
        val tail = line.substringAfter(':', "").trim().trimEnd(',', '}')
        return tail.toLongOrNull()
    }

    fun close() {
        codeCache.clear()
        asmCache.clear()
        listing = null
    }
}

/** A failure the engine reported itself, so the UI can show its words verbatim. */
class NativeFailure(message: String) : Exception(message)

/** Stage a picked document on disk, streaming it: a 60 MB binary is never a ByteArray. */
fun stageInput(source: java.io.InputStream, destination: File): Long {
    destination.parentFile?.mkdirs()
    var total = 0L
    source.use { input ->
        destination.outputStream().use { output ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                total += read
            }
        }
    }
    return total
}
