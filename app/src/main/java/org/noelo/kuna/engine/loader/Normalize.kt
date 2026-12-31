package org.noelo.kuna.engine.loader

import org.noelo.kuna.engine.Arch
import org.noelo.kuna.engine.BinaryFormat
import org.noelo.kuna.engine.BinaryImage
import org.noelo.kuna.engine.KunaSymbol
import org.noelo.kuna.engine.SectionInfo
import org.noelo.kuna.engine.Segment

/** Shared post-processing for every loader: sorted, de-overlapped memory map + clean symbols. */
object Normalize {

    private const val MAX_SYMBOLS = 400_000

    fun finish(
        format: BinaryFormat,
        arch: Arch,
        bits: Int,
        littleEndian: Boolean,
        entry: Long,
        imageBase: Long,
        segments: List<Segment>,
        sections: List<SectionInfo>,
        symbols: List<KunaSymbol>,
        warnings: List<String>,
    ): BinaryImage {
        val clean = ArrayList<Segment>(segments.size)
        for (seg in segments.sortedBy { it.vaddr }) {
            if (seg.bytes.isEmpty()) continue
            val prev = clean.lastOrNull()
            if (prev != null && seg.vaddr < prev.end) {
                // Overlapping mappings: keep the part that is new, at its own address.
                val skip = prev.end - seg.vaddr
                if (skip >= seg.bytes.size) continue
                clean.add(
                    Segment(
                        name = seg.name,
                        vaddr = prev.end,
                        bytes = seg.bytes.copyOfRange(skip.toInt(), seg.bytes.size),
                        executable = seg.executable,
                        writable = seg.writable,
                    ),
                )
            } else {
                clean.add(seg)
            }
        }

        val seen = HashSet<Long>()
        val out = ArrayList<KunaSymbol>(minOf(symbols.size, MAX_SYMBOLS))
        // Real symbols win over imports; imports (address 0) are kept for the symbol table.
        for (s in symbols.sortedWith(compareBy({ it.address == 0L }, { it.address }))) {
            if (out.size >= MAX_SYMBOLS) break
            if (s.address == 0L) {
                out.add(s)
                continue
            }
            if (!seen.add(s.address)) continue
            out.add(s)
        }

        return BinaryImage(
            format = format,
            arch = arch,
            bits = bits,
            littleEndian = littleEndian,
            entry = entry,
            imageBase = imageBase,
            segments = clean,
            sections = sections,
            symbols = out,
            warnings = warnings,
        )
    }
}
