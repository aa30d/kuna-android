# Kuna for Android

[![android](https://github.com/aa30d/kuna-android/actions/workflows/android.yml/badge.svg)](https://github.com/aa30d/kuna-android/actions/workflows/android.yml)
[![latest APK](https://img.shields.io/github/v/release/aa30d/kuna-android?label=download%20APK&color=f2555a)](https://github.com/aa30d/kuna-android/releases/latest)

A native Android app for [Noelo-Lab/kuna](https://github.com/Noelo-Lab/kuna), the
agent-optimized decompiler from the Noelo Lab at the University of Georgia. The workbench
is modelled on the WASM build at [decompile.run](https://decompile.run): dark editor
ground, a function rail, a C pane where every line knows the assembly it came from, and
double-click renaming.

Three things live in this repo:

1. **The app** — Kotlin + Jetpack Compose, `app/`. A decompilation workbench that runs
   entirely on device.
2. **The Rust core** — Kuna's own release build. CI downloads the pinned upstream
   `linux-arm64-musl` binary (`v1.1025`) and ships it inside the APK as
   `jniLibs/arm64-v8a/libkuna_core.so`. Android extracts native libraries into
   `nativeLibraryDir`, which is the one app-visible path that still allows `execve`, so the
   engine runs as a real process and the app talks to it through its CLI
   (`kuna functions`, `kuna decompile`, `kuna disassemble`). Because the core analyses from
   disk and returns one function at a time, a 60 MB input never enters the JVM heap.
3. **The Kotlin engine** — `app/src/main/java/org/noelo/kuna/engine/`, a Kotlin
   implementation of Kuna's phase architecture (P0–P9), used as the fallback on ABIs the
   core is not packaged for and as the source of the assembly and CFG views: loaders for
   ELF/PE/Mach-O, decoders for x86-64 and AArch64, a statement IR, dataflow, type/variable
   recovery, CFG structuring and a C printer with a line → instruction map.

### Which engine runs

| Device | Decompilation | Assembly / CFG views |
|---|---|---|
| `arm64-v8a` (every current phone) | the Rust core, out of process | not available |
| other ABIs | the Kotlin engine, in process (files ≤ 24 MiB) | available |

CI proves three things about the core on every push: the upstream binary runs (its
`functions`, `decompile` and `disassemble` output for `sample.elf` is posted to the pull
request), the `aarch64` build is what gets packaged, and `libkuna_core.so` is really inside
the APK. What CI cannot prove is that a phone lets the process start; if it does not, the app
says so in a copyable error and falls back to the Kotlin engine.

There is also **`preview/`**, a browser mock of the same UI (same tokens, same
interactions) so the design can be looked at without an Android build.


## Install

Every push is built by CI (`.github/workflows/android.yml`) and published as a release
asset, so this link always points at the newest build:

**https://github.com/aa30d/kuna-android/releases/latest/download/app-debug.apk**

Debug-signed, `minSdk` 26, no GitHub login needed. The APK is ~51 MiB because it carries the
Rust core (66 MiB of static `aarch64` binary, deflated). On a phone, open the link and tap
install; on a desktop:

```
adb install -r app-debug.apk
```

Each workflow run also uploads the same file as the **kuna-debug-apk** artifact
(`Actions → android → run → Artifacts`). Builds are debug-signed and not reproducible from
a release tag; build from source if you need to trust the binary.

---

## What this is — and what it is not

On an `arm64-v8a` device the workbench is driven by the Rust core; the Kotlin engine below
is what runs on other ABIs (`x86_64` emulators, `armeabi-v7a`), where it also supplies the
assembly and control-flow views.

What the Kotlin engine implements, on the phone:

| Phase | Implemented in | What it does |
|---|---|---|
| P0 | `Options.kt`, `SymbolTable` | knowledge/configuration plane: option set + rename assertions |
| P1 | `loader/` | format sniffing, ELF/PE/Mach-O parsing, segments, symbols, PLT naming |
| P2 | `disasm/`, `ir/CfgBuilder`, `lift/Lifter` | instruction decode, basic blocks, statement IR |
| P3 | `phases/DataflowPhase` | constant folding, dead-definition removal, string recovery |
| P4 | `phases/CallPhase` | calling convention, parameter registers, return type, thunks |
| P5 | `phases/TypePhase` | type lattice from use sites |
| P6 | `phases/VariablePhase` | names (`a0…`, `v1…`), frame slots, globals |
| P7 | `phases/RegionPhase`, `ir/Graph` | dominators, SCC-based natural loops |
| P8 | `structure/Structurer` | if/while/do-while recovery, goto quality metric |
| P9 | `emit/Printer` | C-like text + position map |

Honest differences from upstream Kuna, all surfaced in the app's Phases screen:

- **P3–P6 run as one pass**, not the mutual fixed-point band with feedback edges.
- **Instruction coverage is a subset.** SSE/AVX encodings decode as data instead of
  instructions; a handful of x86 groups and AArch64 system instructions are unmodelled and
  are reported per function (`unmodelled: …` comments, counted in the phase panel).
- **No SSA materialisation.** Register values stay a block-local expression DAG, which is
  what keeps the output readable without a full heritage pass.
- Option rows that exist upstream but are not implemented here are marked **declared** in
  the Options screen, and the switch is disabled rather than pretending.

---

## The workbench

- **Function rail** — every discovered function, with block count, loop count and the P8
  goto-quality metric (a function with gotos is visibly worse, like it should be).
- **C pane** — syntax-coloured pseudo-C. Tap a line and the right pane shows the assembly
  for it; hover with a mouse and the same preview follows the pointer (the wasm build's
  headline interaction).
- **Rename** — double-tap any name. Variables are per function, functions and globals are
  global; renames are P0 assertions, so they survive re-analysis and update call sites
  without re-running the pipeline.
- **Follow** — tap a called function to jump to it, tap a `dat_` global to see the bytes.
- **Tabs** — `C`, `ASM` (whole function), `CFG` (blocks with successors), and a
  split/single-view toggle for tablets and landscape.
- **Phases** — the live registry: per-phase timings, the artifact each one owns, the
  assertions it recorded, and the warnings for the image.
- **Options** — the three tiers from `docs/options.md`; changing one re-runs the pipeline.
- **Symbols** — searchable symbol table with source (`symtab`, `dynsym`, `export`,
  `import`, `entry`) and navigation.

Opening a file uses the Storage Access Framework and the app also accepts `VIEW`/`SEND`
intents for `application/octet-stream`, `x-elf`, `x-executable` and `x-sharedlib`, so a
binary can be shared straight into Kuna from a file manager or another app.

---

## Build

Requirements: Android Studio (Koala or newer) or JDK 17 + Android SDK 35.

```
# Android Studio: File ▸ Open ▸ this directory, then Run ▸ app
# Command line:
gradle wrapper --gradle-version 8.9     # once: generates the wrapper (the jar is not committed)
./gradlew :app:assembleDebug
./gradlew :app:test                     # JVM tests for loader, decoders, pipeline
```

`minSdk` is 26, `targetSdk` 35, Kotlin 2.0.21, AGP 8.7.3, Compose BOM 2024.12.01. The app
is ARM/x86 device-agnostic; analysis is pure Kotlin with no NDK dependency.

A bundled demo binary lives in `app/src/main/assets/sample/sample.elf` and is rebuilt with:

```
tools/build_sample.sh        # gcc -O0 -static -nostdlib, symbols kept
```

It is deliberately compiled at `-O0` so the decompiler has real stack frames, a rotated
loop, a recursion and an if/else chain to recover — the shapes the phase model is judged
on.

## Preview

```
cd preview && python3 -m http.server 8000    # then open http://localhost:8000
```

The preview replays a **recorded analysis** of the bundled sample (the instruction stream
in `preview/data.js` is parsed out of `objdump` by `tools/gen_preview_data.py`), so the
assembly pane is real while the pseudo-C is the shape the Kotlin printer produces. The
engine itself does not run in the browser.

```
node tools/check_preview.js        # renders every view against a stub DOM
```

The checker exercises the tokenizer, the rename overlay, the byte-level data dump and the
option transforms (`loopexitcond`, `postinc`), so a broken render fails loudly instead of
just looking odd.

## Layout

```
app/src/main/java/org/noelo/kuna/
  engine/
    BinaryImage.kt  KunaProgram.kt  Options.kt  Pipeline.kt  NameResolver.kt
    loader/         Loader, ElfLoader, PeLoader, MachOLoader, Normalize
    disasm/         Instruction, X86Decoder, Arm64Decoder, Disassembler
    ir/             Expr, Stmt, FunctionIR, CfgBuilder, Graph, RegisterEffects, ExprUtil
    lift/           Lifter
    structure/      Structurer
    emit/           Printer
    phases/         P1 Partition … P9 Emit + the Phase registry
  ui/
    MainActivity, KunaApp, WorkbenchViewModel
    theme/Theme.kt
    components/     CodePane, Highlight, Ui
    screens/        Home, Workbench, Phases, Options, Sheets
app/src/test/java/…      loader, decoder, pipeline and folding tests
preview/                 browser mock of the UI
tools/                   sample binary build + preview data generator
```

## Credits

Kuna is built by the [Noelo Lab](https://noelo.org/) (University of Georgia) and is
Apache-2.0. The phase model, the option catalog and the naming conventions (`a0`, `v1`,
`dat_…`) come from that project and its `docs/phases.md` / `docs/options.md`. The visual
language — editor ground, syntax palette, "hover a line for its assembly", side-by-side
views — follows the WASM build at decompile.run. This repo contains only the Android port.
