/**
 * A TS motor adattábláiból (kurált sorok, magyar címkék, a fa-szakasz jelölői) Kotlin forrást állít elő:
 *   tsx --tsconfig tsconfig.json android/tools/gen-studio-data.ts
 * Futtasd újra, ha a src/studio/curated.ts vagy a catalog.ts címketáblái változnak.
 */
import { writeFileSync } from "node:fs";
import { COMMON_WORDS, LABELS } from "../../src/studio/catalog";
import { CURATED } from "../../src/studio/curated";
import { SECTION_END, SECTION_START } from "../../src/tree/kotlin";
import { fileDefaults, GROUPS, PARAM_KEYS, PARAM_SPECS, referencePreset, SPECIES } from "../../src/tree/params";

const s = (v: string) => '"' + v.replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\$/g, "\\$").replace(/\n/g, "\\n") + '"';
const num = (v: number | undefined) => (v === undefined ? "null" : Number.isInteger(v) ? `${v}.0` : String(v));
const opt = (v: string | undefined) => (v === undefined ? "null" : s(v));

const lines: string[] = [];
lines.push("// GENERÁLT FÁJL – ne szerkeszd kézzel. Forrás: android/tools/gen-studio-data.ts (src/studio/curated.ts, catalog.ts).");
lines.push("package hu.gamestudio.app.studio");
lines.push("");
lines.push(`const val SECTION_START = ${s(SECTION_START)}`);
lines.push(`const val SECTION_END = ${s(SECTION_END)}`);
lines.push("");
lines.push("/** A fa-szerkesztő tömbjeinek Kotlin-nevei (TREE_*): ezek jelzik, hogy a repó fa-szakasza hangolható. */");
lines.push(`val TREE_ARRAYS: Set<String> = setOf(${PARAM_SPECS.map((p) => s(p.kt)).join(", ")})`);
lines.push("");
lines.push("val CURATED: List<CuratedDef> = listOf(");
for (const c of CURATED) {
  const src =
    "decl" in c.src
      ? `CuratedSrc.Decl(${s(c.src.file)}, ${s(c.src.decl)})`
      : `CuratedSrc.Pattern(${s(c.src.file)}, ${s(c.src.find)}, listOf(${c.src.pick.join(", ")}), ${opt(c.src.after)}, ${c.src.nth ?? "null"}, ${c.src.all ? "true" : "false"})`;
  lines.push(`    CuratedDef(${s(c.key)}, ${s(c.element)}, ${s(c.group)}, ${s(c.label)}, ${opt(c.hint)}, ${opt(c.unit)}, ${s(c.kind ?? "num")}, ${num(c.min)}, ${num(c.max)}, ${num(c.step)}, ${src}),`);
}
lines.push(")");
lines.push("");
lines.push("/** A játék névvel ellátott értékeinek magyar neve (és mértékegysége). */");
lines.push("val LABELS: Map<String, Pair<String, String?>> = mapOf(");
for (const [k, v] of Object.entries(LABELS)) lines.push(`    ${s(k)} to Pair(${s(v[0])}, ${opt(v[1])}),`);
lines.push(")");
lines.push("");
lines.push("val COMMON_WORDS: Map<String, String> = mapOf(");
for (const [k, v] of Object.entries(COMMON_WORDS)) lines.push(`    ${s(k)} to ${s(v)},`);
lines.push(")");
lines.push("");
writeFileSync(new URL("../app/src/main/java/hu/gamestudio/app/studio/StudioData.kt", import.meta.url), lines.join("\n"));
console.log("kész:", CURATED.length, "kurált sor,", Object.keys(LABELS).length, "címke,", Object.keys(COMMON_WORDS).length, "szó");

// ---- fa-paraméterek (src/tree/params.ts)
const t: string[] = [];
t.push("// GENERÁLT FÁJL – ne szerkeszd kézzel. Forrás: android/tools/gen-studio-data.ts (src/tree/params.ts).");
t.push("package hu.gamestudio.app.studio");
t.push("");
t.push("/** A fa minden hangolható értéke; a sorrend a TS PARAM_KEYS sorrendje. */");
t.push(`enum class PK { ${PARAM_KEYS.join(", ")} }`);
t.push("");
PARAM_KEYS.forEach((k, i) => t.push(`val TreeParams.${k}: Double get() = v[${i}]`));
t.push("");
t.push("val PARAM_SPECS: List<ParamSpec> = listOf(");
for (const p of PARAM_SPECS) {
  t.push(`    ParamSpec(PK.${p.key}, ${s(p.kt)}, ${s(p.label)}, ${opt(p.hint)}, ${s(p.group)}, ${num(p.min)}, ${num(p.max)}, ${num(p.step)}, ${p.int ? "true" : "false"}, ${p.toggle ? "true" : "false"}, ${opt(p.unit)}, doubleArrayOf(${p.def.map((d) => num(d)).join(", ")})),`);
}
t.push(")");
t.push("");
t.push("val PARAM_GROUPS: List<Pair<String, String>> = listOf(");
for (const g of GROUPS) t.push(`    ${s(g.id)} to ${s(g.label)},`);
t.push(")");
t.push("");
t.push("data class SpeciesDef(val id: Int, val label: String, val kt: String)");
t.push("val SPECIES: List<SpeciesDef> = listOf(");
for (const sp of SPECIES) t.push(`    SpeciesDef(${sp.id}, ${s(sp.label)}, ${s(sp.kt)}),`);
t.push(")");
t.push("");
const overrides = new Map<string, number>();
for (const sp of [0, 1, 2, 3]) {
  const a = referencePreset(sp), b = fileDefaults(sp);
  for (const k of PARAM_KEYS) if (a[k] !== b[k]) overrides.set(k, a[k]);
}
t.push("/** Az „ősi fa” kiinduló értékei a referencia-erdőképhez (src/tree/params.ts referencePreset). */");
t.push("val REFERENCE_PRESET: Map<PK, Double> = mapOf(");
for (const [k, v] of overrides) t.push(`    PK.${k} to ${num(v)},`);
t.push(")");
t.push("");
writeFileSync(new URL("../app/src/main/java/hu/gamestudio/app/studio/TreeData.kt", import.meta.url), t.join("\n"));
console.log("fa-adatok:", PARAM_SPECS.length, "paraméter,", overrides.size, "referencia-érték");
