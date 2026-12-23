/**
 * Wraps single Chinese string literals in t(...) so the wording layer can translate them.
 * Only touches literals that stand alone as an argument (no concatenation), which is what the
 * hand-written %s cases are left for.
 *
 * Usage: node tools/i18n-wrap.mjs <file> [file...]
 */
import { readFileSync, writeFileSync } from "node:fs";

const CJK = /[\u3000-\u303f\u3400-\u9fff\uf900-\ufaff\uff00-\uffef]/;
const PATTERNS = [
  // say(sender, NamedTextColor.RED, "中文")
  /(\bsay\([A-Za-z]+, NamedTextColor\.[A-Z_]+, )("(?:[^"\\]|\\.)*")(\))/g,
  /(\btell\([A-Za-z]+, NamedTextColor\.[A-Z_]+, )("(?:[^"\\]|\\.)*")(\))/g,
  // Component.text("中文", NamedTextColor.X)
  /(\bComponent\.text\()("(?:[^"\\]|\\.)*")(, NamedTextColor\.[A-Z_]+\))/g,
  // return "中文";
  /(\breturn )("(?:[^"\\]|\\.)*")(;)/g,
];

for (const file of process.argv.slice(2)) {
  const before = readFileSync(file, "utf8");
  let after = before;
  let hits = 0;
  for (const pattern of PATTERNS) {
    after = after.replace(pattern, (match, head, literal, tail) => {
      if (!CJK.test(literal) || literal.startsWith("t(")) {
        return match;
      }
      hits++;
      return `${head}t(${literal})${typeof tail === "string" ? tail : ""}`;
    });
  }
  if (after !== before) {
    writeFileSync(file, after);
  }
  console.log(`${file}: ${hits} phrases`);
}
