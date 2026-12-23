/**
 * Drops the wording helper into a class that holds the plugin, just above its closing brace.
 * Usage: node tools/i18n-helper.mjs <file> [file...]
 */
import { readFileSync, writeFileSync } from "node:fs";

const HELPER = `
    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }
`;

for (const file of process.argv.slice(2)) {
  const source = readFileSync(file, "utf8");
  if (source.includes("private String t(String phrase)")) {
    console.log(`${file}: already has the helper`);
    continue;
  }
  const at = source.lastIndexOf("}");
  writeFileSync(file, source.slice(0, at) + HELPER + "}\n");
  console.log(`${file}: helper added`);
}
