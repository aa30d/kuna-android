package org.noelo.kuna.engine.ir

/** Scalar types the P5 lattice can produce. Deliberately small and honest. */
enum class DType(val cName: String, val size: Int) {
    UNKNOWN("int", 4),
    BOOL("bool", 1),
    I8("char", 1),
    U8("uchar", 1),
    I16("short", 2),
    U16("ushort", 2),
    I32("int", 4),
    U32("uint", 4),
    I64("long", 8),
    U64("ulong", 8),
    PTR("void *", 8),
    VOID("void", 0);

    fun signedName(): String = when (this) {
        I8 -> "char"
        I16 -> "short"
        I32 -> "int"
        I64 -> "long"
        U8 -> "uchar"
        U16 -> "ushort"
        U32 -> "uint"
        U64 -> "ulong"
        else -> cName
    }
}

/** Where a value lived before P6 named it. */
enum class VarKind { REGISTER, STACK, PARAM, GLOBAL, TMP }

enum class BinOp(val c: String) {
    ADD("+"), SUB("-"), MUL("*"), DIV("/"), SDIV("/"), REM("%"), AND("&"), OR("|"), XOR("^"),
    SHL("<<"), SHR(">>"), SAR(">>"),
    EQ("=="), NE("!="),
    LT("<"), LE("<="), GT(">"), GE(">="),
    LTU("<"), LEU("<="), GTU(">"), GEU(">="),
    BOOL_AND("&&"), BOOL_OR("||");

    val isComparison: Boolean
        get() = this == EQ || this == NE || this == LT || this == LE || this == GT || this == GE ||
            this == LTU || this == LEU || this == GTU || this == GEU

    val isLogical: Boolean get() = this == BOOL_AND || this == BOOL_OR
}

enum class UnOp(val c: String) {
    NEG("-"), NOT("~"), LOGICAL_NOT("!"), DEREF("*"), ADDR_OF("&");
}

enum class CastKind { ZERO_EXTEND, SIGN_EXTEND, TRUNCATE, REINTERPRET, TO_BOOL }

/**
 * Expression nodes are built directly by the lifter, so the op-graph is an expression DAG.
 * `size` is the width in bytes of the value the node produces.
 */
sealed class Expr {
    abstract val size: Int

    data class Const(val value: Long, override val size: Int = 4) : Expr() {
        fun asSigned(): Long = when (size) {
            1 -> value.toByte().toLong()
            2 -> value.toShort().toLong()
            4 -> value.toInt().toLong()
            else -> value
        }

        val isZero: Boolean get() = value == 0L
        val isOne: Boolean get() = value == 1L
        val isAllOnes: Boolean get() = asSigned() == -1L
    }

    data class VarRef(
        val key: String,
        override val size: Int = 4,
        val kind: VarKind = VarKind.REGISTER,
        val offset: Long = 0,
        val name: String = key,
        val type: DType = DType.UNKNOWN,
    ) : Expr()

    data class Temp(val id: Int, override val size: Int = 4) : Expr()

    /** `*(size *)(ptr)` — a load. `stringAt` is set when the target is a recovered C string. */
    data class Load(
        val ptr: Expr,
        override val size: Int = 4,
        val signed: Boolean = false,
        val stringAt: Long? = null,
        val stringValue: String? = null,
    ) : Expr()

    data class Bin(
        val op: BinOp,
        val left: Expr,
        val right: Expr,
        override val size: Int = 4,
    ) : Expr()

    data class Un(val op: UnOp, val operand: Expr, override val size: Int = 4) : Expr()

    data class Cast(
        val operand: Expr,
        override val size: Int = 4,
        val kind: CastKind = CastKind.TRUNCATE,
        val from: DType = DType.UNKNOWN,
        val to: DType = DType.UNKNOWN,
    ) : Expr()

    /** A call; [target] is the statically known destination when there is one. */
    data class Call(
        val target: Long?,
        val name: String?,
        val args: List<Expr>,
        override val size: Int = 4,
        val returnsValue: Boolean = true,
    ) : Expr()

    /** A named global (`dat_402010`, or a symbol) read as a value. */
    data class Global(
        val address: Long,
        override val size: Int = 4,
        val name: String = "dat",
    ) : Expr()

    /** The address of a global — `&name`, or a string literal when one lives there. */
    data class GlobalAddr(
        val address: Long,
        override val size: Int = 8,
        val name: String = "dat",
        val stringValue: String? = null,
    ) : Expr()

    /** `cond ? a : b`, produced by cmov / csel / setcc. */
    data class Select(
        val condition: Expr,
        val whenTrue: Expr,
        val whenFalse: Expr,
        override val size: Int = 4,
    ) : Expr()

    data class StringLit(val value: String, val address: Long, override val size: Int = 8) : Expr()
}

/** A lifted statement. `addr` is the instruction address, which powers the line↔asm map. */
sealed class Stmt {
    abstract val addr: Long

    data class Assign(val dst: Expr, val src: Expr, override val addr: Long) : Stmt()

    data class Store(
        val ptr: Expr,
        val value: Expr,
        val size: Int,
        override val addr: Long,
    ) : Stmt()

    data class CallStmt(
        val call: Expr.Call,
        override val addr: Long,
        val result: Expr? = null,
    ) : Stmt()

    data class Branch(
        val target: Long,
        val conditional: Boolean,
        val condition: Expr?,
        override val addr: Long,
    ) : Stmt()

    data class Return(val value: Expr?, override val addr: Long) : Stmt()

    /** An instruction the lifter could not model; kept visible instead of silently dropped. */
    data class Unsupported(val text: String, override val addr: Long) : Stmt()
}
