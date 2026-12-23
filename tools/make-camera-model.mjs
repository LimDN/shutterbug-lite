// Generates the Camera item's 3D model, its texture atlas and offline preview renders
// from a single box spec, so model UVs and painted pixels can never disagree.
//
//   node tools/make-camera-model.mjs
//
// Outputs:
//   src/main/resources/camera-pack/assets/shutterbug/models/item/camera_3d.json
//   src/main/resources/camera-pack/assets/shutterbug/textures/item/camera_3d.png
//   build/preview/camera-3d-*.png

import { deflateSync } from 'node:zlib';
import { mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const ROOT = path.resolve(import.meta.dirname, '..');
const PACK = path.join(ROOT, 'src', 'main', 'resources', 'camera-pack');
const MODEL = path.join(PACK, 'assets', 'shutterbug', 'models', 'item', 'camera_3d.json');
const TEXTURE = path.join(PACK, 'assets', 'shutterbug', 'textures', 'item', 'camera_3d.png');
const PREVIEW_DIR = path.join(ROOT, 'build', 'preview');

const ATLAS = 64;
const PAD = 1;

const C = {
  cream: '#EFE6D2',
  creamDark: '#C9BCA2',
  creamShade: '#B0A189',
  charcoal: '#2C2A31',
  charcoalDark: '#1A181D',
  steel: '#8C8F96',
  glass: '#2F5D8C',
  glassDeep: '#16324E',
  glint: '#CFE7F5',
  yellow: '#F0C42E',
  red: '#C0392B',
  paper: '#F7F4EC',
  sky: '#9CC4E8',
  ground: '#5D9E3C',
};

// A box is a Minecraft block-model element: from/to in 1/16 units, plus a paint plan per face.
// Faces that share a colour family still get their own atlas rect, which keeps the UV math trivial.
const BOXES = [
  {
    name: 'body',
    from: [3, 3, 4],
    to: [13, 11, 12],
    paint: {
      south: { base: C.cream, detail: 'front' },
      north: { base: C.creamDark },
      east: { base: C.creamShade },
      west: { base: C.creamShade },
      up: { base: C.cream, detail: 'top' },
      down: { base: C.creamDark },
    },
  },
  {
    name: 'hump',
    from: [5, 11, 6],
    to: [11, 13, 11],
    paint: {
      south: { base: C.creamDark, detail: 'viewfinder' },
      north: { base: C.creamDark },
      east: { base: C.creamShade },
      west: { base: C.creamShade },
      up: { base: C.cream },
      down: { base: C.creamDark },
    },
  },
  {
    name: 'flash',
    from: [9, 8, 12],
    to: [12, 10.5, 12.6],
    paint: {
      south: { base: C.yellow, detail: 'flash' },
      north: { base: C.steel },
      east: { base: C.steel },
      west: { base: C.steel },
      up: { base: C.creamDark },
      down: { base: C.creamDark },
    },
  },
  {
    name: 'barrel',
    from: [5.5, 5.5, 12],
    to: [10.5, 10.5, 14],
    paint: {
      south: { base: C.charcoal },
      north: { base: C.charcoal },
      east: { base: C.charcoalDark },
      west: { base: C.charcoalDark },
      up: { base: C.charcoalDark },
      down: { base: C.charcoalDark },
    },
  },
  {
    name: 'lens',
    from: [5, 5, 14],
    to: [11, 11, 15],
    paint: {
      south: { base: C.charcoal, detail: 'lens' },
      north: { base: C.charcoal },
      east: { base: C.charcoalDark },
      west: { base: C.charcoalDark },
      up: { base: C.charcoalDark },
      down: { base: C.charcoalDark },
    },
  },
  {
    // The print leaves face-up, so the picture lives on the top face.
    name: 'print',
    from: [4, 1.5, 10],
    to: [12, 3, 15],
    paint: {
      south: { base: C.paper },
      north: { base: C.paper },
      east: { base: C.paper },
      west: { base: C.paper },
      up: { base: C.paper, detail: 'print' },
      down: { base: C.paper },
    },
  },
  {
    name: 'shutter',
    from: [11.5, 6, 12],
    to: [12.8, 7.5, 12.6],
    paint: {
      south: { base: C.red },
      north: { base: C.steel },
      east: { base: C.steel },
      west: { base: C.steel },
      up: { base: C.steel },
      down: { base: C.steel },
    },
  },
];

const FACES = ['down', 'up', 'north', 'south', 'west', 'east'];
// Face size in atlas pixels, following the block-model convention for a w x h x d box.
function faceSize(face, w, h, d) {
  if (face === 'north' || face === 'south') return [w, h];
  if (face === 'west' || face === 'east') return [d, h];
  return [w, d];
}

// ---------------------------------------------------------------- UV layout (shelf packing)

const rects = new Map();
{
  let x = PAD;
  let y = PAD;
  let rowHeight = 0;
  for (const box of BOXES) {
    const w = box.to[0] - box.from[0];
    const h = box.to[1] - box.from[1];
    const d = box.to[2] - box.from[2];
    for (const face of FACES) {
      const [fw, fh] = faceSize(face, w, h, d).map((v) => Math.max(1, Math.round(v)));
      if (x + fw + PAD > ATLAS) {
        x = PAD;
        y += rowHeight + PAD;
        rowHeight = 0;
      }
      rects.set(`${box.name}.${face}`, { x, y, w: fw, h: fh });
      x += fw + PAD;
      rowHeight = Math.max(rowHeight, fh);
    }
  }
  if (y + rowHeight + PAD > ATLAS) {
    throw new Error(`atlas overflow: needs more than ${ATLAS}x${ATLAS} pixels`);
  }
}

// ---------------------------------------------------------------- texture painting

const pixels = new Uint8Array(ATLAS * ATLAS * 4);

function put(px, py, hex, alpha = 255) {
  if (px < 0 || py < 0 || px >= ATLAS || py >= ATLAS) return;
  const [r, g, b] = rgb(hex);
  const at = (py * ATLAS + px) * 4;
  pixels[at] = r;
  pixels[at + 1] = g;
  pixels[at + 2] = b;
  pixels[at + 3] = alpha;
}

function rgb(hex) {
  const h = hex.replace('#', '');
  return [parseInt(h.slice(0, 2), 16), parseInt(h.slice(2, 4), 16), parseInt(h.slice(4, 6), 16)];
}

function fill(rect, hex) {
  for (let py = 0; py < rect.h; py++) {
    for (let px = 0; px < rect.w; px++) {
      put(rect.x + px, rect.y + py, hex);
    }
  }
}

function border(rect, hex) {
  for (let px = 0; px < rect.w; px++) {
    put(rect.x + px, rect.y, hex);
    put(rect.x + px, rect.y + rect.h - 1, hex);
  }
  for (let py = 0; py < rect.h; py++) {
    put(rect.x, rect.y + py, hex);
    put(rect.x + rect.w - 1, rect.y + py, hex);
  }
}

const DETAILS = {
  // The face that looks out of the camera: name plate above, lens plate below.
  front(rect) {
    fill(rect, C.cream);
    border(rect, C.creamShade);
    for (let px = 1; px < rect.w - 1; px++) {
      put(rect.x + px, rect.y + 1, C.creamDark);
    }
    const plate = { x: rect.x + 1, y: rect.y + Math.max(2, rect.h - 5), w: rect.w - 2, h: 4 };
    fill(plate, C.creamDark);
  },
  top(rect) {
    fill(rect, C.cream);
    border(rect, C.creamShade);
  },
  viewfinder(rect) {
    fill(rect, C.creamDark);
    const slit = { x: rect.x + 1, y: rect.y + 1, w: Math.max(2, rect.w - 2), h: Math.max(1, rect.h - 2) };
    fill(slit, C.glassDeep);
  },
  flash(rect) {
    fill(rect, C.yellow);
    border(rect, C.steel);
    for (let py = 1; py < rect.h - 1; py += 2) {
      for (let px = 1; px < rect.w - 1; px += 2) {
        put(rect.x + px, rect.y + py, '#FFF3C4');
      }
    }
  },
  // Concentric rings read as a lens at any size, which is the whole point of the model.
  lens(rect) {
    fill(rect, C.charcoal);
    const inset = (n) => ({ x: rect.x + n, y: rect.y + n, w: rect.w - 2 * n, h: rect.h - 2 * n });
    const ring = inset(1);
    fill(ring, C.steel);
    const glass = inset(2);
    if (glass.w > 0 && glass.h > 0) fill(glass, C.glass);
    const deep = inset(3);
    if (deep.w > 0 && deep.h > 0) fill(deep, C.glassDeep);
    if (rect.w >= 4 && rect.h >= 4) {
      put(rect.x + 1, rect.y + rect.h - 2, C.glint);
      put(rect.x + 2, rect.y + rect.h - 3, C.glint);
    }
  },
  // An instant print: wide white margin, picture in the middle, thick bottom border.
  print(rect) {
    fill(rect, C.paper);
    border(rect, '#D8D2C4');
    const art = { x: rect.x + 1, y: rect.y + 1, w: Math.max(1, rect.w - 2), h: Math.max(1, rect.h - 3) };
    if (art.w > 0 && art.h > 0) {
      fill(art, C.sky);
      const ground = { x: art.x, y: art.y + Math.ceil(art.h / 2), w: art.w, h: Math.floor(art.h / 2) };
      fill(ground, C.ground);
    }
  },
};

for (const box of BOXES) {
  const w = box.to[0] - box.from[0];
  const h = box.to[1] - box.from[1];
  const d = box.to[2] - box.from[2];
  for (const face of FACES) {
    const plan = box.paint[face];
    if (!plan) continue;
    const [fw, fh] = faceSize(face, w, h, d).map((v) => Math.max(1, Math.round(v)));
    const rect = rects.get(`${box.name}.${face}`);
    if (rect.w !== fw || rect.h !== fh) throw new Error(`rect mismatch for ${box.name}.${face}`);
    if (plan.detail && DETAILS[plan.detail]) {
      DETAILS[plan.detail](rect);
    } else {
      fill(rect, plan.base);
    }
    if (!plan.detail) border(rect, shade(plan.base, 0.72));
  }
}

function shade(hex, factor) {
  const [r, g, b] = rgb(hex);
  const s = (v) => Math.max(0, Math.min(255, Math.round(v * factor)));
  return `#${[s(r), s(g), s(b)].map((v) => v.toString(16).padStart(2, '0')).join('')}`;
}

// ---------------------------------------------------------------- model json

const elements = BOXES.map((box) => {
  const faces = {};
  for (const face of FACES) {
    const plan = box.paint[face];
    if (!plan) continue;
    const r = rects.get(`${box.name}.${face}`);
    faces[face] = { uv: toModelUv(r), texture: '#body' };
  }
  return { from: box.from, to: box.to, faces };
});

/**
 * Model UVs are always in the 0..16 box space, never in atlas pixels: a 64x64 sheet maps pixel 4 to UV 1.
 * Handing the game raw pixel coordinates samples far outside the sprite and it renders as the pink-and-black
 * missing texture, which is why the offline preview (it samples in pixels) looked fine all along.
 */
function toModelUv(r) {
  const scale = 16 / ATLAS;
  return [r.x * scale, r.y * scale, (r.x + r.w) * scale, (r.y + r.h) * scale];
}

const model = {
  // Self-contained on purpose: a block parent drags in its own texture references (particle, #all),
  // and one unresolved texture renders the whole item as the pink-and-black missing texture.
  gui_light: 'front',
  textures: {
    body: 'shutterbug:item/camera_3d',
    particle: 'shutterbug:item/camera_3d',
  },
  elements,
  display: {
    thirdperson_righthand: { rotation: [14, 180, 0], translation: [0, 2.5, 0], scale: [0.62, 0.62, 0.62] },
    thirdperson_lefthand: { rotation: [14, 180, 0], translation: [0, 2.5, 0], scale: [0.62, 0.62, 0.62] },
    firstperson_righthand: { rotation: [10, 170, -6], translation: [-1, 3, 1.5], scale: [0.55, 0.55, 0.55] },
    firstperson_lefthand: { rotation: [10, 170, -6], translation: [-1, 3, 1.5], scale: [0.55, 0.55, 0.55] },
    gui: { rotation: [12, 30, 0], translation: [0, 1.5, 0], scale: [0.72, 0.72, 0.72] },
    ground: { rotation: [0, 0, 0], translation: [0, 3, 0], scale: [0.6, 0.6, 0.6] },
    head: { rotation: [0, 0, 0], translation: [0, 13, 0], scale: [0.9, 0.9, 0.9] },
    fixed: { rotation: [0, 90, 0], translation: [0, 0, 0], scale: [0.85, 0.85, 0.85] },
  },
};

// ---------------------------------------------------------------- PNG writing

const CRC_TABLE = (() => {
  const table = new Int32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[n] = c;
  }
  return table;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (const byte of buf) c = CRC_TABLE[(c ^ byte) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body));
  return Buffer.concat([len, body, crc]);
}

