package org.noelo.kuna.engine.loader

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryFormat
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.SectionInfo
import org.noelo.kuna.engine.Segment
import org.noelo.kuna.engine.SymbolKind
import org.noelo.kuna.engine.SymbolSource

/** Mach-O 64 reader (thin binaries; a fat/universal header selects the first slice). */
object MachOLoader {

    private const val LC_SEGMENT_64 = 0x19L
    private const val LC_SYMTAB = 0x2L
    private const val LC_MAIN = 0x28_0005L
    private const val LC_UNIXTHREAD = 0x5L

    fun looksLikeMachO(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val m = ((head[0].toInt() and 0xFF) shl 24) or ((head[1].toInt() and 0xFF) shl 16) or
            ((head[2].toInt() and 0xFF) shl 8) or (head[3].toInt() and 0xFF)
        return m == 0xFEEDFACF.toInt() || m == 0xFEEDFACE.toInt() ||
            m == 0xCAFEBABE.toInt() || m == 0xBEBAFECA.toInt() // fat
    }

    fun load(file: ByteArray): BinaryImage {
        val warnings = ArrayList<String>()
        var r = ByteReader(file, true)
        var sliceOffset = 0L
        var sliceSize = file.size.toLong()

        // Fat header: pick the first arch slice.
        if (file.size >= 8) {
            val magicBE = ((file[0].toInt() and 0xFF) shl 24) or ((file[1].toInt() and 0xFF) shl 16) or
                ((file[2].toInt() and 0xFF) shl 8) or (file[3].toInt() and 0xFF)
            if (magicBE == 0xCAFEBABE.toInt()) {
                val count = r.u32(4).toInt()
                if (count > 0) {
                    val off = r.u32(8 + 8)
                    val size = r.u32(8 + 12)
                    if (off > 0 && off + size <= file.size && size > 0) {
                        sliceOffset = off
                        sliceSize = size
                        r = ByteReader(file.copyOfRange(off.toInt(), (off + size).toInt()), true)
                    }
                }
                warnings.add("universal binary: analysing the first slice")
            }
        }

        val magic = r.u32(0)
        if (magic != 0xFEEDFACFL && magic != 0xFEEDFACEL) {
            return Empty.raw(ByteReader(file, true), "not a 64-bit Mach-O image")
        }

        val cpuType = r.u32(4)
        val arch = when (cpuType) {
            0x01000007L -> Arch.X86_64
            0x0100000CL -> Arch.AARCH64
            7L -> Arch.X86_32
            12L -> Arch.ARM32
            else -> {
                warnings.add("unhandled Mach-O cputype 0x%x".format(cpuType))
                Arch.UNKNOWN
            }
        }

        val ncmds = r.u32(16).toInt()
        var cmdOff = 32L
        val segments = ArrayList<Segment>()
        val sections = ArrayList<SectionInfo>()
        var entry = 0L

        var symoff = 0L
        var nsyms = 0
        var stroff = 0L

        for (i in 0 until ncmds) {
            if (!r.has(cmdOff, 8)) break
            val cmd = r.u32(cmdOff) and 0xFFFF_FFFFL
            val cmdsize = r.u32(cmdOff + 4)
            if (cmdsize == 0L) break

            if (cmd == LC_SEGMENT_64) {
                val segname = r.ascii(cmdOff + 8, 16).trimEnd('\u0000')
                val vmaddr = r.u64(cmdOff + 24)
                val vmsize = r.u64(cmdOff + 32)
                val fileoff = r.u64(cmdOff + 40)
                val filesize = r.u64(cmdOff + 48)
                val initprot = r.u32(cmdOff + 60)
                val nsects = r.u32(cmdOff + 64).toInt()
                if (vmsize > 0 && segname != "__PAGEZERO") {
                    val bytes = ByteArray(vmsize.coerceAtMost(512L * 1024 * 1024).toInt())
                    val content = r.slice(fileoff, filesize)
                    System.arraycopy(content, 0, bytes, 0, minOf(content.size, bytes.size))
                    segments.add(
                        Segment(
                            name = segname,
                            vaddr = vmaddr,
                            bytes = bytes,
                            executable = (initprot and 0x4L) != 0L,
                            writable = (initprot and 0x2L) != 0L,
                        ),
                    )
                    for (s in 0 until nsects) {
                        val sBase = cmdOff + 72 + s.toLong() * 80
                        if (!r.has(sBase, 80)) break
                        val sectName = r.ascii(sBase, 16).trimEnd('\u0000')
                        val sectSeg = r.ascii(sBase + 16, 16).trimEnd('\u0000')
                        val addr = r.u64(sBase + 32)
                        val size = r.u64(sBase + 40)
                        val off = r.u32(sBase + 48)
                        val flags = r.u32(sBase + 64)
                        sections.add(
                            SectionInfo(
                                name = if (sectSeg.isEmpty()) sectName else "$sectSeg,$sectName",
                                vaddr = addr,
                                size = size,
                                executable = (flags and 0x8000_0000L) != 0L || sectName.startsWith("__text"),
                                writable = (initprot and 0x2L) != 0L,
                                fileOffset = off,
                            ),
                        )
                    }
                }
            } else if (cmd == LC_SYMTAB) {
                symoff = r.u32(cmdOff + 8)
                nsyms = r.u32(cmdOff + 12).toInt()
                stroff = r.u32(cmdOff + 16)
            } else if (cmd == LC_MAIN) {
                val entryOff = r.u64(cmdOff + 8)
                // LC_MAIN is a file offset into __TEXT; convert through the __TEXT segment.
                val text = segments.firstOrNull { it.name == "__TEXT" }
                if (text != null) entry = text.vaddr + entryOff
            }
            cmdOff += cmdsize
        }

        val symbols = ArrayList<KunaSymbol>()
        for (i in 0 until nsyms) {
            val base = symoff + i.toLong() * 16
            if (!r.has(base, 16)) break
            val strx = r.u32(base)
            val type = r.u8(base + 4)
            val value = r.u64(base + 8)
            val name = r.cString(stroff + strx, 512)
            if (name.isEmpty()) continue
            if ((type and 0x01) == 0) continue // N_STAB
            val isExternal = (type and 0x01) != 0
            val kind = if ((type and 0x0E) == 0x0E) SymbolKind.FUNCTION else SymbolKind.OBJECT
            if (value == 0L) {
                symbols.add(KunaSymbol(name, 0, 0, SymbolKind.FUNCTION, SymbolSource.IMPORT))
                continue
            }
            symbols.add(
                KunaSymbol(
                    name = name,
                    address = value,
                    kind = kind,
                    source = if (isExternal) SymbolSource.EXPORT else SymbolSource.SYMTAB,
                ),
            )
        }

        if (entry == 0L) {
            val textSeg = segments.firstOrNull { it.executable }
            if (textSeg != null) {
                entry = textSeg.vaddr
                warnings.add("no LC_MAIN; entry assumed at the start of ${textSeg.name}")
            }
        }
        if (entry != 0L) {
            symbols.add(KunaSymbol("entry", entry, 0, SymbolKind.FUNCTION, SymbolSource.ENTRY))
        }

        return Normalize.finish(
            format = BinaryFormat.MACHO,
            arch = arch,
            bits = 64,
            littleEndian = true,
            entry = entry,
            imageBase = segments.minOfOrNull { it.vaddr } ?: 0L,
            segments = segments,
            sections = sections,
            symbols = symbols,
            warnings = if (sliceOffset > 0) warnings + "slice at 0x%x (${sliceSize} bytes)".format(sliceOffset) else warnings,
        )
    }
}
