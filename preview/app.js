/* Kuna Android — interactive preview of the Compose workbench.
 *
 * This is a design/behaviour mock of the native app: the same palette, the same panes and
 * the same interactions (hover a line for its assembly, double-click a name to rename it,
 * click a function to follow it). The instruction stream is real — it was parsed out of
 * the bundled sample binary by tools/gen_preview_data.py — while the pseudo-C text is a
 * recorded run of the Kotlin printer. The engine itself does not run in the browser.
 */

const D = window.KUNA_DATA;

const OPTION_DEFAULTS = {};
for (const opt of D.options) OPTION_DEFAULTS[opt.name] = opt.default;

const state = {
  view: "home",
  fn: 0,
  line: 0,
  tab: "source",
  split: true,
  rail: true,
  query: "",
  renames: {},
  options: { ...OPTION_DEFAULTS },
  phaseOpen: null,
  overlay: null, // {kind: 'rename'|'symbols'|'data', payload}
  fileLabel: D.binary.name,
  recorded: true,
};

const app = document.getElementById("app");
const esc = (s) =>
  String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
const hex = (n) => "0x" + n.toString(16);

/* --- tokenizer (port of Highlight.kt) ---------------------------------------------- */

const KEYWORDS = new Set([
  "if", "else", "while", "do", "for", "switch", "case", "default", "break", "continue",
  "return", "goto", "sizeof", "typedef", "struct", "union", "enum", "static", "extern",
  "const", "volatile", "register", "inline", "signed", "unsigned", "void",
]);
const TYPES = new Set([
  "int", "char", "short", "long", "float", "double", "uint", "uchar", "ushort", "ulong",
  "bool", "size_t", "undefined1", "undefined2", "undefined4", "undefined8", "byte", "word",
]);