function writePng(target, width, height, rgba) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  const raw = Buffer.alloc((width * 4 + 1) * height);
  for (let y = 0; y < height; y++) {
    raw[y * (width * 4 + 1)] = 0;
    Buffer.from(rgba.buffer, rgba.byteOffset + y * width * 4, width * 4).copy(raw, y * (width * 4 + 1) + 1);
  }
  writeFileSync(target, Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]));
}

// ---------------------------------------------------------------- preview renderer

// Box faces, in model space, centred on the block origin so rotation looks sane.
function quads() {
  const out = [];
  for (const box of BOXES) {
    const [x0, y0, z0] = box.from;
    const [x1, y1, z1] = box.to;
    const face = (name, verts) => {
      const r = rects.get(`${box.name}.${name}`);
      out.push({ verts, uv: [r.x, r.y, r.x + r.w, r.y + r.h], normal: NORMALS[name] });
    };
    face('south', [[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]]);
    face('north', [[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]]);
    face('east', [[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]]);
    face('west', [[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]]);
    face('up', [[x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0]]);
    face('down', [[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]]);
  }
  return out;
}

const NORMALS = {
  south: [0, 0, 1], north: [0, 0, -1], east: [1, 0, 0], west: [-1, 0, 0], up: [0, 1, 0], down: [0, -1, 0],
};

