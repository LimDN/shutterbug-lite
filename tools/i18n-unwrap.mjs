/**
 * Removes the t(...) wrappers that the first pass put around strings with no Chinese in them.
 * Usage: node tools/i18n-unwrap.mjs <file> [file...]
 */
import { readFileSync, writeFileSync } from "node:fs";

const CJK = /[\u3000-\u303f\u3400-\u9fff\uf900-\ufaff\uff00-\uffef]/;
const WRAPPED = /\bt\("(?:[^"\\]|\\.)*"\)/g;

for (const file of process.argv.slice(2)) {
  const before = readFileSync(file, "utf8");
  let undone = 0;
  const after = before.replace(WRAPPED, (match) => {
    const literal = match.slice(2, -1);
    if (CJK.test(literal)) {
      return match;
    }
    undone++;
    return literal;
  });
  if (after !== before) {
    writeFileSync(file, after);
  }
  console.log(`${file}: ${undone} unwrapped`);
}
