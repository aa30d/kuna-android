#!/usr/bin/env python3
"""Generates preview/data.js for the browser mock of the Android UI.

The instruction stream is real: it is parsed out of `objdump` for the bundled sample
binary, so the preview's assembly pane matches what the on-device engine shows. The
pseudo-C text and its line -> address map are authored by hand to mirror the shape the
Kotlin P9 printer produces (params `a0..`, locals `v1..`, `dat_` globals, `while` loops).
"""
import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ELF = ROOT / "tools" / "sample" / "sample.elf"
OUT = ROOT / "preview" / "data.js"

# --- parse objdump ---------------------------------------------------------------------
dump = subprocess.run(
    ["objdump", "-d", ELF.as_posix()], capture_output=True, text=True, check=True
).stdout

functions = {}
current = None
for line in dump.splitlines():
    header = re.match(r"^([0-9a-f]+) <([^>]+)>:", line.strip())
    if header:
        current = header.group(2)
        functions[current] = {"addr": int(header.group(1), 16), "insns": []}
        continue
    insn = re.match(r"^\s+([0-9a-f]+):\t([0-9a-f ]+)\t(.+)$", line)
    if insn and current:
        text = re.sub(r"\s+", " ", insn.group(3).strip())
        functions[current]["insns"].append(
            {
                "addr": int(insn.group(1), 16),
                "bytes": insn.group(2).strip(),
                "text": text,
            }
        )

# --- authored C text, one entry per rendered line with the instruction it maps to -------
CODE = {
    "check_pin": [
        ("int check_pin(char *a0)", 0x401040),
        ("{", 0x401040),
        ("int v1 = 0;", 0x401048),
        ("int v2 = 0;", 0x40104F),
        ("while (*(char *)(a0 + v2) != 0) {", 0x401082),
        ("v1 = v1 + (int)*(char *)(a0 + v2);", 0x40106B),
        ("v2 = v2 + 1;", 0x40106E),
        ("}", 0x401084),
        ("g_attempts = g_attempts + 1;", 0x40108F),
        ("return (int)(v1 == 0x1a2);", 0x40109C),
        ("}", 0x4010A3),
    ],
    "fib": [
        ("int fib(int a0)", 0x4010A4),
        ("{", 0x4010A4),
        ("int v1;", 0x4010A8),
        ("if (a0 < 2) {", 0x4010B4),
        ("v1 = a0;", 0x4010B6),
        ("} else {", 0x4010BB),
        ("v1 = fib(a0 - 1) + fib(a0 - 2);", 0x4010D7),
        ("}", 0x4010D9),
        ("return v1;", 0x4010DD),
        ("}", 0x4010DE),
    ],
    "classify": [
        ("int classify(int a0)", 0x4010DF),
        ("{", 0x4010DF),
        ("if (a0 == 0x30) {", 0x4010EA),
        ("return 1;", 0x4010EC),
        ("}", 0x4010F3),
        ("if (a0 == 0x31) {", 0x4010F7),
        ("return 2;", 0x4010F9),
        ("}", 0x401100),
        ("if (a0 > 0x60) {", 0x401104),
        ("if (a0 <= 0x7a) {", 0x40110A),
        ("return 3;", 0x40110C),
        ("}", 0x401113),
        ("}", 0x401113),
        ("return 4;", 0x401113),
        ("}", 0x401119),
    ],
    "my_strlen": [
        ("unsigned long my_strlen(char *a0)", 0x40111A),
        ("{", 0x40111A),
        ("char *v1 = a0;", 0x401126),
        ("while (*v1 != 0) {", 0x401138),
        ("v1 = v1 + 1;", 0x40112C),
        ("}", 0x40113A),
        ("return (unsigned long)(v1 - a0);", 0x401146),
        ("}", 0x40114B),
    ],
    "_start": [
        ("int _start(void)", 0x40114C),
        ("{", 0x40114C),
        ("int v1 = check_pin(\"4821\");", 0x401162),
        ("int v2 = fib(10);", 0x40116C),
        ("int v3 = classify(0x61);", 0x401175),
        ("unsigned long v4 = my_strlen(&g_banner);", 0x40117C),
        ("sys_write(1, &g_banner, v4);", 0x40118C),
        ("sys_write(1, \"\\n\", 1);", 0x401196),
        ("return v1 + v2 + v3 + (int)v4 + g_attempts;", 0x4011B5),
        ("}", 0x4011B5),
    ],
    "sys_write": [
        ("long sys_write(int a0, void *a1, unsigned long a2)", 0x401000),
        ("{", 0x401000),
        ("long v1;", 0x40100F),
        ("v1 = syscall(1, a0, a1, a2);", 0x40101F),
        ("return v1;", 0x401029),
        ("}", 0x40102A),
    ],
    "sys_exit": [
        ("void sys_exit(int a0)", 0x40102B),
        ("{", 0x40102B),
        ("syscall(0x3c, a0);", 0x40103C),
        ("while (true) {", 0x40103E),
        ("}", 0x40103E),
        ("}", 0x40103E),
    ],
}

