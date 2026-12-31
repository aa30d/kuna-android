package org.noelo.kuna.engine

/**
 * Architecture of the analysed image. The port ships decoders for x86-64, x86 and
 * AArch64; everything else is still partitioned and scanned so the workbench can show
 * data/segments even when instruction decoding is not available.
 */
enum class Arch(val label: String, val bits: Int) {
    X86_64("x86-64", 64),
    X86_32("x86", 32),
    AARCH64("AArch64", 64),
    ARM32("ARM", 32),
    RISCV64("RISC-V 64", 64),
    UNKNOWN("unknown", 32);

    val isDecodable: Boolean
        get() = this == X86_64 || this == X86_32 || this == AARCH64

    val pointerSize: Int
        get() = if (bits == 64) 8 else 4
}

enum class BinaryFormat { ELF, PE, MACHO, RAW }

/** Where a symbol came from; the workbench shows this next to every name. */
enum class SymbolSource { SYMTAB, DYNSYM, EXPORT, IMPORT, ENTRY, CALL_TARGET, STRING, LITERAL_POOL }

enum class SymbolKind { FUNCTION, OBJECT, SECTION, NOTYPE }

data class KunaSymbol(
    val name: String,
    val address: Long,
    val size: Long = 0,
    val kind: SymbolKind = SymbolKind.NOTYPE,
    val source: SymbolSource = SymbolSource.SYMTAB,
) {
    val isThunk: Boolean get() = kind == SymbolKind.FUNCTION && source == SymbolSource.IMPORT
}

/** A mapped region of the image: file bytes plus the address they are mapped at. */
class Segment(
    val name: String,
    val vaddr: Long,
    val bytes: ByteArray,
    val executable: Boolean,
    val writable: Boolean,
) {
    val end: Long get() = vaddr + bytes.size

    fun contains(addr: Long): Boolean = addr >= vaddr && addr < end

    fun offsetOf(addr: Long): Int = (addr - vaddr).toInt()
}

/** A raw on-disk chunk (section) as the header table describes it. */
data class SectionInfo(
    val name: String,
    val vaddr: Long,
    val size: Long,
    val executable: Boolean,
    val writable: Boolean,
    val fileOffset: Long,
)

/**
 * The P1 artifact: bytes + segments + symbol/data map. Loading never guesses; anything the
 * header tables do not state is reported in [warnings] rather than invented.
 */
class BinaryImage(
    val format: BinaryFormat,
    val arch: Arch,
    val littleEndian: Boolean,
    val bits: Int,
    val entry: Long,
    val imageBase: Long,
    val segments: List<Segment>,
    val sections: List<SectionInfo>,
    val symbols: List<KunaSymbol>,
    val warnings: List<String>,
) {
    /** Fast symbol lookup by address (first symbol wins, imports excluded). */
    private val byAddress: Map<Long, KunaSymbol> = buildMap {
        for (s in symbols) {
            if (s.source == SymbolSource.IMPORT) continue
            if (!containsKey(s.address)) put(s.address, s)
        }
    }

    private val byName: Map<String, KunaSymbol> = buildMap {
        for (s in symbols) if (!containsKey(s.name)) put(s.name, s)
    }

    val executableSegments: List<Segment> get() = segments.filter { it.executable }
    val writableSegments: List<Segment> get() = segments.filter { it.writable }

    fun symbolAt(addr: Long): KunaSymbol? = byAddress[addr]
    fun symbolNamed(name: String): KunaSymbol? = byName[name]

    fun segmentOf(addr: Long): Segment? = segments.firstOrNull { it.contains(addr) }

    fun contains(addr: Long): Boolean = segmentOf(addr) != null

    fun isExecutable(addr: Long): Boolean = segmentOf(addr)?.executable == true

    fun isWritable(addr: Long): Boolean = segmentOf(addr)?.writable == true

    /** Copy [len] bytes mapped at [addr], or null when the range is unmapped. */
    fun read(addr: Long, len: Int): ByteArray? {
        if (len <= 0) return null
        val seg = segmentOf(addr) ?: return null
        val off = seg.offsetOf(addr)
        if (off + len > seg.bytes.size) return null
        return seg.bytes.copyOfRange(off, off + len)
    }

    /** Up to [max] bytes starting at [addr], clipped to the mapped segment's end. */
    fun readUpTo(addr: Long, max: Int): ByteArray? {
        val seg = segmentOf(addr) ?: return null
        val off = seg.offsetOf(addr)
        if (off < 0 || off >= seg.bytes.size) return null
        val end = minOf(seg.bytes.size, off + max)
        return seg.bytes.copyOfRange(off, end)
    }

    fun readU8(addr: Long): Int? = read(addr, 1)?.get(0)?.toInt()?.and(0xFF)

    fun readU32(addr: Long): Long? {
        val b = read(addr, 4) ?: return null
        var v = 0L
        for (i in 3 downTo 0) {
            val byte = b[if (littleEndian) i else 3 - i].toLong() and 0xFF
            v = (v shl 8) or byte
        }
        return v
    }

    fun readU64(addr: Long): Long? {
        val b = read(addr, 8) ?: return null
        var v = 0L
        for (i in 7 downTo 0) {
            val byte = b[if (littleEndian) i else 7 - i].toLong() and 0xFF
            v = (v shl 8) or byte
        }
        return v
    }

    /**
     * Read a NUL-terminated printable string at [addr]. Returns null unless the bytes look
     * like a real C string — this is what keeps the P9 string recovery honest.
     */
    fun readCString(addr: Long, maxLen: Int = 256): String? {
        val seg = segmentOf(addr) ?: return null
        val off = seg.offsetOf(addr)
        if (off < 0 || off >= seg.bytes.size) return null
        val sb = StringBuilder(maxLen)
        var i = off
        while (i < seg.bytes.size && sb.length < maxLen) {
            val c = seg.bytes[i].toInt() and 0xFF
            if (c == 0) return if (sb.length >= 2) sb.toString() else null
            if (c == '\n'.code || c == '\t'.code) {
                sb.append(c.toChar())
            } else {
                if (c < 0x20 || c > 0x7E) return null
                sb.append(c.toChar())
            }
            i++
        }
        return null
    }

    fun summary(): String =
        "${format.name.lowercase()} ${arch.label} ${bits}-bit, " +
            "${segments.size} segments, ${symbols.size} symbols"
}
