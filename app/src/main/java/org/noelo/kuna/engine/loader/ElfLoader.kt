package org.noelo.kuna.engine.loader

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryFormat
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.SectionInfo
import org.noelo.kuna.engine.Segment
import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.engine.SymbolSource

/**
 * ELF reader (P1 "image & code partition", loader half).
 *
 * Reads program headers for the memory map, section headers for names/flags, and
 * `.symtab` / `.dynsym` for symbols. PLT stubs are named from `.rela.plt` order, which is
 * how the workbench gets `printf` instead of `sub_401030`.
 */
object ElfLoader {

    private const val PT_LOAD = 1L
    private const val SHT_SYMTAB = 2L
    private const val SHT_RELA = 4L
    private const val SHT_DYNSYM = 11L
    private const val SHF_EXECINSTR = 0x4L
    private const val SHF_WRITE = 0x1L
    private const val SHF_ALLOC = 0x2L

    private const val STT_OBJECT = 1
    private const val STT_FUNC = 2
    private const val STT_SECTION = 3
    private const val STT_GNU_IFUNC = 10

    fun looksLikeElf(magic: ByteArray): Boolean =
        magic.size >= 4 && magic[0] == 0x7F.toByte() && magic[1] == 'E'.code.toByte() &&
            magic[2] == 'L'.code.toByte() && magic[3] == 'F'.code.toByte()

