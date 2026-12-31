package org.noelo.kuna.engine.loader

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryFormat
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.SectionInfo
import org.noelo.kuna.engine.Segment
import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.engine.SymbolSource

/** Format sniffing + dispatch. This is Kuna's P1 entry point. */
object Loader {

    /** Hard cap so a hostile or accidental huge file cannot exhaust an app process. */
    const val MAX_FILE_BYTES = 192L * 1024 * 1024

    fun load(bytes: ByteArray, fileName: String = ""): BinaryImage {
        val trimmed = if (bytes.size > MAX_FILE_BYTES) bytes.copyOf(MAX_FILE_BYTES.toInt()) else bytes
        val head = trimmed.copyOfRange(0, minOf(16, trimmed.size))
        return when {
            ElfLoader.looksLikeElf(head) -> ElfLoader.load(trimmed)
            PeLoader.looksLikePe(head) -> PeLoader.load(trimmed)
            MachOLoader.looksLikeMachO(head) -> MachOLoader.load(trimmed)
            else -> Empty.raw(ByteReader(trimmed, true), fileName)
        }
    }

    /** Format/arch detection only, for the "unsupported file" path in the UI. */
    fun sniff(bytes: ByteArray): String {
        val head = bytes.copyOfRange(0, minOf(16, bytes.size))
        return when {
            ElfLoader.looksLikeElf(head) -> "ELF"
            PeLoader.looksLikePe(head) -> "PE"
            MachOLoader.looksLikeMachO(head) -> "Mach-O"
            else -> "unknown"
        }
    }
}

/**
 * Fallback partitioning for formats we do not unpack: the whole file becomes one
 * readable/executable segment and instruction scanning starts at offset 0.
 */
object Empty {

    fun raw(r: ByteReader, hint: String): BinaryImage {
        val name = if (hint.isEmpty()) "raw" else hint
        val bytes = r.data.copyOf()
        val seg = Segment(name = "raw", vaddr = 0L, bytes = bytes, executable = true, writable = false)
        val warnings = mutableListOf(
            "unrecognised container; interpreting $name as raw x86-64 bytes",
            "segment 0x0..0x${bytes.size.toString(16)} treated as code + data",
        )
        return BinaryImage(
            format = BinaryFormat.RAW,
            arch = Arch.X86_64,
            littleEndian = true,
            bits = 64,
            entry = 0L,
            imageBase = 0L,
            segments = listOf(seg),
            sections = listOf(SectionInfo("raw", 0L, bytes.size.toLong(), true, false, 0L)),
            symbols = listOf(KunaSymbol("entry", 0L, 0, SymbolKind.FUNCTION, SymbolSource.ENTRY)),
            warnings = warnings,
        )
    }
}
