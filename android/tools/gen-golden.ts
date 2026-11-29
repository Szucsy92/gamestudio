/**
 * A natív port ellenőrző adatai: a TS motor kimenete a src/kotlin mintafájlokon. A Kotlin teszt (StudioGoldenTest)
 * ugyanezeket számolja ki, és összeveti. Újragenerálás, ha a TS motor viselkedése szándékosan változik:
 *   tsx --tsconfig tsconfig.json android/tools/gen-golden.ts
 */
import { createHash } from "node:crypto";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { buildModel, type Group } from "../../src/studio/catalog";
import { formatLiteral, patchSource } from "../../src/studio/scan";
import { buildTree, type BuildOptions } from "../../src/tree/mesh";
import { fileDefaults, referencePreset, SPECIES, type TreeParams } from "../../src/tree/params";
import { reduceTree } from "../../src/tree/lod";
import { upgradeTreeKotlin } from "../../src/tree/kotlin";
import { treeBaseFrom } from "../../src/studio/catalog";

const FIXTURES: [string, string][] = [
  ["app/src/main/java/x/gl/GameRenderer.kt", "GameRenderer.kt"],
  ["app/src/main/java/x/sim/Simulation.kt", "Simulation.kt"],
  ["app/src/main/java/x/gl/Quality.kt", "Quality.kt"],
  ["app/src/main/java/x/gl/Shaders.kt", "Shaders.kt"],
  ["app/src/main/java/x/gl/Meshes.kt", "Meshes_Reference_Tree.kt"],
];
const texts = new Map(FIXTURES.map(([p, f]) => [p, readFileSync(new URL(`../../src/kotlin/${f}`, import.meta.url), "utf8")]));
const model = buildModel(texts);
const out = new URL("../app/src/test/resources/golden/", import.meta.url);
mkdirSync(out, { recursive: true });
const n = (v: number) => String(v);
const o = (v: string | undefined) => v ?? "-";

// 1. literálok
const scan: string[] = [];
for (const l of model.lits.values()) {
  scan.push([l.id, l.start, l.end, l.raw, n(l.value), l.kind, l.suffix || "-", l.leadingDot, l.upperHex, l.glsl, l.section, o(l.decl), o(l.declBase), l.inFunction, l.line, l.stmtLine].join("\t"));
}
writeFileSync(new URL("scan.tsv", out), scan.join("\n") + "\n");

// 2. katalógus
const cat: string[] = [];
const walk = (gs: Group[], depth: number, withRows: boolean) => {
  for (const g of gs) {
    cat.push(["G", depth, g.id, g.label, g.rows.length].join("\t"));
    // a Kód elem sorai a literálokból következnek (a scan.tsv már ellenőrzi őket): csak a csoportok számítanak
    if (withRows) for (const r of g.rows) cat.push(["R", r.key, r.label, o(r.hint), o(r.unit), r.kind, r.ids.join(","), n(r.range.min), n(r.range.max), n(r.range.step), r.range.int, r.code].join("\t"));
    if (g.sub) walk(g.sub, depth + 1, withRows);
  }
};
for (const e of model.elements) {
  cat.push(["E", e.id, e.label, e.short, e.scene, o(e.section), o(e.file)].join("\t"));
  walk(e.groups, 0, e.id !== "code");
}
for (const [k, ids] of model.curated) cat.push(["C", k, ids.join(",")].join("\t"));
writeFileSync(new URL("model.tsv", out), cat.join("\n") + "\n");

// 3. kiírás és átírás: minden 7. literál új értéket kap
const edits = new Map<string, number>();
let i = 0;
for (const l of model.lits.values()) if (i++ % 7 === 0) edits.set(l.id, l.kind === "bool" ? (l.value >= 0.5 ? 0 : 1) : l.kind === "hex" ? 0x123456 + (i % 200) : l.value * 1.37 + 0.123);
const ed: string[] = [];
for (const [id, v] of edits) ed.push(["F", id, n(v), formatLiteral(model.lits.get(id)!, v)].join("\t"));
for (const [path, src] of texts) {
  const lits = [...model.files.get(path)!.byStart.values()];
  const patched = patchSource(src, lits, edits);
  ed.push(["P", path, createHash("sha256").update(patched, "utf8").digest("hex"), patched.length].join("\t"));
}
writeFileSync(new URL("edits.tsv", out), ed.join("\n") + "\n");
console.log("literálok:", scan.length, "· katalógus-sorok:", cat.length, "· szerkesztések:", edits.size);

