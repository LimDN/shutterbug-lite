import fs from "node:fs";
import path from "node:path";

/**
 * Renames the product: item display name becomes the Chinese product name, plugin becomes Shutterbug and the
 * command head becomes /photo. Identifier-shaped text is deliberately left alone - the Java package, the class
 * names, and the "polaroid" photo-frame style value, which is stored data, not branding.
 */
const RULES = [
  [/assets\/polaroid/g, "assets/shutterbug"],
  [/"assets", "polaroid",/g, '"assets", "shutterbug",'],
  [/"data"\), "polaroid"/g, '"data"), "shutterbug"'],
  [/data\/polaroid/g, "data/shutterbug"],
  [/\bpolaroid:/g, "shutterbug:"],
  [/\bpolaroid\.(shoot|share|name|gallery|give|admin)\b/g, "shutterbug.$1"],
  [/polaroid-hd/g, "shutterbug-hd"],
  [/"polaroid-render"/g, '"shutterbug-render"'],
  [/plugins\/Polaroid/g, "plugins/Shutterbug"],
  [/plugins\\\\Polaroid/g, "plugins\\\\Shutterbug"],
  [/Polaroid(?!Film|Config|Plugin|Command|Listener|Test)/g, "Shutterbug"],
  [/\/polaroid\b/g, "/photo"],
];

const SKIP = new Set([".git", "build", ".gradle"]);

function* walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (SKIP.has(entry.name)) {
      continue;
    }
    const at = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      yield* walk(at);
    } else if (/\.(java|yml|md|mcmeta|kts|mjs|bat|json|properties)$/.test(entry.name)) {
      yield at;
    }
  }
}

const root = process.argv[2] || ".";
let touched = 0;
for (const file of walk(root)) {
  const before = fs.readFileSync(file, "utf8");
  let after = before;
  for (const [pattern, replacement] of RULES) {
    after = after.replace(pattern, replacement);
  }
  if (after !== before) {
    fs.writeFileSync(file, after);
    touched++;
    console.log("patched " + path.relative(root, file));
  }
}
console.log("files changed: " + touched);