const LIGHT = normalize([0.45, 0.8, 0.4]);

function normalize(v) {
  const len = Math.hypot(v[0], v[1], v[2]) || 1;
  return [v[0] / len, v[1] / len, v[2] / len];
}

function render(target, yawDeg, pitchDeg, size = 256, scale = 13) {
  const rgba = new Uint8Array(size * size * 4);
  const depth = new Float64Array(size * size).fill(-Infinity);
  const yaw = (yawDeg * Math.PI) / 180;
  const pitch = (pitchDeg * Math.PI) / 180;
  const project = ([x, y, z]) => {
    const cx = x - 8;
    const cy = y - 8;
    const cz = z - 8;
    const ax = cx * Math.cos(yaw) + cz * Math.sin(yaw);
    const az = -cx * Math.sin(yaw) + cz * Math.cos(yaw);
    const by = cy * Math.cos(pitch) - az * Math.sin(pitch);
    const bz = cy * Math.sin(pitch) + az * Math.cos(pitch);
    return [size / 2 + ax * scale, size / 2 - by * scale, bz];
  };
  for (const quad of quads()) {
    const pts = quad.verts.map(project);
    const [u0, v0, u1, v1] = quad.uv;
    const shade = 0.62 + 0.38 * Math.max(0, dot(normalize(quad.normal), LIGHT));
    tri(rgba, depth, size, pts[0], pts[1], pts[2], [u0, v1], [u1, v1], [u1, v0], shade);
    tri(rgba, depth, size, pts[0], pts[2], pts[3], [u0, v1], [u1, v0], [u0, v0], shade);
  }
  for (let i = 0; i < size * size; i++) {
    if (rgba[i * 4 + 3] === 0) {
      rgba[i * 4] = 0x24;
      rgba[i * 4 + 1] = 0x27;
      rgba[i * 4 + 2] = 0x2e;
      rgba[i * 4 + 3] = 255;
    }
  }
  writePng(target, size, size, rgba);
}

