/**
 * Runs a Paper server with its console on a pipe, and a small local TCP port that stands in for the
 * console window: connect to it (or use --send) and whatever you write goes to the server's stdin, while
 * the server's output is echoed back and appended to a log. This is how the plugin gets `/stop`,
 * `/polaroid reload` and `op` without anyone having to click into a console window.
 *
 * Usage:
 *   node tools/server-console.mjs <serverDir> <javaExe> <jarName> <controlPort> [--log <file>]
 *   node tools/server-console.mjs --send <controlPort> "command" ["command" ...]
 */
import { spawn } from "node:child_process";
import { createWriteStream } from "node:fs";
import net from "node:net";
import path from "node:path";

const args = process.argv.slice(2);

if (args[0] === "--send") {
  send(args[1], args.slice(2));
} else {
  serve(args);
}

/** Writes the given console commands and prints the reply for a couple of seconds. */
function send(portArg, lines) {
  const socket = net.connect(Number(portArg), "127.0.0.1", () => {
    for (const line of lines) {
      socket.write(`${line}\n`);
    }
  });
  socket.setEncoding("utf8");
  socket.on("data", (chunk) => process.stdout.write(chunk));
  socket.on("error", (ex) => {
    console.error(`send failed: ${ex.message}`);
    process.exit(1);
  });
  // The bridge holds every client open for the life of the console, so the reply window is ours to close.
  setTimeout(() => process.exit(0), 2500);
}

function serve(argv) {
  const [serverDir, javaExe, jarName, portArg] = argv;
  if (!serverDir || !javaExe || !jarName || !portArg) {
    console.error("usage: node tools/server-console.mjs <serverDir> <javaExe> <jarName> <controlPort> [--log f]");
    process.exit(2);
  }
  const logIndex = argv.indexOf("--log");
  const logFile = logIndex > 0 ? argv[logIndex + 1] : path.join(serverDir, `console-${jarName}.log`);
  const controlPort = Number(portArg);
  const log = createWriteStream(logFile, { flags: "a" });
  const clients = new Set();

  const child = spawn(javaExe, [
    "-Xms1G", "-Xmx2G", "-XX:+UseG1GC",
    "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
    "-jar", jarName, "nogui",
  ], { cwd: serverDir, stdio: ["pipe", "pipe", "pipe"] });

  const echo = (source) => {
    source.setEncoding("utf8");
    source.on("data", (chunk) => {
      log.write(chunk);
      process.stdout.write(chunk);
      for (const client of clients) {
        client.write(chunk);
      }
    });
  };
  echo(child.stdout);
  echo(child.stderr);

  const server = net.createServer((socket) => {
    clients.add(socket);
    socket.setEncoding("utf8");
    socket.on("data", (text) => {
      for (const line of text.split(/\r?\n/)) {
        if (line.trim()) {
          console.log(`> ${line}`);
          log.write(`> ${line}\n`);
          child.stdin.write(`${line}\n`);
        }
      }
    });
    socket.on("close", () => clients.delete(socket));
    socket.on("error", () => clients.delete(socket));
  });

  server.listen(controlPort, "127.0.0.1", () => {
    console.log(`console bridge on 127.0.0.1:${controlPort} - log ${logFile}`);
  });

  child.on("exit", (code) => {
    console.log(`server exited with ${code}`);
    server.close();
    for (const client of clients) {
      client.end();
    }
    process.exit(code ?? 0);
  });
}
