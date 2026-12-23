/**
 * Serves a directory over plain HTTP so a vanilla client can download the generated resource pack.
 * Usage: node tools/serve-pack.mjs <dir> [port]   -   bound to 127.0.0.1 only.
 */
import { createReadStream } from "node:fs";
import { stat } from "node:fs/promises";
import http from "node:http";
import path from "node:path";

const [dir, portArg] = process.argv.slice(2);
if (!dir) {
  console.error("usage: node tools/serve-pack.mjs <dir> [port]");
  process.exit(2);
}
const root = path.resolve(dir);
const port = Number(portArg || 8765);

const server = http.createServer(async (req, res) => {
  const name = decodeURIComponent(req.url.split("?")[0]).replace(/^\/+/, "");
  const file = path.resolve(root, name);
  const info = await stat(file).catch(() => null);
  if (path.dirname(file) !== root || info === null || !info.isFile()) {
    res.writeHead(404, { "content-type": "text/plain" }).end("not found\n");
    return;
  }
  res.writeHead(200, {
    "content-type": "application/zip",
    "content-length": String(info.size),
    "cache-control": "no-store",
  });
  createReadStream(file).pipe(res);
});

server.listen(port, "127.0.0.1", () => {
  console.log(`serving ${root} on http://127.0.0.1:${port}/`);
});
