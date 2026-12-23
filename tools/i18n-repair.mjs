/**
 * Repairs the wrapped say/tell calls: the matcher appended a numeric offset where the closing
 * parenthesis belongs.
 * Usage: node tools/i18n-repair.mjs <file> [file...]
 */
import { readFileSync, writeFileSync } from "node:fs";

const BROKEN = /^(\s*(?:this\.)?(?:say|tell)\([A-Za-z]+, NamedTextColor\.[A-Z_]+, t\("(?:[^"\\]|\\.)*"\))\d+;$/;

for (const file of process.argv.slice(2)) {
  const lines = readFileSync(file, "utf8").split("\n");
  let fixed = 0;
  const out = lines.map((line) => {
    const match = line.match(BROKEN);
    if (match === null) {
      return line;
    }
    fixed++;
    return match[1] + ");";
  });
  writeFileSync(file, out.join("\n"));
  console.log(`${file}: ${fixed} lines repaired`);
}