// 4. fa-háló: darabszámok és összegek több fajon, alakon és beállításon
const sum = (a: ArrayLike<number>) => { let t = 0; for (let i = 0; i < a.length; i++) t += a[i]!; return t; };
const sumAbs = (a: ArrayLike<number>) => { let t = 0; for (let i = 0; i < a.length; i++) t += Math.abs(a[i]!); return t; };
const tree: string[] = [];
const emit = (label: string, p: TreeParams, sp: number, shape: number, o: BuildOptions) => {
  const m = buildTree(p, sp, shape, o);
  tree.push([label, m.vertexCount, m.triangleCount, m.ringSides, m.rows, n(m.topY), n(sum(m.pos)), n(sumAbs(m.nor)), n(sum(m.uv)), n(sum(m.idx))].join("\t"));
};
for (const sp of [0, 1, 2, 3]) {
  for (const shape of [0, 5, 15]) {
    emit(`default sp${sp} shape${shape}`, fileDefaults(sp), sp, shape, {});
    emit(`soil sp${sp} shape${shape}`, fileDefaults(sp), sp, shape, { soilBottom: true });
  }
  emit(`reduced sp${sp}`, { ...fileDefaults(sp), radialMult: 2, radialMin: 8, flareRows: 6, limbRings: 1 }, sp, 0, {});
  emit(`forks sp${sp}`, { ...fileDefaults(sp), forkCount: 2, bottomCap: 1 }, sp, 3, {});
  emit(`preset sp${sp}`, referencePreset(sp), sp, 2, { soilBottom: true });
}
emit("nolife sp0", fileDefaults(0), 0, 0, { lifelike: false });
emit("shadow sp1", fileDefaults(1), 1, 0, { shadow: true });
writeFileSync(new URL("tree.tsv", out), tree.join("\n") + "\n");

// 5. háromszög-optimalizáló
const lod: string[] = [];
const allKeys = new Set(Object.keys(fileDefaults(0))) as Set<any>;
for (const s of SPECIES) {
  const o = fileDefaults(s.id);
  const r = reduceTree(o, o, s.id, { target: 0.5, allowed: allKeys, soilBottom: true });
  lod.push([s.id, r.knobs.radialMult, r.knobs.radialMin, r.knobs.flareRows, r.knobs.limbRings, n(r.triangles), n(r.baseline), n(r.meanCm), n(r.worstCm), n(r.limbCm), r.short].join("\t"));
}
writeFileSync(new URL("lod.tsv", out), lod.join("\n") + "\n");

// 6. régi Meshes.kt frissítése: kis minta a három felismert helyről
const oldKt = [
  "object Geo {",
  "    private val TREE_RADIAL = intArrayOf(3, 3, 3, 3)                                 // Körbeosztás",
  "    private val TREE_FLARE_TOP = doubleArrayOf(5.0, 5.0, 5.0, 5.0)                   // Sűrű gyűrűk magassága",
  "    fun treeBody(sp: Int) {",
  "        val n = if (shadow) 2 * ridges else if (lifelike) maxOf(12, TREE_RADIAL[sp] * ridges) else maxOf(12, 2 * ridges)",
  "        if (!shadow) {",
  "            for (y in doubleArrayOf(.5, .8, 1.1, 1.25, 1.45, 1.7, 2.05, 2.45, 2.95, 3.55, 4.2, 5.0)) {",
  "                val v = .5 + (y - .5) * (flareTop - .5) / 4.5",
  "            }",
  "        }",
  "    }",
  "}",
  "",
].join("\n");
writeFileSync(new URL("upgrade-in.txt", out), oldKt);
writeFileSync(new URL("upgrade-out.txt", out), upgradeTreeKotlin(oldKt) ?? "<null>");
console.log("fa:", tree.length, "eset · lod:", lod.length, "faj");