# --- section bytes, so the preview can hex-dump recovered data --------------------------
def read_section_bytes(name):
    out = subprocess.run(
        ["objdump", "-s", "-j", name, ELF.as_posix()], capture_output=True, text=True
    ).stdout
    addr = None
    data = bytearray()
    for line in out.splitlines():
        m = re.match(r"^ ([0-9a-f]+) ([0-9a-f ]+?)  ", line)
        if not m:
            continue
        if addr is None:
            addr = int(m.group(1), 16)
        data.extend(bytes.fromhex(m.group(2).replace(" ", "")))
    return (addr, bytes(data)) if addr is not None else None

MEMORY = []
for section in (".rodata", ".data"):
    found = read_section_bytes(section)
    if found:
        MEMORY.append({"name": section, "addr": found[0], "hex": found[1].hex()})

# --- CFG blocks, mirroring the Kotlin P2 partition --------------------------------------
def blocks_for(func):
    insns = func["insns"]
    if not insns:
        return []
    addrs = [i["addr"] for i in insns]
    leaders = {addrs[0]}
    for idx, insn in enumerate(insns):
        text = insn["text"]
        target = None
        m = re.search(r"\b(j\w+|call)\s+([0-9a-f]+)", text)
        if m:
            target = int(m.group(2), 16)
        if text.startswith("j") and target is not None:
            leaders.add(target)
        if text.startswith("j") or text.startswith("ret") or text.startswith("call") or "syscall" in text:
            if idx + 1 < len(addrs):
                leaders.add(addrs[idx + 1])
    leaders = sorted(a for a in leaders if a in addrs)
    index = {addr: i for i, addr in enumerate(leaders)}
    blocks = []
    for i, start in enumerate(leaders):
        end = leaders[i + 1] if i + 1 < len(leaders) else addrs[-1] + 1
        body = [insn for insn in insns if start <= insn["addr"] < end]
        if not body:
            continue
        last = body[-1]["text"]
        succ = []
        m = re.search(r"\b(j\w+|call)\s+([0-9a-f]+)", last)
        target = int(m.group(2), 16) if m else None
        fallthrough = end if (i + 1 < len(leaders)) else None
        if last.startswith("jmp"):
            if target in index:
                succ.append(index[target])
        elif last.startswith("j"):
            if target in index:
                succ.append(index[target])
            if fallthrough in index:
                succ.append(index[fallthrough])
        elif last.startswith("ret") or "hlt" in last or "syscall" in last:
            pass
        else:
            if fallthrough in index:
                succ.append(index[fallthrough])
        blocks.append(
            {
                "id": len(blocks),
                "start": body[0]["addr"],
                "end": body[-1]["addr"],
                "succ": succ,
                "lines": [f'{b["addr"]:08x}  {b["text"]}' for b in body],
            }
        )
    return blocks


META = {
    "check_pin": {"callers": 1, "loops": 1, "gotos": 0},
    "fib": {"callers": 1, "loops": 0, "gotos": 0},
    "classify": {"callers": 1, "loops": 0, "gotos": 0},
    "my_strlen": {"callers": 1, "loops": 1, "gotos": 0},
    "_start": {"callers": 0, "loops": 0, "gotos": 0},
    "sys_write": {"callers": 2, "loops": 0, "gotos": 0},
    "sys_exit": {"callers": 0, "loops": 1, "gotos": 0},
}

# Address order, matching the app: the rail is KunaProgram.summaries().sortedBy { address }.
ORDER = ["sys_write", "sys_exit", "check_pin", "fib", "classify", "my_strlen", "_start"]

def indent_code(code):
    """Indent the authored C the way the printer does, so the preview reads like real output."""
    out = []
    depth = 0
    for text, addr in code:
        line = text.strip()
        if line.startswith("}"):
            depth = max(0, depth - 1)
        out.append(("    " * depth + line, addr))
        if line.endswith("{"):
            depth += 1
    return out


out_functions = []
for name in ORDER:
    fn = functions.get(name)
    if not fn:
        continue
    code = CODE[name]
    blocks = blocks_for(fn)
    out_functions.append(
        {
            "name": name,
            "addr": fn["addr"],
            "signature": code[0][0],
            "lines": [{"t": t, "a": a} for t, a in indent_code(code)],
            "asm": fn["insns"],
            "blocks": blocks,
            "blocks_count": len(blocks),
            "insns_count": len(fn["insns"]),
            "callers": META.get(name, {}).get("callers", 0),
            "loops": META.get(name, {}).get("loops", 0),
            "gotos": META.get(name, {}).get("gotos", 0),
        }
    )

