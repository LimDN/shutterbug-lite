package dev.keri.shutterbug.render;

/**
 * Pinhole camera through a {@link SceneGrid}: one DDA ray per output pixel.
 * Deliberately free of Bukkit types so a photo can be reproduced offline from a saved grid.
 */
public final class SceneRayTracer {

    private static final double INF = Double.POSITIVE_INFINITY;

    private final SceneGrid grid;
    private final PaletteTable palette;
    private final EntityBoxes boxes;

    public SceneRayTracer(SceneGrid grid, PaletteTable palette) {
        this(grid, palette, EntityBoxes.NONE);
    }

    public SceneRayTracer(SceneGrid grid, PaletteTable palette, EntityBoxes boxes) {
        this.grid = grid;
        this.palette = palette;
        this.boxes = boxes == null ? EntityBoxes.NONE : boxes;
    }

    public record Settings(int width,
                           int height,
                           double fovDegrees,
                           double reach,
                           Vec3 eye,
                           Vec3 viewDirection,
                           double daylight,
                           boolean storm,
                           double ambientFloor,
                           double moonlight,
                           double fogStart,
                           double fogStrength,
                           long dayTime,
                           boolean sunDisc,
                           boolean stars) {
    }

    public static final class Result {
        public final int[] rgb;
        public int hits;
        public int sky;
        /** Pixels that came from an entity box rather than from a block or the sky. */
        public int actors;
        public double farthestHit;

        Result(int[] rgb) {
            this.rgb = rgb;
        }
    }

    public Result render(Settings s) {
        int width = s.width();
        int height = s.height();
        int[] out = new int[width * height];
        Result result = new Result(out);

        Vec3 forward = s.viewDirection().normalize();
        Vec3 right = new Vec3(-forward.z(), 0.0, forward.x()).normalize();
        Vec3 up = right.cross(forward);
        double tanHalf = Math.tan(Math.toRadians(s.fovDegrees()) * 0.5);
        double upScale = tanHalf * (double) height / (double) width;
        int maxSteps = (int) (s.reach() * 3.2) + 8;
        double[] hit = new double[3];

        for (int py = 0; py < height; py++) {
            double ndcY = 1.0 - (py + 0.5) / height * 2.0;
            for (int px = 0; px < width; px++) {
                double ndcX = (px + 0.5) / width * 2.0 - 1.0;
                Vec3 dir = forward
                        .add(right.scale(ndcX * tanHalf))
                        .add(up.scale(ndcY * upScale))
                        .normalize();
                int at = py * width + px;
                out[at] = trace(s, dir, maxSteps, result, at, width, hit);
            }
        }
        return result;
    }

