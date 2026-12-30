package org.noelo.kuna.engine.loader

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryFormat
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.SectionInfo
import org.noelo.kuna.engine.Segment
import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.engine.SymbolSource

/** Windows PE/PE32+ reader. */
object PeLoader {

    private const val SCN_MEM_EXECUTE = 0x20000000L
    private const val SCN_MEM_WRITE = 0x80000000L

    /** One loaded section, in both RVA and file-offset terms. */
    private class MappedSection(
        val name: String,
        val rva: Long,
        val virtualSize: Long,
        val rawPtr: Long,
        val rawSize: Long,
        val executable: Boolean,
        val writable: Boolean,
    ) {
        fun fileOffsetOf(rva2: Long): Long? =
            if (rva2 >= rva && rva2 < rva + maxOf(virtualSize, rawSize)) rawPtr + (rva2 - rva) else null
    }

    fun looksLikePe(head: ByteArray): Boolean =
        head.size >= 2 && head[0] == 'M'.code.toByte() && head[1] == 'Z'.code.toByte()

    fun load(file: ByteArray): BinaryImage {
        val warnings = ArrayList<String>()
        val r = ByteReader(file, true)
        val peOff = r.u32(0x3C)
        if (peOff <= 0 || peOff + 24 > file.size || r.ascii(peOff, 4) != "PE\u0000\u0000") {
            return Empty.raw(r, "not a PE image")
        }

        val machine = r.u16(peOff + 4)
        val numSections = r.u16(peOff + 6)
        val optSize = r.u16(peOff + 20)
        val optOff = peOff + 24
        val magic = r.u16(optOff)
        val is64 = magic == 0x20B
        val arch = when (machine) {
            0x8664 -> Arch.X86_64
            0x14C -> Arch.X86_32
            0xAA64 -> Arch.AARCH64
            0x1C4 -> Arch.ARM32
            else -> {
                warnings.add("unhandled PE machine 0x%x".format(machine))
                Arch.UNKNOWN
            }
        }
        val entryRva = r.u32(optOff + 16)
        val imageBase = if (is64) r.u64(optOff + 24) else r.u32(optOff + 28)
        val entry = imageBase + entryRva

        val mapped = ArrayList<MappedSection>()
        val sectOff = optOff + optSize
        for (i in 0 until numSections) {
            val base = sectOff + i.toLong() * 40
            if (!r.has(base, 40)) break
            val name = r.ascii(base, 8).trimEnd('\u0000').ifEmpty { "sect$i" }
            val vsize = r.u32(base + 8)
            val rva = r.u32(base + 12)
            val rawSize = r.u32(base + 16)
            val rawPtr = r.u32(base + 20)
            val chars = r.u32(base + 36)
            if (maxOf(vsize, rawSize) == 0L) continue
            mapped.add(
                MappedSection(
                    name = name,
                    rva = rva,
                    virtualSize = vsize,
                    rawPtr = rawPtr,
                    rawSize = rawSize,
                    executable = (chars and SCN_MEM_EXECUTE) != 0L,
                    writable = (chars and SCN_MEM_WRITE) != 0L,
                ),
            )
        }

        fun fileOffsetOf(rva: Long): Long? {
            for (m in mapped) m.fileOffsetOf(rva)?.let { return it }
            return null
        }

        val segments = ArrayList<Segment>()
        val sections = ArrayList<SectionInfo>()
        val symbols = ArrayList<KunaSymbol>()

        for (m in mapped) {
            val span = maxOf(m.virtualSize, m.rawSize)
            val bytes = ByteArray(span.coerceAtMost(256L * 1024 * 1024).toInt())
            val content = r.slice(m.rawPtr, minOf(m.rawSize, span))
            System.arraycopy(content, 0, bytes, 0, minOf(content.size, bytes.size))
            segments.add(
                Segment(
                    name = m.name,
                    vaddr = imageBase + m.rva,
                    bytes = bytes,
                    executable = m.executable,
                    writable = m.writable,
                ),
            )
            sections.add(SectionInfo(m.name, imageBase + m.rva, span, m.executable, m.writable, m.rawPtr))
        }

        if (entryRva != 0L) {
            symbols.add(KunaSymbol("entry", entry, 0, SymbolKind.FUNCTION, SymbolSource.ENTRY))
        }

        val ddOff = optOff + if (is64) 112 else 96
        val ptrSize = if (is64) 8 else 4

        // Export directory (data directory 0).
        val exportRva = r.u32(ddOff)
        if (exportRva != 0L) {
            val dirOff = fileOffsetOf(exportRva)
            if (dirOff == null) {
                warnings.add("export directory RVA 0x%x is not mapped".format(exportRva))
            } else {
                val nameCount = r.u32(dirOff + 24).toInt()
                val funcCount = r.u32(dirOff + 20).toInt()
                val namesRva = r.u32(dirOff + 32)
                val funcsRva = r.u32(dirOff + 28)
                val namesOff = fileOffsetOf(namesRva)
                val funcsOff = fileOffsetOf(funcsRva)
                if (namesOff != null && funcsOff != null) {
                    for (k in 0 until minOf(nameCount, 65536)) {
                        val nameOff = fileOffsetOf(r.u32(namesOff + 4L * k)) ?: continue
                        val name = r.cString(nameOff, 256)
                        if (name.isEmpty()) continue
                        val ord = r.u16(namesOff + 4L * nameCount + 2L * k)
                        if (ord >= funcCount) continue
                        val funcRva = r.u32(funcsOff + 4L * ord)
                        if (funcRva == 0L) continue
                        val target = imageBase + funcRva
                        if (!segments.any { it.contains(target) }) continue
                        symbols.add(KunaSymbol(name, target, 0, SymbolKind.FUNCTION, SymbolSource.EXPORT))
                    }
                }
            }
        }

        // Import directory (data directory 1): externals + thunk targets for call naming.
        val importRva = r.u32(ddOff + 8)
        if (importRva != 0L) {
            var descRva = importRva
            var guard = 0
            while (guard++ < 4096) {
                val desc = fileOffsetOf(descRva) ?: break
                val nameRva = r.u32(desc + 12)
                val thunkRva = r.u32(desc + 16)
                if (nameRva == 0L || thunkRva == 0L) break
                val dllOff = fileOffsetOf(nameRva)
                val dll = if (dllOff != null) {
                    r.cString(dllOff, 128).removeSuffix(".dll").removeSuffix(".DLL").removeSuffix(".so")
                } else {
                    "?"
                }
                var thunkRva2 = thunkRva
                var n = 0
                while (n++ < 8192) {
                    val thunkOff = fileOffsetOf(thunkRva2) ?: break
                    val value = if (is64) r.u64(thunkOff) else r.u32(thunkOff)
                    if (value == 0L) break
                    val isOrdinal = if (is64) (value ushr 63) != 0L else (value and 0x80000000L) != 0L
                    if (!isOrdinal) {
                        val hintRva = (value and 0x7FFFFFFFL) + 2
                        val hintOff = fileOffsetOf(hintRva)
                        val fn = if (hintOff != null) r.cString(hintOff, 256) else ""
                        if (fn.isNotEmpty()) {
                            val slot = imageBase + thunkRva2
                            symbols.add(KunaSymbol(fn, slot, 0, SymbolKind.FUNCTION, SymbolSource.IMPORT))
                            symbols.add(KunaSymbol("$dll!$fn", slot, 0, SymbolKind.FUNCTION, SymbolSource.IMPORT))
                        }
                    }
                    thunkRva2 += ptrSize
                }
                descRva += 20
            }
        }

        return Normalize.finish(
            format = BinaryFormat.PE,
            arch = arch,
            bits = if (is64) 64 else 32,
            littleEndian = true,
            entry = entry,
            imageBase = imageBase,
            segments = segments,
            sections = sections,
            symbols = symbols,
            warnings = warnings,
        )
    }
}
