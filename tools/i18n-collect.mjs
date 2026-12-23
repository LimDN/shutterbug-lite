/**
 * Collects every t("...") phrase in the sources and prints them as a lang/<code>.yml skeleton, so the
 * table and the code cannot drift apart.
 *
 * Usage: node tools/i18n-collect.mjs [out.yml]
 */
import { readFileSync, readdirSync, statSync, writeFileSync } from "node:fs";
import path from "node:path";

const CALL = /\bt\("(?:[^"\\]|\\.)*"/g;

function walk(dir, out) {
  for (const entry of readdirSync(dir)) {
    const full = path.join(dir, entry);
    if (statSync(full).isDirectory()) {
      walk(full, out);
    } else if (full.endsWith(".java")) {
      out.push(full);
    }
  }
  return out;
}

const phrases = new Set();
for (const file of walk(path.resolve("src/main/java"), [])) {
  for (const match of readFileSync(file, "utf8").match(CALL) ?? []) {
    phrases.add(match.slice(3, -1));
  }
}

const sorted = [...phrases].sort((a, b) => a.localeCompare(b, "zh"));
const body = sorted.map((phrase) => `"${phrase.replace(/"/g, '\\"')}": "${phrase}"`).join("\n");
const out = process.argv[2];
if (out) {
  writeFileSync(out, body + "\n");
  console.log(`${sorted.length} phrases -> ${out}`);
} else {
  console.log(body);
  console.error(`${sorted.length} phrases`);
}
