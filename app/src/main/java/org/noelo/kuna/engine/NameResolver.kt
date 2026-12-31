package org.noelo.kuna.engine

/**
 * Name lookup used at render time, so a rename never requires re-running the pipeline.
 * P0 (knowledge plane) owns the implementation; the UI writes user names into it.
 */
interface NameResolver {
    /** Name of the function at [addr], or null when unknown. */
    fun function(addr: Long): String?

    /** Name of a data address (global/object), or null. */
    fun global(addr: Long): String?

    /** Recovered C string at [addr], or null. */
    fun string(addr: Long): String?

    /** User override for a symbol, if any (renames live here). */
    fun override(addr: Long): String?
}

/** Resolver backed by an immutable image plus a mutable override table. */
class SymbolTable(private val image: BinaryImage) : NameResolver {

    private val overrides = HashMap<Long, String>()

    private val byAddress: Map<Long, KunaSymbol> = buildMap {
        for (s in image.symbols) {
            if (s.address == 0L || s.source == SymbolSource.IMPORT) continue
            if (!containsKey(s.address)) put(s.address, s)
        }
    }

    fun rename(addr: Long, name: String) {
        overrides[addr] = name
    }

    fun undoRename(addr: Long) {
        overrides.remove(addr)
    }

    fun hasOverride(addr: Long): Boolean = overrides.containsKey(addr)

    override fun override(addr: Long): String? = overrides[addr]

    override fun function(addr: Long): String? {
        overrides[addr]?.let { return it }
        val s = byAddress[addr] ?: return null
        return if (s.kind == SymbolKind.FUNCTION) sanitize(s.name) else null
    }

    override fun global(addr: Long): String? {
        overrides[addr]?.let { return it }
        val s = byAddress[addr] ?: return null
        return if (s.kind != SymbolKind.FUNCTION) sanitize(s.name) else null
    }

    override fun string(addr: Long): String? = image.readCString(addr)

    companion object {
        /** C-identifier-safe rendering of a symbol name; keeps C++ scope separators. */
        fun sanitize(name: String): String {
            if (name.isEmpty()) return "unnamed"
            val sb = StringBuilder(name.length)
            for ((i, c) in name.withIndex()) {
                val ok = c.isLetterOrDigit() || c == '_' || c == '$' || c == '.' || c == ':' || c == '~'
                when {
                    ok -> sb.append(c)
                    c == '<' -> {
                        // strip template arguments
                        break
                    }
                    c == '@' -> break
                    else -> sb.append('_')
                }
            }
            var out = sb.toString()
            if (out.isEmpty()) return "unnamed"
            if (out[0].isDigit()) out = "_$out"
            return out
        }
    }
}