function dot(a, b) {
  return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function tri(buf, depth, size, a, b, c, ua, ub, uc, shade) {
  const minX = Math.max(0, Math.floor(Math.min(a[0], b[0], c[0])));
  const maxX = Math.min(size - 1, Math.ceil(Math.max(a[0], b[0], c[0])));
  const minY = Math.max(0, Math.floor(Math.min(a[1], b[1], c[1])));
  const maxY = Math.min(size - 1, Math.ceil(Math.max(a[1], b[1], c[1])));
  const denom = (b[1] - c[1]) * (a[0] - c[0]) + (c[0] - b[0]) * (a[1] - c[1]);
  if (Math.abs(denom) < 1e-9) return;
  for (let py = minY; py <= maxY; py++) {
    for (let px = minX; px <= maxX; px++) {
      const x = px + 0.5;
      const y = py + 0.5;
      const w0 = ((b[1] - c[1]) * (x - c[0]) + (c[0] - b[0]) * (y - c[1])) / denom;
      const w1 = ((c[1] - a[1]) * (x - c[0]) + (a[0] - c[0]) * (y - c[1])) / denom;
      const w2 = 1 - w0 - w1;
      if (w0 < -1e-6 || w1 < -1e-6 || w2 < -1e-6) continue;
      const z = w0 * a[2] + w1 * b[2] + w2 * c[2];
      const at = py * size + px;
      if (z <= depth[at]) continue;
      depth[at] = z;
      const u = w0 * ua[0] + w1 * ub[0] + w2 * uc[0];
      const v = w0 * ua[1] + w1 * ub[1] + w2 * uc[1];
      const sx = Math.max(0, Math.min(ATLAS - 1, Math.floor(u)));
      const sy = Math.max(0, Math.min(ATLAS - 1, Math.floor(v)));
      const src = (sy * ATLAS + sx) * 4;
      if (pixels[src + 3] === 0) continue;
      const o = at * 4;
      buf[o] = Math.min(255, pixels[src] * shade);
      buf[o + 1] = Math.min(255, pixels[src + 1] * shade);
      buf[o + 2] = Math.min(255, pixels[src + 2] * shade);
      buf[o + 3] = 255;
    }
  }
}

// ---------------------------------------------------------------- emit

mkdirSync(path.dirname(MODEL), { recursive: true });
mkdirSync(path.dirname(TEXTURE), { recursive: true });
mkdirSync(PREVIEW_DIR, { recursive: true });

writePng(TEXTURE, ATLAS, ATLAS, pixels);
writeFileSync(MODEL, `${JSON.stringify(model, null, 2)}\n`);

const views = [
  ['front', -28, 16],
  ['three-quarter', -55, 24],
  ['back', 150, 16],
  ['top', 0, 68],
];
for (const [name, yaw, pitch] of views) {
  render(path.join(PREVIEW_DIR, `camera-3d-${name}.png`), yaw, pitch);
}

const used = rects.size;
console.log(`atlas ${ATLAS}x${ATLAS} - ${BOXES.length} boxes - ${used} faces placed`);
console.log(`model   ${path.relative(ROOT, MODEL)}`);
console.log(`texture ${path.relative(ROOT, TEXTURE)}`);
console.log(`preview ${views.map(([n]) => `camera-3d-${n}.png`).join(', ')} in build/preview`);
