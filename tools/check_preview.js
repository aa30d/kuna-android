#!/usr/bin/env node
/*
 * Smoke test for preview/ — renders every view and checks the option transforms.
 *
 *   node tools/check_preview.js
 *
 * It runs app.js against a minimal fake DOM (the preview only needs innerHTML, a few
 * element stubs and event registration), so layout is not checked, but every render path,
 * the tokenizer, the rename overlay, the data hex dump and the option effects are.
 */

const fs = require("fs");
const path = require("path");
const vm = require("vm");

const dir = path.resolve(__dirname, "..", "preview");
let failures = 0;

function element() {
  return {
    innerHTML: "",
    className: "",
    id: "",
    dataset: {},
    style: {},
    children: [],
    textContent: "",
    classList: { add() {}, remove() {}, toggle() {}, contains: () => false },
    appendChild(child) {
      this.children.push(child);
      return child;
    },
    removeChild(child) {
      this.children.shift();
      return child;
    },
    remove() {},
    querySelector: () => null,
    querySelectorAll: () => [],
    addEventListener() {},
    contains: () => false,
    matches: () => false,
    closest: () => null,
    focus() {},
    select() {},
    click() {},
  };
}

const appRoot = element();
const context = {
  window: { KUNA_DATA: null, innerWidth: 1280, addEventListener() {} },
  document: {
    getElementById: (id) => (id === "app" ? appRoot : element()),
    createElement: () => element(),
    addEventListener() {},
    querySelector: () => null,
    querySelectorAll: () => [],
    body: element(),
  },
  setTimeout: (fn) => fn(),
  console,
};
context.globalThis = context;
vm.createContext(context);
for (const file of ["data.js", "app.js"]) {
  vm.runInContext(fs.readFileSync(path.join(dir, file), "utf8"), context);
}

const state = vm.runInContext("state", context);

function expect(label, condition, detail) {
  if (condition) {
    console.log(`ok   ${label}`);
  } else {
    console.log(`FAIL ${label}${detail ? " — " + detail : ""}`);
    failures++;
  }
}

function expectIn(label, html, needles) {
  const missing = needles.filter((needle) => !html.includes(needle));
  expect(label, missing.length === 0, missing.length ? `missing ${JSON.stringify(missing)}` : "");
}

const home = appRoot.innerHTML;
expectIn("home renders", home, ["Drop a program here", "KUNA", "sample.elf", "open workbench"]);
expect("home is not empty", home.length > 2000, `${home.length} bytes`);

expectIn("workbench renders", vm.runInContext("renderWorkbench()", context), [
  'class="rail"',
  "asm-row",
  "cline",
  "statusbar",
  "tabstrip",
]);
expectIn("phases renders", vm.runInContext("renderPhases()", context), ["P0", "P9", "phase-row"]);
expectIn("options renders", vm.runInContext("renderOptions()", context), [
  "loopexitcond",
  "opt-row",
  "declared",
]);

const checkPin = vm.runInContext('D.functions.findIndex((f) => f.name === "check_pin")', context);
state.fn = checkPin;
state.line = 4;

const split = vm.runInContext("renderWorkbench()", context);
expectIn("split view shows both panes", split, ["asm-wrap", "code-wrap"]);

state.split = false;
const single = vm.runInContext("renderWorkbench()", context);
expect("single view hides the asm pane", !single.includes("asm-wrap"));
state.split = true;

state.tab = "asm";
expectIn("asm tab", vm.runInContext("renderWorkbench()", context), ["asm-wrap full", "asm-row"]);
state.tab = "cfg";
expectIn("cfg tab", vm.runInContext("renderWorkbench()", context), ["cfg-block", "block 0"]);
state.tab = "source";

const linesOf = () =>
  vm
    .runInContext("functionCode(D.functions[state.fn])", context)
    .map((line) => line.t)
    .join("\n");

const plain = linesOf();
expect("loop is structured", plain.includes("while (*(char *)(a0 + v2) != 0) {"), plain);
expect("loop body is inside the loop", /while \(.+\) \{\n\s+v1 = v1 \+/.test(plain), plain);
expect("postinc is applied", plain.includes("v2++"), plain);
expect("global keeps its symbol name", plain.includes("g_attempts++"), plain);

state.options.loopexitcond = "off";
const exitCondOff = linesOf();
expect(
  "loopexitcond=off synthesises while (true) { if (!c) break; }",
  exitCondOff.includes("while (true) {") && exitCondOff.includes(") break;"),
  exitCondOff,
);
state.options.loopexitcond = "calltail";

state.options.postinc = "off";
expect("postinc=off keeps the increment explicit", linesOf().includes("v2 = v2 + 1;"), linesOf());
state.options.postinc = "on";

state.overlay = { kind: "rename", name: "check_pin" };
expectIn("rename overlay", vm.runInContext("renderOverlay()", context), [
  "rename function",
  "check_pin",
  "rename-input",
]);
state.overlay = null;
state.renames["check_pin"] = "verify_pin";
expectIn("rename reaches the code pane", vm.runInContext("renderWorkbench()", context), [
  "verify_pin",
]);
delete state.renames["check_pin"];

state.overlay = { kind: "symbols" };
expectIn("symbols overlay", vm.runInContext("renderOverlay()", context), ["g_attempts", "entry"]);
state.overlay = { kind: "data", addr: 0x402000 };
const dump = vm.runInContext("renderOverlay()", context);
expectIn("data overlay dumps real bytes", dump, ["402000", "6b 75 6e 61", "kuna android sam"]);
state.overlay = null;

if (failures > 0) {
  console.log(`\n${failures} check(s) failed`);
  process.exit(1);
}
console.log("\nall preview checks passed");
