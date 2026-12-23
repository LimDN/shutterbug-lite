/**
 * Validates a PNG the way an image decoder would: chunk framing, CRC32 per chunk, IDAT inflate,
 * and the scanline budget for the declared colour type and bit depth.
 *
 * Usage: node tools/png-check.mjs <file.png> [file.png...]
 */
import { readFileSync } from "node:fs";
import { inflateSync } from "node:zlib";

const TABLE = [];
for (let n = 0; n < 256; n++) {
  let c = n;
  for (let k = 0; k < 8; k++) {
    c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  }
  TABLE.push(c >>> 0);
}

function crc32(buf) {
  let c = 0xffffffff;
  for (const byte of buf) {
    c = TABLE[(c ^ byte) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

const CHANNELS = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 };

for (const file of process.argv.slice(2)) {
  const buf = readFileSync(file);
  const problems = [];
  if (buf.subarray(0, 8).toString("hex") !== "89504e470d0a1a0a") {
    problems.push("bad signature");
  }
  let at = 8;
  let ihdr = null;
  const idat = [];
  while (at + 8 <= buf.length) {
    const len = buf.readUInt32BE(at);
    const type = buf.toString("ascii", at + 4, at + 8);
    const body = buf.subarray(at + 8, at + 8 + len);
    const crc = buf.readUInt32BE(at + 8 + len);
    const mine = crc32(Buffer.concat([Buffer.from(type, "ascii"), body]));
    if (crc !== mine) {
      problems.push(`${type} CRC mismatch: file says ${crc.toString(16)}, data is ${mine.toString(16)}`);
    }
    if (type === "IHDR") {
      ihdr = { w: body.readUInt32BE(0), h: body.readUInt32BE(4), depth: body[8], color: body[9],
        filter: body[10], interlace: body[11] };
    } else if (type === "IDAT") {
      idat.push(body);
    }
    at += 12 + len;
  }
  if (!ihdr) {
    problems.push("no IHDR");
  } else {
    if (ihdr.interlace !== 0) {
      problems.push(`interlaced (${ihdr.interlace}) - Minecraft wants a plain scanline image`);
    }
    if (ihdr.filter !== 0) {
      problems.push(`filter method ${ihdr.filter}`);
    }
    const channels = CHANNELS[ihdr.color];
    if (!channels) {
      problems.push(`unknown colour type ${ihdr.color}`);
    } else if (ihdr.depth !== 8) {
      problems.push(`bit depth ${ihdr.depth} - this checker only walks 8-bit`);
    } else {
      const stride = ihdr.w * channels;
      const want = (stride + 1) * ihdr.h;
      let raw;
      try {
        raw = inflateSync(Buffer.concat(idat));
      } catch (ex) {
        problems.push("IDAT inflate failed: " + ex.message);
      }
      if (raw) {
        if (raw.length !== want) {
          problems.push(`pixel data is ${raw.length} bytes, the header asks for ${want}`);
        } else {
          for (let y = 0; y < ihdr.h; y++) {
            const filter = raw[y * (stride + 1)];
            if (filter > 4) {
              problems.push(`scanline ${y} has filter type ${filter}`);
              break;
            }
          }
        }
      }
    }
  }
  console.log(`${file}: ${ihdr ? ihdr.w + "x" + ihdr.h + " depth " + ihdr.depth + " colour " + ihdr.color
    : "unreadable"} - ${problems.length ? "BROKEN" : "ok"}`);
  problems.forEach((p) => console.log("   " + p));
}