    private int trace(Settings s, Vec3 dir, int maxSteps, Result result, int pixel, int width, double[] hit) {
        Vec3 eye = s.eye();
        int x = (int) Math.floor(eye.x());
        int y = (int) Math.floor(eye.y());
        int z = (int) Math.floor(eye.z());

        int stepX = dir.x() > 0 ? 1 : -1;
        int stepY = dir.y() > 0 ? 1 : -1;
        int stepZ = dir.z() > 0 ? 1 : -1;
        double deltaX = dir.x() == 0 ? INF : Math.abs(1.0 / dir.x());
        double deltaY = dir.y() == 0 ? INF : Math.abs(1.0 / dir.y());
        double deltaZ = dir.z() == 0 ? INF : Math.abs(1.0 / dir.z());
        double nextX = dir.x() == 0 ? INF : (stepX > 0 ? x + 1 - eye.x() : eye.x() - x) * deltaX;
        double nextY = dir.y() == 0 ? INF : (stepY > 0 ? y + 1 - eye.y() : eye.y() - y) * deltaY;
        double nextZ = dir.z() == 0 ? INF : (stepZ > 0 ? z + 1 - eye.z() : eye.z() - z) * deltaZ;

        double filterR = 1.0;
        double filterG = 1.0;
        double filterB = 1.0;
        int tints = 0;
        double travelled = 0.0;
        int axis = 1;
        int cell = PaletteTable.EMPTY;

        for (int step = 0; step < maxSteps; step++) {
            if (nextX <= nextY && nextX <= nextZ) {
                x += stepX;
                travelled = nextX;
                nextX += deltaX;
                axis = 0;
            } else if (nextY <= nextZ) {
                y += stepY;
                travelled = nextY;
                nextY += deltaY;
                axis = 1;
            } else {
                z += stepZ;
                travelled = nextZ;
                nextZ += deltaZ;
                axis = 2;
            }
            if (travelled > s.reach()) {
                break;
            }
            short found = grid.blockAt(x, y, z);
            if (found < 0) {
                continue;
            }
            byte kind = palette.kind(found);
            if (kind == PaletteTable.PASS) {
                continue;
            }
            byte shape = grid.shapeAt(x, y, z);
            if (shape != SceneShapes.FULL && !SceneShapes.fills(shape, x, y, z, eye, dir, travelled,
                    travelled + (axis == 0 ? deltaX : axis == 1 ? deltaY : deltaZ))) {
                continue;
            }
            if (kind == PaletteTable.TINT && tints < 3) {
                int tint = palette.rgb(found, axis == 1 && stepY < 0);
                filterR *= 0.35 + 0.65 * ((tint >> 16) & 0xFF) / 255.0;
                filterG *= 0.35 + 0.65 * ((tint >> 8) & 0xFF) / 255.0;
                filterB *= 0.35 + 0.65 * (tint & 0xFF) / 255.0;
                tints++;
                continue;
            }
            cell = found;
            break;
        }

        int sky = skyRgb(s, dir);
        double blockHit = cell == PaletteTable.EMPTY ? s.reach() : travelled;
        if (cell != PaletteTable.EMPTY) {
            result.farthestHit = Math.max(result.farthestHit, travelled);
        }

        short actor = -1;
        double actorAt = 0.0;
        int actorAxis = 0;
        boolean actorTop = false;
        int actorBlockLight = 0;
        int actorSkyLight = 15;
        if (!boxes.isEmpty()) {
            double limit = blockHit;
            for (int i = 0; i < boxes.size(); i++) {
                double t = slab(boxes, i, eye, dir, limit, hit);
                if (t <= 0.02 || t >= limit) {
                    continue;
                }
                limit = t;
                actor = boxes.index[i];
                actorAt = t;
                actorAxis = (int) hit[1];
                actorTop = hit[2] > 0.0;
                // Light is read from the air just outside the face the ray entered through, which is what
                // sinks a creature standing in a doorway and lifts one standing under the open sky.
                double hx = eye.x() + dir.x() * t;
                double hy = eye.y() + dir.y() * t;
                double hz = eye.z() + dir.z() * t;
                if (actorAxis == 0) {
                    hx -= Math.signum(dir.x()) * 0.02;
                } else if (actorAxis == 1) {
                    hy -= Math.signum(dir.y()) * 0.02;
                } else {
                    hz -= Math.signum(dir.z()) * 0.02;
                }
                int lx = (int) Math.floor(hx);
                int ly = (int) Math.floor(hy);
                int lz = (int) Math.floor(hz);
                int block = grid.blockLightAt(lx, ly, lz);
                int skylight = grid.skyLightAt(lx, ly, lz);
                actorBlockLight = block < 0 ? 0 : block;
                // Past the edge of the sampled volume the sky is by definition unobstructed.
                actorSkyLight = skylight < 0 ? 15 : skylight;
            }
        }
        if (actor >= 0) {
            result.hits++;
            result.actors++;
            result.farthestHit = Math.max(result.farthestHit, actorAt);
            return applyFilter(surface(s, sky, actor, actorTop, actorAxis, actorBlockLight, actorSkyLight, actorAt),
                    filterR, filterG, filterB);
        }

        if (cell == PaletteTable.EMPTY) {
            result.sky++;
            return applyFilter(sky, filterR, filterG, filterB);
        }

        boolean topFace = axis == 1 && stepY < 0;
        // Light lives in the air, not inside a solid block: an opaque block's own sky light is 0, which
        // would render every surface at the ambient floor and let the sky tint turn the whole frame grey.
        // Read the cell the ray came from instead, one step back along the axis it crossed.
        int lightX = axis == 0 ? x - stepX : x;
        int lightY = axis == 1 ? y - stepY : y;
        int lightZ = axis == 2 ? z - stepZ : z;
        result.hits++;
        return applyFilter(surface(s, sky, (short) cell, topFace, axis, grid.blockLightAt(lightX, lightY, lightZ),
                grid.skyLightAt(lightX, lightY, lightZ), travelled), filterR, filterG, filterB);
    }