    fun load(file: ByteArray): BinaryImage {
        val warnings = ArrayList<String>()
        val is64 = (file.getOrNull(4)?.toInt()?.and(0xFF) ?: 1) == 2
        val little = (file.getOrNull(5)?.toInt()?.and(0xFF) ?: 1) == 1
        val r = ByteReader(file, little)

        val machine = r.u16(18)
        val arch = when (machine) {
            62 -> Arch.X86_64
            3 -> Arch.X86_32
            183 -> Arch.AARCH64
            40 -> Arch.ARM32
            243 -> Arch.RISCV64
            else -> {
                warnings.add("unhandled ELF machine $machine; instructions will not be decoded")
                Arch.UNKNOWN
            }
        }

        val entry = if (is64) r.u64(24) else r.u32(24) and 0xFFFFFFFFL
        val phoff = if (is64) r.u64(32) else r.u32(28) and 0xFFFFFFFFL
        val shoff = if (is64) r.u64(40) else r.u32(32) and 0xFFFFFFFFL
        val phentsize = r.u16(if (is64) 54 else 42)
        val phnum = r.u16(if (is64) 56 else 44)
        val shentsize = r.u16(if (is64) 58 else 46)
        var shnum = r.u16(if (is64) 60 else 48)
        var shstrndx = r.u16(if (is64) 62 else 50)

        // --- program headers -> memory map -------------------------------------------------
        val segments = ArrayList<Segment>()
        val rawSegments = ArrayList<Triple<Long, Int, Segment>>() // (vaddr, filesz, segment)
        var segIndex = 0
        var maxEnd = 0L
        var minAddr = Long.MAX_VALUE

        if (phnum > 0 && phoff > 0 && phoff < r.size) {
            for (i in 0 until phnum) {
                val base = phoff + i.toLong() * phentsize
                if (!r.has(base, phentsize)) break
                val type = r.u32(base)
                if (type != PT_LOAD) continue
                val flags: Long
                val offset: Long
                val vaddr: Long
                val filesz: Long
                val memsz: Long
                if (is64) {
                    flags = r.u32(base + 4)
                    offset = r.u64(base + 8)
                    vaddr = r.u64(base + 16)
                    filesz = r.u64(base + 32)
                    memsz = r.u64(base + 40)
                } else {
                    offset = r.u32(base + 4)
                    vaddr = r.u32(base + 8)
                    filesz = r.u32(base + 16)
                    memsz = r.u32(base + 20)
                    flags = r.u32(base + 24)
                }
                if (memsz == 0L) continue
                val bytes = ByteArray(memsz.coerceAtMost(512L * 1024 * 1024).toInt())
                val fileBytes = r.slice(offset, filesz)
                System.arraycopy(fileBytes, 0, bytes, 0, minOf(fileBytes.size, bytes.size))
                val seg = Segment(
                    name = "LOAD$segIndex",
                    vaddr = vaddr,
                    bytes = bytes,
                    executable = (flags and 0x1L) != 0L,
                    writable = (flags and 0x2L) != 0L,
                )
                segIndex++
                segments.add(seg)
                rawSegments.add(Triple(vaddr, fileBytes.size, seg))
                maxEnd = maxOf(maxEnd, seg.end)
                minAddr = minOf(minAddr, vaddr)
            }
        }

        // --- section headers ---------------------------------------------------------------
        val sections = ArrayList<SectionInfo>()
        val shNames = HashMap<Int, String>()
        var strTabOffset = -1L
        if (shoff > 0 && shoff < r.size && shentsize > 0) {
            if (shnum == 0) shnum = r.u32(shoff + 5 * shentsize).toInt()
            if (shstrndx == 0xFFFF) shstrndx = r.u32(shoff + 6 * shentsize).toInt()
            if (shstrndx in 0 until shnum) {
                val strBase = shoff + shstrndx.toLong() * shentsize
                strTabOffset = if (is64) r.u64(strBase + 24) else r.u32(strBase + 16)
            }
            for (i in 0 until shnum) {
                val base = shoff + i.toLong() * shentsize
                if (!r.has(base, shentsize)) break
                val nameOff = r.u32(base)
                val type = r.u32(base + 4)
                val flags = if (is64) r.u64(base + 8) else r.u32(base + 8)
                val addr = if (is64) r.u64(base + 16) else r.u32(base + 12) and 0xFFFFFFFFL
                val off = if (is64) r.u64(base + 24) else r.u32(base + 16)
                val len = if (is64) r.u64(base + 32) else r.u32(base + 20)
                val name = if (strTabOffset >= 0) r.cString(strTabOffset + nameOff, 64) else "section$i"
                if (type != 8L /* SHT_NOBITS */) {
                    sections.add(
                        SectionInfo(
                            name = name,
                            vaddr = addr,
                            size = len,
                            executable = (flags and SHF_EXECINSTR) != 0L,
                            writable = (flags and SHF_WRITE) != 0L,
                            fileOffset = off,
                        ),
                    )
                } else {
                    sections.add(SectionInfo(name, addr, len, false, true, off))
                }
                shNames[i] = name
            }
        }
        if (segments.isEmpty() && sections.isNotEmpty()) {
            // Relocatable object: sections are the only memory map we have.
            warnings.add("no PT_LOAD program headers; using section addresses")
            for (s in sections) {
                if (s.vaddr == 0L || s.size == 0L) continue
                val bytes = r.slice(s.fileOffset, s.size)
                if (bytes.isEmpty()) continue
                segments.add(
                    Segment(
                        name = s.name.ifEmpty { "section" },
                        vaddr = s.vaddr,
                        bytes = bytes,
                        executable = s.executable,
                        writable = s.writable,
                    ),
                )
                maxEnd = maxOf(maxEnd, s.vaddr + bytes.size)
                minAddr = minOf(minAddr, s.vaddr)
            }
        }

        // --- symbols -----------------------------------------------------------------------
        val symtabByName = LinkedHashMap<String, KunaSymbol>()
        val pltRelocations = ArrayList<String>()

        fun addSymbol(sym: KunaSymbol) {
            val key = "${sym.name}@${sym.address}"
            if (!symtabByName.containsKey(key)) symtabByName[key] = sym
        }

        for ((idx, section) in sections.withIndex()) {
            val type = if (section.vaddr == 0L && section.size == 0L) -1L else sectionType(r, shoff, shentsize, idx)
            if (type != SHT_SYMTAB && type != SHT_DYNSYM) continue
            val link = r.u32(shoff + idx.toLong() * shentsize + (if (is64) 40 else 24)).toInt()
            if (link !in 0 until shnum) continue
            val strBase = shoff + link.toLong() * shentsize
            val strOff = if (is64) r.u64(strBase + 24) else r.u32(strBase + 16)
            val entsize = if (is64) 24 else 16
            val count = (section.size / entsize).toInt()
            val source = if (type == SHT_DYNSYM) SymbolSource.DYNSYM else SymbolSource.SYMTAB
            for (i in 0 until count) {
                val base = section.fileOffset + i.toLong() * entsize
                if (!r.has(base, entsize)) break
                val nameOff = r.u32(base)
                val name = r.cString(strOff + nameOff, 512)
                if (name.isEmpty()) continue
                val info = r.u8(base + (if (is64) 4 else 12))
                val shndx = r.u16(base + (if (is64) 6 else 14))
                val value = if (is64) r.u64(base + 8) else r.u32(base + 4)
                val sz = if (is64) r.u64(base + 16) else r.u32(base + 8)
                val stType = info and 0xF
                val pretty = demangle(name)
                if (shndx == 0) {
                    if (stType == STT_FUNC || stType == STT_GNU_IFUNC) {
                        addSymbol(KunaSymbol(pretty, 0, 0, SymbolKind.FUNCTION, SymbolSource.IMPORT))
                    }
                    continue
                }
                val kind = when (stType) {
                    STT_FUNC, STT_GNU_IFUNC -> SymbolKind.FUNCTION
                    STT_OBJECT -> SymbolKind.OBJECT
                    STT_SECTION -> SymbolKind.SECTION
                    else -> SymbolKind.NOTYPE
                }
                if (value == 0L) continue
                addSymbol(KunaSymbol(pretty, value, sz, kind, source))
            }
        }

        // --- PLT naming from .rela.plt ------------------------------------------------------
        run {
            val pltRelSec = sections.firstOrNull { it.name == ".rela.plt" || it.name == ".rel.plt" }
            if (pltRelSec != null) {
                val dynsymIndex = sections.indexOfFirst { it.name == ".dynsym" }
                if (dynsymIndex >= 0) {
                    val link = r.u32(shoff + dynsymIndex.toLong() * shentsize + (if (is64) 40 else 24)).toInt()
                    val strBase = shoff + link.toLong() * shentsize
                    val strOff = if (is64) r.u64(strBase + 24) else r.u32(strBase + 16)
                    val dynEntsize = if (is64) 24 else 16
                    val relaEntsize = if (is64) 24 else 12
                    val count = (pltRelSec.size / relaEntsize).toInt()
                    for (i in 0 until count) {
                        val base = pltRelSec.fileOffset + i.toLong() * relaEntsize
                        val info = if (is64) r.u64(base + 8) else r.u32(base + 4)
                        val symIdx = (info ushr 32).toInt()
                        if (is64) {
                            val symBase = (sections[dynsymIndex].fileOffset) + symIdx.toLong() * dynEntsize
                            val name = r.cString(strOff + r.u32(symBase), 512)
                            if (name.isNotEmpty()) pltRelocations.add(demangle(name))
                        }
                    }
                }
            }
            val pltNames = listOf(".plt.sec", ".plt", ".plt.got", ".iplt")
            for (pname in pltNames) {
                val plt = sections.firstOrNull { it.name == pname } ?: continue
                val stubSize = if (is64) 16L else 16L
                var start = plt.vaddr
                if (pname == ".plt" && is64) start += stubSize // PLT0 resolver stub
                for ((i, name) in pltRelocations.withIndex()) {
                    val addr = start + i * stubSize
                    if (addr + stubSize > plt.vaddr + plt.size) break
                    addSymbol(KunaSymbol(name, addr, stubSize, SymbolKind.FUNCTION, SymbolSource.IMPORT))
                }
                break
            }
        }

        // --- entry point & fallbacks --------------------------------------------------------
        if (entry != 0L) addSymbol(KunaSymbol("entry", entry, 0, SymbolKind.FUNCTION, SymbolSource.ENTRY))
        if (segments.isEmpty()) warnings.add("no mapped segments; the file may not be an executable")
        val base = if (minAddr == Long.MAX_VALUE) 0L else minAddr

        return Normalize.finish(
            format = BinaryFormat.ELF,
            arch = arch,
            bits = if (is64) 64 else 32,
            littleEndian = little,
            entry = entry,
            imageBase = base,
            segments = segments,
            sections = sections,
            symbols = symtabByName.values.toList(),
            warnings = warnings,
        )
    }

    private fun sectionType(r: ByteReader, shoff: Long, shentsize: Int, idx: Int): Long {
        if (shoff <= 0) return -1
        return r.u32(shoff + idx.toLong() * shentsize + 4)
    }

    /** Minimal Itanium C++ demangler for the shapes RE output usually needs. */
    fun demangle(name: String): String {
        if (!name.startsWith("_Z")) return name
        var i = 2
        val parts = ArrayList<String>()
        while (i < name.length) {
            if (name[i] == 'N') {
                i++
                continue
            }
            if (name[i] == 'E') {
                i++
                break
            }
            var len = 0
            var sawDigit = false
            while (i < name.length && name[i].isDigit()) {
                len = len * 10 + (name[i] - '0')
                i++
                sawDigit = true
            }
            if (!sawDigit || len <= 0 || i + len > name.length) break
            parts.add(name.substring(i, i + len))
            i += len
        }
        if (parts.isEmpty()) return name
        return parts.joinToString("::")
    }

    private fun unusedAllocFlag(): Long = SHF_ALLOC
}