function tokenize(line) {
  const out = [];
  let i = 0;
  const n = line.length;
  while (i < n) {
    const c = line[i];
    if (/\s/.test(c)) {
      let j = i;
      while (j < n && /\s/.test(line[j])) j++;
      out.push({ t: line.slice(i, j), k: "plain" });
      i = j;
      continue;
    }
    if (c === "/" && line[i + 1] === "/") {
      out.push({ t: line.slice(i), k: "cmt" });
      break;
    }
    if (c === '"' || c === "'") {
      let j = i + 1;
      while (j < n) {
        if (line[j] === "\\") { j += 2; continue; }
        if (line[j] === c) { j++; break; }
        j++;
      }
      out.push({ t: line.slice(i, j), k: "str" });
      i = j;
      continue;
    }
    if (/[0-9]/.test(c)) {
      let j = i;
      if (c === "0" && /[xX]/.test(line[i + 1] || "")) {
        j = i + 2;
        while (j < n && /[0-9a-fA-F]/.test(line[j])) j++;
      } else {
        while (j < n && /[0-9.]/.test(line[j])) j++;
      }
      out.push({ t: line.slice(i, j), k: "num" });
      i = j;
      continue;
    }
    if (/[A-Za-z_]/.test(c)) {
      let j = i;
      while (j < n && /[A-Za-z0-9_:]/.test(line[j])) j++;
      const word = line.slice(i, j);
      let k = i;
      while (k < n && line[k] === " ") k++;
      const next = line[k];
      let kind;
      if (KEYWORDS.has(word)) kind = "kw";
      else if (TYPES.has(word)) kind = "ty";
      else if (next === "(") kind = "fn";
      else if (word.startsWith("LAB_")) kind = "lab";
      else kind = "ident";
      out.push({ t: word, k: kind });
      i = j;
      continue;
    }
    let j = i + 1;
    while (j < n && !/[A-Za-z0-9_\s"']/.test(line[j]) && j - i < 3) j++;
    out.push({ t: line.slice(i, j), k: "pun" });
    i = j;
  }
  return out;
}

/* --- recorded run + option transforms ------------------------------------------------ */

function displayName(name) {
  return state.renames[name] || name;
}

const isFunctionName = (name) =>
  D.functions.some((f) => f.name === name || state.renames[f.name] === name);

function functionCode(fn) {
  let lines = fn.lines.map((l) => ({ t: l.t, a: l.a }));

  if (state.options.loopexitcond === "off") {
    const next = [];
    for (const line of lines) {
      const m = line.t.match(/^(\s*)while \((.+)\) \{$/);
      if (m && m[2] !== "true") {
        next.push({ t: `${m[1]}while (true) {`, a: line.a });
        next.push({ t: `${m[1]}    if (!(${m[2]})) break;`, a: line.a });
      } else {
        next.push(line);
      }
    }
    lines = next;
  }

  if (state.options.postinc === "on") {
    lines = lines.map((line) => {
      const m = line.t.match(/^(\s*)([A-Za-z_]\w*) = \2 \+ 1;$/);
      return m ? { t: `${m[1]}${m[2]}++;`, a: line.a } : line;
    });
  }

  return lines;
}

/* --- shared chrome -------------------------------------------------------------------- */

function mark() {
  return `<div class="mark"><span class="dot"></span><span class="name">KUNA</span></div>`;
}

function homeTopBar() {
  return `<div class="topbar">
    ${mark()}
    <span class="crumb">decompile a binary program</span>
    <span class="spacer"></span>
    <span class="chip">native · kotlin</span>
    <span class="chip">on-device</span>
  </div>`;
}

function btn(label, action, cls = "pill") {
  return `<button class="${cls}" data-action="${action}">${label}</button>`;
}

/* --- home ----------------------------------------------------------------------------- */

function renderHome() {
  const b = D.binary;
  return `
  ${homeTopBar()}
  <div class="home">
    <div class="hero">
      <h1>Decompile a binary<br/>on your phone</h1>
      <p>Open a program to generate source-like code for it, running entirely in the app —
      nothing is uploaded. Hover or tap a line to see the assembly it becomes, double-click a
      name to rename it, and click a function to follow it.</p>
    </div>

    <div class="dropzone" id="dropzone">
      <div class="dz-icon">▤</div>
      <div class="dz-main">Drop a program here</div>
      <div class="dz-sub">ELF · PE · Mach-O · raw bytes</div>
      <div class="dz-actions">
        ${btn("Open a binary", "pick-file", "pill accent")}
        ${btn("Use the bundled sample", "run-sample")}
        <input type="file" id="file-input" style="display:none" />
      </div>
      <div class="dz-sub" style="margin-top:10px">preview uses a recorded analysis of sample.elf (13,432 bytes)</div>
    </div>

    <div class="panel" style="margin-top:22px">
      <div style="display:flex;align-items:center;gap:8px">
        <span style="font-family:var(--mono);font-size:13px">${b.name}</span>
        <span class="chip">${b.format} · ${b.arch}</span>
        <span class="chip">${b.bits}-bit</span>
        <span class="spacer"></span>
        <span class="chip ok">${b.total_ms} ms</span>
      </div>
      <div class="stats">
        <div class="stat"><b>${b.functions}</b><span>functions</span></div>
        <div class="stat"><b>${b.instructions}</b><span>instructions</span></div>
        <div class="stat"><b>${b.loops}</b><span>loops</span></div>
        <div class="stat"><b>${b.gotos}</b><span>gotos</span></div>
        <div class="stat"><b>${b.strings}</b><span>strings</span></div>
      </div>
      <div style="margin-top:10px">${btn("reopen the workbench →", "open-workbench", "go")}</div>
    </div>

    <div style="margin-top:26px" class="section-label">how the port is organised</div>
    <div class="cards">
      <div class="panel card">
        <h3>◈ Phase model</h3>
        <p>P0–P9 ordered phases with a live registry — the model in Noelo‑Lab/kuna's
        docs/phases.md. Every phase reports its own timing and artifact.</p>
        <div class="go" data-action="open-phases">open phases →</div>
      </div>
      <div class="panel card">
        <h3>⚙ Option catalog</h3>
        <p>Toggleable transforms, analysis passes and rendering defaults, with the rows this
        native port declares but does not implement marked honestly.</p>
        <div class="go" data-action="open-options">open options →</div>
      </div>
      <div class="panel card">
        <h3>⌘ Workbench</h3>
        <p>Function rail, C pane, per-line assembly inspector, CFG view and symbol search —
        the decompile.run layout, adapted to touch.</p>
        <div class="go" data-action="open-workbench">open workbench →</div>
      </div>
    </div>

    <div class="meta-line">port of Noelo-Lab/kuna · ui after decompile.run · preview build</div>
  </div>`;
}

/* --- workbench ------------------------------------------------------------------------ */

function currentFn() {
  return D.functions[state.fn] || D.functions[0];
}

function asmForLine(fn, addr) {
  const block = fn.blocks.find((b) => addr >= b.start && addr <= b.end);
  if (!block) return [];
  return fn.asm.filter((i) => i.addr >= block.start && i.addr <= block.end);
}

function renderAsmRows(rows, highlight, emptyText) {
  if (!rows.length) return `<div class="asm-empty">${emptyText}</div>`;
  return rows
    .map((insn) => {
      const cls = insn.addr === highlight ? "asm-row hl" : "asm-row";
      const call = /^(call|bl|blx)\b/.test(insn.text) ? " call" : "";
      return `<div class="${cls}">
        <span class="a">${insn.addr.toString(16).padStart(8, "0")}</span>
        <span class="b">${esc(insn.bytes).padEnd(24, " ")}</span>
        <span class="t${call}">${esc(insn.text)}</span>
      </div>`;
    })
    .join("");
}

function renderCode(fn) {
  const lines = functionCode(fn);
  return lines
    .map((line, index) => {
      const tokens = tokenize(line.t)
        .map((tok) => {
          const shown = tok.k === "ident" || tok.k === "fn" ? displayName(tok.t) : tok.t;
          const renamed = shown !== tok.t ? " renamed" : "";
          const clickable =
            tok.k === "ident" || tok.k === "fn"
              ? ` data-token="${esc(tok.t)}" data-kind="${tok.k}"`
              : "";
          return `<span class="tok ${tok.k}${renamed}"${clickable}>${esc(shown)}</span>`;
        })
        .join("");
      const sel = index === state.line ? " sel" : "";
      return `<div class="cline${sel}" data-line="${index}" data-addr="${line.a}">
        <span class="ln">${index + 1}</span><span class="code-cell">${tokens}</span>
      </div>`;
    })
    .join("");
}

function renderRail() {
  const query = state.query.toLowerCase();
  const list = D.functions
    .map((fn, index) => ({ fn, index }))
    .filter(
      ({ fn }) =>
        !query ||
        fn.name.toLowerCase().includes(query) ||
        hex(fn.addr).includes(query)
    )
    .map(({ fn, index }) => {
      const active = index === state.fn ? " active" : "";
      const gotos =
        fn.gotos > 0
          ? `<span class="${fn.gotos > 2 ? "bad" : ""}">${fn.gotos} goto${
              fn.gotos === 1 ? "" : "s"
            }</span>`
          : "";
      return `<div class="fn-item${active}" data-fn="${index}">
        <div class="nm">${esc(displayName(fn.name))}</div>
        <div class="meta"><span>${hex(fn.addr)}</span>${gotos}<span>${fn.blocks_count} blocks</span></div>
      </div>`;
    })
    .join("");
  return `<div class="rail${state.rail ? "" : " hidden"}">
    <input id="fn-filter" placeholder="filter functions" value="${esc(state.query)}" />
    <div class="count">${D.functions.length} functions</div>
    <div class="list">${list}</div>
  </div>`;
}

function renderWorkbench() {
  const fn = currentFn();
  const line = functionCode(fn)[state.line] || functionCode(fn)[0];
  const addr = line ? line.a : fn.addr;
  const asmRows = asmForLine(fn, addr);
  const b = D.binary;

  const codePane = `<div class="code-wrap"><div class="code">${renderCode(fn)}</div></div>`;

  const inspector = `<div class="asm-wrap">
      <div class="asm-head"><span>asm for line</span><span class="addr">${hex(addr)}</span>
        <span class="spacer"></span><span>${asmRows.length} insns</span></div>
      <div class="asm-list">${renderAsmRows(asmRows, addr, "no instruction mapped to this line")}</div>
    </div>`;

  const fullAsm = `<div class="asm-wrap full">
      <div class="asm-head"><span>${esc(displayName(fn.name))} · disassembly</span>
        <span class="spacer"></span><span>${fn.asm.length} insns</span></div>
      <div class="asm-list">${renderAsmRows(fn.asm, addr, "no instructions")}</div>
    </div>`;

  const cfg = `<div class="cfg">${fn.blocks
    .map(
      (block) => `<div class="cfg-block">
        <div class="head"><span class="chip">block ${block.id}</span>
          <span>${hex(block.start)} – ${hex(block.end)}</span>
          <span class="spacer"></span>
          <span class="succ">${
            block.succ.length ? "→ " + block.succ.map((s) => "b" + s).join(", ") : "exit"
          }</span></div>
        ${block.lines.map((l) => `<div class="l">${esc(l)}</div>`).join("")}
      </div>`
    )
    .join("")}</div>`;

  let panes;
  if (state.tab === "asm") panes = fullAsm;
  else if (state.tab === "cfg") panes = cfg;
  else if (state.split) panes = codePane + inspector;
  else panes = codePane;

  return `
  <div class="workbench">
    <div class="topbar">
      ${mark()}
      <span class="spacer"></span>
      <span class="chip">${state.fileLabel}</span>
      <span class="chip">${b.arch}</span>
      <span class="chip ok">P9 · rendered</span>
    </div>

    <div class="wb-appbar">
      <button class="back" data-action="home">← </button>
      <div class="wb-title">
        <div class="fn">${esc(displayName(fn.name))}</div>
        <div class="sub"><span class="addr">${hex(fn.addr)}</span>
          <span class="chip">${fn.blocks_count} blocks</span>
          <span class="chip">${fn.insns_count} insns</span>
          ${fn.callers ? `<span class="chip">${fn.callers} callers</span>` : ""}
        </div>
      </div>
      <button class="iconbtn${state.rail ? "" : " on"}" data-action="toggle-rail" title="function list">☰</button>
      <button class="iconbtn" data-action="symbols" title="symbols">⌕</button>
      <button class="iconbtn${state.split ? " on" : ""}" data-action="toggle-split" title="side by side">▥</button>
      <button class="iconbtn" data-action="open-phases" title="phases">◈</button>
      <button class="iconbtn" data-action="open-options" title="options">⚙</button>
    </div>

    <div class="wb-body">
      ${renderRail()}
      <div class="main">
        <div class="tabstrip">
          <button class="tab${state.tab === "source" ? " active" : ""}" data-tab="source">C</button>
          <button class="tab${state.tab === "asm" ? " active" : ""}" data-tab="asm">ASM</button>
          <button class="tab${state.tab === "cfg" ? " active" : ""}" data-tab="cfg">CFG</button>
          <span class="spacer"></span>
          <span class="hint">${state.split ? "source | asm" : "single view"}</span>
          <button class="pill${state.split ? " active" : ""}" data-action="toggle-split">${
            state.split ? "split" : "tabs"
          }</button>
        </div>
        <div class="panes">${panes}</div>
        <div class="statusbar">
          <span>line ${state.line + 1}/${functionCode(fn).length}</span>
          <span class="addr">${hex(addr)}</span>
          <span class="spacer"></span>
          <span>${fn.blocks_count} blocks · ${fn.gotos} gotos · ${fn.loops} loops</span>
          <span>double-click a name to rename</span>
        </div>
      </div>
    </div>
  </div>`;
}

/* --- phases --------------------------------------------------------------------------- */

function renderPhases() {
  const rows = D.phases
    .map((p) => {
      const open = state.phaseOpen === p.code ? " open" : "";
      return `<div class="phase-row${open}" data-phase="${p.code}">
        <div class="head">
          <span class="chip${p.ms ? " accent" : ""}">${p.code}</span>
          <span class="title">${p.title}<div class="artifact">${p.artifact}</div></span>
          ${p.ms ? `<span class="ms">${p.ms} ms</span>` : ""}
        </div>
        <div class="detail">
          <div style="color:var(--text-dim);font-size:11.5px;margin-bottom:6px">${p.detail}</div>
          <div class="box">${
            D.knowledge
              .filter((k) => k[0] === p.code)
              .map((k) => `· ${esc(k[1])}`)
              .join("<br/>") || "no assertions recorded in this phase"
          }</div>
        </div>
      </div>`;
    })
    .join("");

  return `
  ${homeTopBar()}
  <div class="page">
    <div style="display:flex;align-items:center;gap:10px;margin-bottom:10px">
      <button class="pill" data-action="open-workbench">← workbench</button>
      <span class="section-label">phase registry</span>
      <span class="spacer"></span>
      <span class="chip ok">${D.binary.total_ms} ms total</span>
    </div>
    <div class="panel" style="margin-bottom:14px">
      <p style="margin:0;color:var(--text-dim);font-size:11.5px;line-height:1.55">
        Kuna runs ordered phases, with P0 as an orthogonal knowledge plane read on every
        re-entry. This port implements P1–P9 in Kotlin; P3–P6 run as a single pass rather
        than the fixed-point band, and that difference is stated instead of hidden.</p>
    </div>
    ${rows}
  </div>`;
}

/* --- options -------------------------------------------------------------------------- */

function renderOptions() {
  const tiers = [
    ["transform", "Toggleable transforms"],
    ["analysis", "Analysis & loader passes"],
    ["rendering", "Core rendering defaults"],
  ];
  const body = tiers
    .map(([tier, label]) => {
      const rows = D.options.filter((o) => o.tier === tier);
      return `<div class="section-label" style="margin:16px 0 4px">${label}</div>
        ${rows
          .map((o) => {
            const value = state.options[o.name];
            return `<div class="opt-row">
              <div class="head">
                <div style="flex:1">
                  <div>${o.title}</div>
                  <div class="nm">${o.name}</div>
                </div>
                ${o.implemented ? "" : '<span class="chip warn">declared</span>'}
                <div class="seg${o.implemented ? "" : " disabled"}">
                  ${o.values
                    .map(
                      (v) =>
                        `<button data-option="${o.name}" data-value="${v}" class="${
                          v === value ? "on" : ""
                        }">${v}</button>`
                    )
                    .join("")}
                </div>
              </div>
              <div class="desc">${o.description}</div>
            </div>`;
          })
          .join("")}`;
    })
    .join("");

  return `
  ${homeTopBar()}
  <div class="page">
    <div style="display:flex;align-items:center;gap:10px;margin-bottom:10px">
      <button class="pill" data-action="open-workbench">← workbench</button>
      <span class="section-label">option catalog</span>
      <span class="spacer"></span>
      <button class="pill" data-action="reset-options">reset</button>
    </div>
    <div class="panel" style="margin-bottom:6px">
      <p style="margin:0;color:var(--text-dim);font-size:11.5px;line-height:1.55">
        Changing an option re-runs the pipeline, like
        <span style="font-family:var(--mono)">kuna decompile --option &lt;name&gt; &lt;value&gt;</span>.
        In this preview, <span style="font-family:var(--mono)">loopexitcond</span> and
        <span style="font-family:var(--mono)">postinc</span> visibly change the rendered C.</p>
    </div>
    ${body}
  </div>`;
}

/* --- overlays ------------------------------------------------------------------------- */

function renderOverlay() {
  const o = state.overlay;
  if (!o) return "";
  if (o.kind === "rename") {
    const name = o.name;
    const fn = currentFn();
    const kind = isFunctionName(name)
      ? "function"
      : name.startsWith("dat_") || name.startsWith("g_")
      ? "global"
      : "variable";
    return `<div class="overlay" data-close="1"><div class="modal">
      <h2>rename ${kind}</h2>
      <div class="sub">${esc(name)}${kind === "variable" ? " · " + esc(fn.name) : ""}</div>
      <input type="text" id="rename-input" value="${esc(displayName(name))}" />
      <div style="margin-top:8px;color:var(--text-faint);font-size:10.5px;line-height:1.5">
        P0 assertion: the new name is stored in the knowledge plane and survives re-analysis
        of this function.</div>
      <div class="actions">
        <button class="pill" data-action="close-overlay">cancel</button>
        <button class="pill accent" data-action="apply-rename" data-name="${esc(name)}">rename</button>
      </div>
    </div></div>`;
  }
  if (o.kind === "symbols") {
    const symbols = [];
    for (const fn of D.functions) {
      symbols.push({ name: fn.name, addr: fn.addr, kind: "func", src: "symtab" });
    }
    symbols.push({ name: "g_attempts", addr: 0x403000, kind: "obj", src: "symtab" });
    symbols.push({ name: "g_banner", addr: 0x403008, kind: "obj", src: "symtab" });
    symbols.push({ name: "entry", addr: D.binary.entry, kind: "func", src: "entry" });
    return `<div class="overlay" data-close="1"><div class="modal">
      <h2>symbols</h2>
      <div class="sub">${symbols.length} shown · tap to navigate or dump</div>
      <div class="rowlist">${symbols
        .map(
          (s) => `<div class="sym-row" data-symbol="${esc(s.name)}" data-addr="${s.addr}">
            <div class="nm">${esc(displayName(s.name))}</div>
            <span class="chip">${s.kind}</span><span class="chip">${s.src}</span>
            <span style="font-family:var(--mono);font-size:9.5px;color:var(--text-faint)">${hex(
              s.addr
            )}</span>
          </div>`
        )
        .join("")}</div>
      <div class="actions"><button class="pill" data-action="close-overlay">close</button></div>
    </div></div>`;
  }
  if (o.kind === "data") {
    const addr = o.addr;
    let text = "";
    for (const region of D.memory) {
      const bytes = region.hex.match(/../g) || [];
      const start = region.addr;
      if (addr >= start && addr < start + bytes.length) {
        const offset = addr - start;
        let i = offset;
        const rows = [];
        while (i < bytes.length && rows.length < 12) {
          const lineAddr = start + i;
          const chunk = bytes.slice(i, i + 16);
          let hexPart = chunk.join(" ");
          hexPart = hexPart.padEnd(47, " ");
          const ascii = chunk
            .map((h) => {
              const c = parseInt(h, 16);
              return c >= 0x20 && c < 0x7f ? String.fromCharCode(c) : ".";
            })
            .join("");
          rows.push(
            `${lineAddr.toString(16).padStart(8, "0")}  ${hexPart} |${ascii}|`
          );
          i += 16;
        }
        text = rows.join("\n");
        break;
      }
    }
    return `<div class="overlay" data-close="1"><div class="modal">
      <h2>data ${hex(addr)}</h2>
      <div class="sub">recorded image bytes · ${o.label || "global"}</div>
      <pre>${esc(text || "address is not inside a recorded data section")}</pre>
      <div class="actions"><button class="pill" data-action="close-overlay">close</button></div>
    </div></div>`;
  }
  return "";
}

/* --- analysis animation --------------------------------------------------------------- */

function runAnalysis(label, recorded) {
  const el = document.createElement("div");
  el.className = "progress-overlay";
  el.innerHTML = `<div class="progress-card">
    <h2>analysing ${esc(label)}</h2>
    <div class="progress-bar"><i></i></div>
    <div class="progress-log" id="plog"></div>
    <div style="margin-top:14px;font-size:10.5px;color:var(--text-faint);line-height:1.5">
      ${
        recorded
          ? "This preview replays a recorded analysis of the bundled sample.elf; the native app runs the whole pipeline on device."
          : "Preview build: the pipeline is replayed from the recorded sample; the name reflects your file."
      }
    </div>
  </div>`;
  document.body.appendChild(el);
  const bar = el.querySelector(".progress-bar i");
  const log = el.querySelector("#plog");
  const phases = D.phases.filter((p) => p.ms >= 0);
  let i = 0;
  const step = () => {
    if (i >= phases.length) {
      setTimeout(() => {
        el.remove();
        state.view = "workbench";
        state.fileLabel = label;
        state.recorded = recorded;
        render();
      }, 260);
      return;
    }
    const p = phases[i];
    bar.style.width = `${Math.round(((i + 1) / phases.length) * 100)}%`;
    if (i > 0) log.children[i - 1].className = "done";
    const row = document.createElement("div");
    row.className = "active";
    row.textContent = `${p.code} · ${p.title.toLowerCase()} — ${p.detail}`;
    log.appendChild(row);
    if (log.children.length > 5) log.removeChild(log.firstChild);
    i++;
    setTimeout(step, 190 + Math.min(p.ms, 8) * 22);
  };
  step();
}

/* --- render + events ------------------------------------------------------------------ */

function render() {
  if (state.view === "home") app.innerHTML = renderHome() + renderOverlay();
  else if (state.view === "phases") app.innerHTML = renderPhases() + renderOverlay();
  else if (state.view === "options") app.innerHTML = renderOptions() + renderOverlay();
  else app.innerHTML = renderWorkbench() + renderOverlay();
}

function closest(el, selector) {
  while (el && el !== document) {
    if (el.matches && el.matches(selector)) return el;
    el = el.parentElement;
  }
  return null;
}

document.addEventListener("click", (event) => {
  const target = event.target;

  const actionEl = closest(target, "[data-action]");
  if (actionEl) {
    const action = actionEl.dataset.action;
    if (action === "pick-file") {
      document.getElementById("file-input")?.click();
      return;
    }
    if (action === "run-sample") {
      runAnalysis("sample.elf", true);
      return;
    }
    if (action === "open-workbench") {
      state.view = "workbench";
      render();
      return;
    }
    if (action === "open-phases") {
      state.view = "phases";
      render();
      return;
    }
    if (action === "open-options") {
      state.view = "options";
      render();
      return;
    }
    if (action === "home") {
      state.view = "home";
      render();
      return;
    }
    if (action === "toggle-rail") {
      state.rail = !state.rail;
      render();
      return;
    }
    if (action === "toggle-split") {
      state.split = !state.split;
      render();
      return;
    }
    if (action === "symbols") {
      state.overlay = { kind: "symbols" };
      render();
      return;
    }
    if (action === "close-overlay") {
      state.overlay = null;
      render();
      return;
    }
    if (action === "apply-rename") {
      const name = actionEl.dataset.name;
      const input = document.getElementById("rename-input");
      const value = (input?.value || "").trim();
      if (value && value !== name) state.renames[name] = value;
      state.overlay = null;
      render();
      return;
    }
    if (action === "reset-options") {
      state.options = { ...OPTION_DEFAULTS };
      render();
      return;
    }
  }

  const tab = closest(target, "[data-tab]");
  if (tab) {
    state.tab = tab.dataset.tab;
    render();
    return;
  }

  const option = closest(target, "[data-option]");
  if (option) {
    state.options[option.dataset.option] = option.dataset.value;
    render();
    return;
  }

  const phase = closest(target, "[data-phase]");
  if (phase) {
    state.phaseOpen = state.phaseOpen === phase.dataset.phase ? null : phase.dataset.phase;
    render();
    return;
  }

  const fnItem = closest(target, "[data-fn]");
  if (fnItem) {
    state.fn = Number(fnItem.dataset.fn);
    state.line = 0;
    state.tab = "source";
    render();
    return;
  }

  const symbol = closest(target, "[data-symbol]");
  if (symbol) {
    const name = symbol.dataset.symbol;
    const fnIndex = D.functions.findIndex((f) => f.name === name);
    if (fnIndex >= 0) {
      state.fn = fnIndex;
      state.view = "workbench";
      state.overlay = null;
      state.line = 0;
      render();
    } else {
      state.overlay = { kind: "data", addr: Number(symbol.dataset.addr), label: name };
      render();
    }
    return;
  }

  const token = closest(target, "[data-token]");
  if (token) {
    const name = token.dataset.token;
    if (token.dataset.kind === "fn") {
      const fnIndex = D.functions.findIndex(
        (f) => f.name === name || state.renames[f.name] === name
      );
      if (fnIndex >= 0) {
        state.fn = fnIndex;
        state.line = 0;
        render();
        return;
      }
    }
    if (name.startsWith("dat_")) {
      state.overlay = {
        kind: "data",
        addr: parseInt(name.slice(4), 16),
        label: name,
      };
      render();
      return;
    }
  }

  const line = closest(target, ".cline");
  if (line) {
    state.line = Number(line.dataset.line);
    render();
    return;
  }

  if (target.dataset && target.dataset.close === "1" && target.classList.contains("overlay")) {
    state.overlay = null;
    render();
  }
});

document.addEventListener("dblclick", (event) => {
  const token = closest(event.target, "[data-token]");
  if (token) {
    state.overlay = { kind: "rename", name: token.dataset.token };
    render();
    const input = document.getElementById("rename-input");
    if (input) {
      input.focus();
      input.select();
    }
    event.preventDefault();
  }
});

document.addEventListener("keydown", (event) => {
  if (state.overlay?.kind === "rename" && event.key === "Enter") {
    const btn = document.querySelector('[data-action="apply-rename"]');
    if (btn) btn.click();
  }
  if (event.key === "Escape" && state.overlay) {
    state.overlay = null;
    render();
  }
});

document.addEventListener("input", (event) => {
  if (event.target.id === "fn-filter") {
    state.query = event.target.value;
    const list = document.querySelector(".rail .list");
    if (!list) return;
    const query = state.query.toLowerCase();
    list.querySelectorAll(".fn-item").forEach((el) => {
      const index = Number(el.dataset.fn);
      const fn = D.functions[index];
      const match =
        !query || fn.name.toLowerCase().includes(query) || hex(fn.addr).includes(query);
      el.style.display = match ? "" : "none";
    });
  }
});

/* hover a line to preview its assembly, and drop a file to start an analysis */
document.addEventListener("mousemove", (event) => {
  const line = closest(event.target, ".cline");
  const old = document.getElementById("hover-tip");
  if (!line || !state.split) {
    if (old) old.remove();
    return;
  }
  const addr = Number(line.dataset.addr);
  const fn = currentFn();
  const block = fn.blocks.find((b) => addr >= b.start && addr <= b.end);
  const insn = fn.asm.find((i) => i.addr === addr);
  if (!insn) {
    if (old) old.remove();
    return;
  }
  let tip = old;
  if (!tip) {
    tip = document.createElement("div");
    tip.id = "hover-tip";
    tip.className = "tooltip";
    document.body.appendChild(tip);
  }
  tip.innerHTML = `<span class="k">${insn.addr.toString(16)}</span> &nbsp;<span class="m">${esc(
    insn.text
  )}</span>`;
  tip.style.left = Math.min(event.clientX + 14, window.innerWidth - 420) + "px";
  tip.style.top = event.clientY + 16 + "px";
  const lines = document.querySelectorAll(".cline");
  lines.forEach((el, index) => el.classList.toggle("sel", index === state.line));
});

document.addEventListener("dragenter", (event) => {
  const dz = document.getElementById("dropzone");
  if (dz) dz.classList.add("hot");
});
document.addEventListener("dragover", (event) => {
  if (event.target.closest && event.target.closest("#dropzone")) event.preventDefault();
});
document.addEventListener("dragleave", () => {
  const dz = document.getElementById("dropzone");
  if (dz) dz.classList.remove("hot");
});
document.addEventListener("drop", (event) => {
  const dz = document.getElementById("dropzone");
  if (!dz || !dz.contains(event.target)) return;
  event.preventDefault();
  dz.classList.remove("hot");
  const file = event.dataTransfer?.files?.[0];
  if (file) runAnalysis(file.name, false);
});

document.addEventListener("change", (event) => {
  if (event.target.id === "file-input") {
    const file = event.target.files?.[0];
    if (file) runAnalysis(file.name, false);
  }
});

render();