    /**
     * Face shading, light level, the warm cast of torchlight, ambient sky bleed and distance fog, applied to
     * whatever surface the ray reached: a block face or the side of an entity both come through here, so a
     * creature sits in the picture instead of being pasted over it.
     */
    private int surface(Settings s, int sky, short entry, boolean topFace, int axis, int rawBlockLight,
                        int rawSkyLight, double travelled) {
        double shade;
        if (axis == 1) {
            shade = topFace ? 1.0 : 0.52;
        } else if (axis == 0) {
            shade = 0.74;
        } else {
            shade = 0.88;
        }
        int base = palette.rgb(entry, topFace);
        int emission = palette.emit(entry) & 0xFF;
        int blockLight = Math.max(rawBlockLight, emission);
        int skyLight = Math.max(rawSkyLight, 0);
        // Night on the wire is daylight 0, which would flatten every surface into the same three dark greys,
        // so sky-exposed faces keep a moonlight floor. The sky itself is left alone: it stays night-coloured.
        double light = Math.max(s.daylight(), s.moonlight());
        double lit = clamp01(Math.max(blockLight, skyLight * light) / 15.0);

        double bright = s.ambientFloor() + (1.0 - s.ambientFloor()) * Math.pow(lit, 0.82) * shade;
        double cr = ((base >> 16) & 0xFF) * bright;
        double cg = ((base >> 8) & 0xFF) * bright;
        double cb = (base & 0xFF) * bright;

        if (blockLight > skyLight * light) {
            double warm = clamp01(blockLight / 15.0) * 0.35;
            cr *= 1.0 + warm * 0.18;
            cb *= 1.0 - warm * 0.20;
        }

        // Shadows pick up the colour of the sky above, which keeps dark areas readable on a map.
        double shadowMix = (1.0 - lit) * 0.28;
        cr = mix(cr, (sky >> 16) & 0xFF, shadowMix);
        cg = mix(cg, (sky >> 8) & 0xFF, shadowMix);
        cb = mix(cb, sky & 0xFF, shadowMix);

        double relative = clamp01(travelled / Math.max(1.0, s.reach()));
        double fogStart = clamp01(s.fogStart());
        if (relative > fogStart) {
            double fog = Math.pow((relative - fogStart) / (1.0 - fogStart), 1.55) * clamp01(s.fogStrength());
            cr = mix(cr, (sky >> 16) & 0xFF, fog);
            cg = mix(cg, (sky >> 8) & 0xFF, fog);
            cb = mix(cb, sky & 0xFF, fog);
        }
        return clampPixel(cr) << 16 | clampPixel(cg) << 8 | clampPixel(cb);
    }

    /**
     * Ray against one axis-aligned box, the standard slab test.
     *
     * @param limit anything at or beyond this distance loses to what the ray already reached
     * @param hit receives the distance, the axis the ray entered through and whether that face points up
     * @return the entry distance, or {@code -1} when the box is missed or too far
     */
    private static double slab(EntityBoxes boxes, int at, Vec3 eye, Vec3 dir, double limit, double[] hit) {
        int from = at * 3;
        double enter = 0.0;
        double leave = limit;
        int axis = -1;
        boolean top = false;
        for (int k = 0; k < 3; k++) {
            double origin = k == 0 ? eye.x() : (k == 1 ? eye.y() : eye.z());
            double step = k == 0 ? dir.x() : (k == 1 ? dir.y() : dir.z());
            double lo = boxes.min[from + k];
            double hi = boxes.max[from + k];
            if (Math.abs(step) < 1e-12) {
                if (origin < lo || origin > hi) {
                    return -1.0;
                }
                continue;
            }
            double a = (lo - origin) / step;
            double b = (hi - origin) / step;
            boolean downward = b < a;
            double near = downward ? b : a;
            double far = downward ? a : b;
            if (near > enter) {
                enter = near;
                axis = k;
                // Entering the top face means travelling downwards; the tracer reads that as the lit face.
                top = k == 1 && downward;
            }
            leave = Math.min(leave, far);
            if (enter > leave) {
                return -1.0;
            }
        }
        if (axis < 0) {
            return -1.0;
        }
        hit[1] = axis;
        hit[2] = top ? 1.0 : 0.0;
        return enter;
    }

