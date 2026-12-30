package org.noelo.kuna.engine

/**
 * The option catalog, mirroring Kuna's three tiers (docs/options.md). Every row states
 * whether this native port actually implements it, so the Options screen never lies about
 * what a toggle does.
 */
enum class OptionTier(val label: String) {
    TRANSFORM("Toggleable transforms"),
    ANALYSIS("Analysis & loader passes"),
    RENDERING("Core rendering defaults"),
}

data class OptionRow(
    val name: String,
    val tier: OptionTier,
    val title: String,
    val description: String,
    val values: List<String>,
    val default: String,
    val implemented: Boolean,
)

class OptionSet(initial: Map<String, String> = emptyMap()) {

    private val values = HashMap<String, String>(initial)

    fun raw(name: String): String = values[name] ?: row(name)?.default ?: ""

    fun isOn(name: String): Boolean {
        val v = raw(name).lowercase()
        return v == "on" || v == "true" || v == "auto" || v == "calltail" || v == "alltail"
    }

    fun set(name: String, value: String): OptionSet {
        values[name] = value
        return this
    }

    fun snapshot(): Map<String, String> = HashMap(values)

    companion object {
        val rows: List<OptionRow> = listOf(
            OptionRow(
                "rangetest", OptionTier.TRANSFORM, "Range test folding",
                "Merge `c >= '0' && c <= '9'` into one unsigned subtraction test, or keep the two comparisons.",
                listOf("merged", "split", "auto"), "auto", implemented = true,
            ),
            OptionRow(
                "chainassoc", OptionTier.TRANSFORM, "Boolean chain associativity",
                "Print `a && b && c` as a flat chain or as the right-nested tree the block structure implies.",
                listOf("flat", "tree"), "flat", implemented = true,
            ),
            OptionRow(
                "loopexitcond", OptionTier.TRANSFORM, "Loop exit condition folding",
                "Fold `while (true) { if (!c) break; }` back into the loop condition when the shape matches.",
                listOf("off", "on", "calltail", "alltail"), "calltail", implemented = true,
            ),
            OptionRow(
                "postinc", OptionTier.TRANSFORM, "Pointer post-increment",
                "Render `v = *p; p = p + 1;` as `v = *p++;`.",
                listOf("on", "off"), "on", implemented = true,
            ),
            OptionRow(
                "strlenscan", OptionTier.TRANSFORM, "strlen scan recovery",
                "Recognise byte-at-a-time terminator scans and print strlen / strnlen style shapes.",
                listOf("on", "off"), "on", implemented = false,
            ),
            OptionRow(
                "stringcalls", OptionTier.TRANSFORM, "String call recovery",
                "Turn byte loops over two pointers into strcmp / strcpy / strncmp calls.",
                listOf("off", "auto", "on"), "auto", implemented = false,
            ),
            OptionRow(
                "repstring", OptionTier.TRANSFORM, "REP string idioms",
                "Fold `rep movs`/`rep stos` into memcpy/memset, with a frame-local variant.",
                listOf("off", "on", "frame"), "frame", implemented = false,
            ),
            OptionRow(
                "structdefs", OptionTier.TRANSFORM, "Emit struct definitions",
                "Synthesise `struct_N` definitions for pointer fields discovered in the output.",
                listOf("off", "on"), "off", implemented = false,
            ),
            OptionRow(
                "devectorize", OptionTier.TRANSFORM, "Devectorise reductions",
                "Collapse lane accumulators back into the scalar loop the source wrote.",
                listOf("off", "on"), "off", implemented = false,
            ),
            OptionRow(
                "stdiomacro", OptionTier.TRANSFORM, "stdio macro recovery",
                "Reprint `getc_unlocked`/`putchar_unlocked` diamond shapes as the macros they came from.",
                listOf("on", "off"), "on", implemented = false,
            ),
            OptionRow(
                "demangler", OptionTier.ANALYSIS, "C++ demangling",
                "Demangle Itanium C++ names before they reach the symbol table.",
                listOf("on", "off"), "on", implemented = true,
            ),
            OptionRow(
                "pltmarkup", OptionTier.ANALYSIS, "PLT / import markup",
                "Name PLT stubs from relocation order so calls print as library names.",
                listOf("on", "off"), "on", implemented = true,
            ),
            OptionRow(
                "calltargets", OptionTier.ANALYSIS, "Call-target discovery",
                "Add every direct call destination to the function set, not just symbols.",
                listOf("on", "off"), "on", implemented = true,
            ),
            OptionRow(
                "stringrecovery", OptionTier.RENDERING, "String literals",
                "Print printable NUL-terminated data as C string literals at use sites.",
                listOf("on", "off"), "on", implemented = true,
            ),
            OptionRow(
                "addrdirectives", OptionTier.RENDERING, "Address directives",
                "Emit `/* 0x401040 */` comments in the asm pane for every decoded instruction.",
                listOf("on", "off"), "on", implemented = true,
            ),
        )

        private val byName = rows.associateBy { it.name }

        fun row(name: String): OptionRow? = byName[name]

        fun defaults(): OptionSet = OptionSet()
    }
}
