/**
 * Drives a headless Paper test server: starts it, waits for "Done", feeds console commands through
 * stdin, and stops it. Usage:
 *   node tools/live-test.mjs <serverDir> <javaExe> <jarName> "command" "command" ...
 */
import { spawn } from "node:child_process";
import { createWriteStream } from "node:fs";
import path from "node:path";

const [serverDir, javaExe, jarName, ...commands] = process.argv.slice(2);
if (!serverDir || !javaExe || !jarName) {
  console.error("usage: node live-test.mjs <serverDir> <javaExe> <jarName> [commands...]");
  process.exit(2);
}

const log = createWriteStream(path.join(serverDir, "console-" + jarName + ".log"), { encoding: "utf8" });
const flags = [
  "-Xms512M",
  "-Xmx1536M",
  "-XX:+UseG1GC",
  "-Dfile.encoding=UTF-8",
  "-Dstdout.encoding=UTF-8",
  "-Dstderr.encoding=UTF-8",
  "-jar",
  jarName,
  "nogui",
];
const child = spawn(javaExe, flags, { cwd: serverDir, stdio: ["pipe", "pipe", "pipe"] });

let buffer = "";
let booted = false;
const started = Date.now();
const bootTimeout = 420_000;
const commandPause = 5_000;

function send(line) {
  console.log(`> ${line}`);
  child.stdin.write(`${line}\n`);
}

function run(index) {
  if (index >= commands.length) {
    send("stop");
    return;
  }
  send(commands[index]);
  setTimeout(() => run(index + 1), commandPause);
}

const pipe = (source) => {
  source.setEncoding("utf8");
  source.on("data", (chunk) => {
    buffer += chunk;
    if (buffer.length > 4_000_000) {
      buffer = buffer.slice(-200_000);
    }
    log.write(chunk);
    for (const line of chunk.split(/\r?\n/)) {
      if (line.trim()) {
        console.log(line.trimEnd());
      }
    }
    if (!booted && /Done \(\d/.test(buffer)) {
      booted = true;
      console.log("--- server ready, sending commands ---");
      run(0);
    }
  });
};
pipe(child.stdout);
pipe(child.stderr);

setInterval(() => {
  if (!booted && Date.now() - started > bootTimeout) {
    console.error("server never finished booting");
    send("stop");
    booted = true;
  }
}, 5_000);

const watchdog = setTimeout(() => {
  console.error("watchdog: killing server after 12 minutes");
  child.kill("SIGKILL");
}, 720_000);
watchdog.unref();

child.on("exit", (code) => {
  clearTimeout(watchdog);
  log.end();
  console.log(`server exited with ${code}`);
  process.exit(code ?? 0);
});