    private static int applyFilter(int rgb, double r, double g, double b) {
        if (r == 1.0 && g == 1.0 && b == 1.0) {
            return rgb;
        }
        int cr = clampPixel(((rgb >> 16) & 0xFF) * r);
        int cg = clampPixel(((rgb >> 8) & 0xFF) * g);
        int cb = clampPixel((rgb & 0xFF) * b);
        return cr << 16 | cg << 8 | cb;
    }

    private static final int NIGHT_ZENITH = 0x0C1218;
    private static final int NIGHT_HORIZON = 0x1B242A;
    private static final int DAY_ZENITH = 0x5C8FD6;
    private static final int DAY_HORIZON = 0xBED5F2;

    int skyRgb(Settings s, Vec3 dir) {
        double up = Math.max(0.0, dir.y());
        double day = clamp01(s.daylight());
        int zenith = mixInt(NIGHT_ZENITH, DAY_ZENITH, day);
        int horizon = mixInt(NIGHT_HORIZON, DAY_HORIZON, day);
        int colour = mixInt(horizon, zenith, Math.pow(up, 0.55));

        double dusk = (1.0 - Math.abs(day - 0.45) * 2.6) * Math.pow(1.0 - up, 3.0);
        colour = mixInt(colour, 0xFF9C50, clamp01(dusk) * 0.7);
        if (s.storm()) {
            colour = mixInt(colour, 0x62686D, 0.55);
        }

        if (s.sunDisc()) {
            long cycle = Math.floorMod(s.dayTime(), 24000L);
            double alpha = (cycle % 12000L) / 12000.0 * Math.PI;
            Vec3 body = new Vec3(Math.cos(alpha), Math.sin(alpha), 0.0);
            double facing = dir.dot(body);
            if (facing > 0.0) {
                if (cycle < 12000L) {
                    colour = facing > 0.99935 ? 0xFFF7CC : mixInt(colour, 0xFFDC96, Math.pow(facing, 42.0) * 0.55);
                } else {
                    colour = facing > 0.9990 ? 0xE9EEF9 : mixInt(colour, 0xA9BCDC, Math.pow(facing, 90.0) * 0.40);
                }
            }
        }

        if (s.stars() && day < 0.4 && up > 0.06) {
            long hash = hash(Math.floor(dir.x() * 260.0), Math.floor(dir.y() * 260.0), Math.floor(dir.z() * 260.0));
            if (Math.floorMod(hash, 131L) < 4L) {
                double strength = (0.4 - day) / 0.4 * (0.35 + (hash >>> 41 & 7) / 20.0);
                colour = mixInt(colour, 0xE4ECFF, strength);
            }
        }
        return colour;
    }

    private static long hash(double a, double b, double c) {
        return hash((long) a, (long) b, (long) c);
    }

    private static long hash(long a, long b, long c) {
        long x = a * 341L ^ b * 757L ^ c * 1201L;
        x ^= x >>> 13;
        x *= 0x5851F42D4C957F2DL;
        x ^= x >>> 15;
        return x;
    }

    private static int mixInt(int from, int to, double t) {
        return clampPixel(mix((from >> 16) & 0xFF, (to >> 16) & 0xFF, t)) << 16
                | clampPixel(mix((from >> 8) & 0xFF, (to >> 8) & 0xFF, t)) << 8
                | clampPixel(mix(from & 0xFF, to & 0xFF, t));
    }

    private static double mix(double from, double to, double t) {
        return from + (to - from) * clamp01(t);
    }

    private static int clampPixel(double value) {
        return value < 0 ? 0 : (value > 255 ? 255 : (int) Math.round(value));
    }

    private static double clamp01(double value) {
        return value < 0 ? 0 : (value > 1 ? 1 : value);
    }
}