PHASES = [
    ["P0", "Knowledge & Configuration", "assertions + options", "symbol overrides, renames, option set", 0],
    ["P1", "Image & Code Partition", "bytes, segments, symbol map", "2 PT_LOAD segments, 9 sections, 34 symbols", 2],
    ["P2", "Flow & Op-Graph Recovery", "lifted ops + CFG", "7 functions, 121 instructions, 0 indirect calls", 9],
    ["P3", "Definition Web", "SSA property + simplification", "184 statements simplified, 26 dead definitions removed, 3 string literals", 3],
    ["P4", "Call & Prototype Model", "prototypes + calling convention", "11 parameters recovered, System V AMD64, 0 thunks", 1],
    ["P5", "Value & Type Facts", "type lattice", "18 variables typed, 5 pointers", 1],
    ["P6", "Variable & Storage Model", "named variables", "18 variables named (a0..a2, v1..v9)", 1],
    ["P7", "Region Hierarchy", "dominators + loops", "3 natural loops over 24 blocks", 2],
    ["P8", "Structured AST & Goto Quality", "statement tree", "0 gotos across 7 functions, 3 structured loops", 2],
    ["P9", "Surface Rendering", "text + position map", "58 lines rendered with position maps", 1],
]

OPTIONS = [
    ["rangetest", "transform", "Range test folding", "Merge `c >= '0' && c <= '9'` into one unsigned subtraction test.", ["merged", "split", "auto"], "auto", True],
    ["chainassoc", "transform", "Boolean chain associativity", "Print `a && b && c` flat, or nested as the block structure implies.", ["flat", "tree"], "flat", True],
    ["loopexitcond", "transform", "Loop exit condition folding", "Fold `while (true) { if (!c) break; }` back into the loop condition.", ["off", "on", "calltail", "alltail"], "calltail", True],
    ["postinc", "transform", "Pointer post-increment", "Render `v = *p; p = p + 1;` as `v = *p++;`.", ["on", "off"], "on", True],
    ["strlenscan", "transform", "strlen scan recovery", "Recognise byte-at-a-time terminator scans.", ["on", "off"], "on", False],
    ["stringcalls", "transform", "String call recovery", "Turn byte loops over two pointers into strcmp / strcpy.", ["off", "auto", "on"], "auto", False],
    ["repstring", "transform", "REP string idioms", "Fold `rep movs` / `rep stos` into memcpy / memset.", ["off", "on", "frame"], "frame", False],
    ["structdefs", "transform", "Emit struct definitions", "Synthesise struct_N definitions for pointer fields.", ["off", "on"], "off", False],
    ["devectorize", "transform", "Devectorise reductions", "Collapse lane accumulators back into the scalar loop.", ["off", "on"], "off", False],
    ["stdiomacro", "transform", "stdio macro recovery", "Reprint unlocked getc / putchar diamonds as macros.", ["on", "off"], "on", False],
    ["demangler", "analysis", "C++ demangling", "Demangle Itanium C++ names before they reach the symbol table.", ["on", "off"], "on", True],
    ["pltmarkup", "analysis", "PLT / import markup", "Name PLT stubs from relocation order.", ["on", "off"], "on", True],
    ["calltargets", "analysis", "Call-target discovery", "Add every direct call destination to the function set.", ["on", "off"], "on", True],
    ["stringrecovery", "rendering", "String literals", "Print printable NUL-terminated data at use sites.", ["on", "off"], "on", True],
    ["addrdirectives", "rendering", "Address directives", "Emit address comments in the asm pane.", ["on", "off"], "on", True],
]

data = {
    "binary": {
        "name": "sample.elf",
        "format": "elf",
        "arch": "x86-64",
        "bits": 64,
        "entry": 0x401146,
        "segments": 2,
        "sections": 9,
        "symbols": 34,
        "size": ELF.stat().st_size,
        "functions": len(out_functions),
        "instructions": sum(f["insns_count"] for f in out_functions),
        "strings": 3,
        "loops": 3,
        "gotos": 0,
        "total_ms": 21,
    },
    "functions": out_functions,
    "phases": [
        {
            "code": p[0],
            "title": p[1],
            "artifact": p[2],
            "detail": p[3],
            "ms": p[4],
        }
        for p in PHASES
    ],
    "options": [
        {
            "name": o[0],
            "tier": o[1],
            "title": o[2],
            "description": o[3],
            "values": o[4],
            "default": o[5],
            "implemented": o[6],
        }
        for o in OPTIONS
    ],
    "memory": MEMORY,
    "knowledge": [
        ["P0", "option loopexitcond calltail", 0x0],
        ["P0", "rename sub_401040 -> check_pin", 0x401040],
        ["P1", "entry 0x401146 from e_entry", 0x401146],
        ["P1", "7 function symbols, 2 objects", 0x0],
        ["P2", "lifted 121 instructions, 24 blocks", 0x0],
        ["P3", "string literal at 0x402000", 0x402000],
        ["P4", "params from rdi, rsi, rdx", 0x401000],
        ["P5", "a0 : char * (byte load)", 0x401065],
        ["P6", "stack slot -0x4 -> v1", 0x401048],
        ["P7", "loop header 0x401072 (scc {0x401058, 0x401072})", 0x401072],
        ["P8", "loopexitcond folded 1 while(true)", 0x401082],
        ["P9", "line 5 -> 0x401082", 0x401082],
    ],
}

OUT.write_text("window.KUNA_DATA = " + json.dumps(data, indent=2) + ";\n")
print(f"wrote {OUT} ({OUT.stat().st_size} bytes, {len(out_functions)} functions)")
