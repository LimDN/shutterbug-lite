package dev.keri.shutterbug.render;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Gate;
import org.bukkit.block.data.type.Ladder;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.block.data.type.Wall;

/**
 * Which part of its cell a block actually occupies. The grid stores one cell per block, so without this a
 * carpet would be photographed as a metre of wool and a fence would wall off the view.
 *
 * <p>A cell is a list of boxes, because a stair is a tread plus a riser and a fence is a post plus an arm
 * per neighbour. The stored byte is a shape in the low nibble and the orientation in the high nibble, which
 * keeps one byte per cell while still separating a stair that faces east from one that faces north. The
 * orientation codes match the block states: for a stair, {@code NORTH} puts the tall half on the south side.
 *
 * <p>Anything left as {@link #FULL} costs nothing in the ray loop, which is the common case.
 */
public final class SceneShapes {

    public static final byte FULL = 0;
    public static final byte BOTTOM = 1;
    public static final byte TOP = 2;
    public static final byte SLIVER = 3;
    public static final byte POST = 4;
    public static final byte STAIR = 5;
    public static final byte PANEL = 6;
    public static final byte CROSS = 7;
    /** A box of the full footprint whose height is the orientation, in sixteenths. */
    public static final byte HEIGHT = 8;

    public static final int NORTH = 1;
    public static final int EAST = 2;
    public static final int SOUTH = 4;
    public static final int WEST = 8;

    /** A filled box inside a unit cell, as fractions of that cell. */
    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    }

    private static final Box UNIT = new Box(0, 0, 0, 1, 1, 1);
    private static final Box TREAD = new Box(0, 0, 0, 1, 0.5, 1);
    private static final Box RISER = new Box(0, 0.5, 0.5, 1, 1, 1);
    private static final Box POST_BOX = new Box(0.375, 0, 0.375, 0.625, 1, 0.625);
    /** A panel against the wall its facing points away from, which is how ladders and doors are mounted. */
    private static final Box MOUNT = new Box(0, 0, 0.9375, 1, 1, 1);
    /** The two planes of a cross-shaped plant, at half height so a flower is not a hedge. */
    private static final Box[] CROSS_BOXES = {
            new Box(0.4375, 0, 0.0625, 0.5625, 0.625, 0.9375),
            new Box(0.0625, 0, 0.4375, 0.9375, 0.625, 0.5625),
    };
    private static final Box[] ARM = {
            new Box(0.375, 0.3125, 0, 0.625, 0.6875, 0.375),
            new Box(0.625, 0.3125, 0.375, 1, 0.6875, 0.625),
            new Box(0.375, 0.3125, 0.625, 0.625, 0.6875, 1),
            new Box(0, 0.3125, 0.375, 0.375, 0.6875, 0.625),
    };

    /** One entry per (shape, orientation) pair, filled on demand: most cells are only ever {@link #FULL}. */
    private static final Box[][] CACHE = new Box[256][];

    private SceneShapes() {
    }

    /** @return the id alone, ignoring the orientation */
    public static byte shapeOf(byte packed) {
        return (byte) (packed & 0x0F);
    }

    public static int orientOf(byte packed) {
        return (packed >> 4) & 0x0F;
    }

    public static byte pack(byte shape, int orientation) {
        return (byte) ((shape & 0x0F) | ((orientation & 0x0F) << 4));
    }

    public static byte stair(BlockFace facing) {
        return pack(STAIR, yaw(facing));
    }

    public static byte panel(BlockFace facing) {
        return pack(PANEL, yaw(facing));
    }

    /** A post with an arm towards each connected neighbour, which is a fence, a pane or a wall. */
    public static byte post(boolean north, boolean east, boolean south, boolean west) {
        return pack(POST, (north ? NORTH : 0) | (east ? EAST : 0) | (south ? SOUTH : 0) | (west ? WEST : 0));
    }

    /** @param fraction of the cell height the block fills, so 0.0625 is a carpet */
    public static byte height(double fraction) {
        int sixteenths = Math.max(1, Math.min(15, (int) Math.round(fraction * 16.0)));
        return pack(HEIGHT, sixteenths);
    }

    /**
     * The shape a block's own state describes. Material-level shapes that the state cannot show - a flower
     * being cross-shaped - come from the palette instead, because only the colour table knows the material.
     */
    public static byte idFor(BlockData data) {
        if (data == null) {
            return FULL;
        }
        if (data instanceof Slab slab) {
            return switch (slab.getType()) {
                case TOP -> TOP;
                case BOTTOM -> BOTTOM;
                default -> FULL;
            };
        }
        if (data instanceof Stairs stairs) {
            return stair(stairs.getFacing());
        }
        if (data instanceof Ladder ladder) {
            return panel(ladder.getFacing());
        }
        if (data instanceof TrapDoor hatch) {
            return hatch.isOpen() ? panel(hatch.getFacing())
                    : hatch.getHalf() == org.bukkit.block.data.Bisected.Half.TOP ? TOP : height(0.1875);
        }
        if (data instanceof Door || data instanceof Gate) {
            return panel(((org.bukkit.block.data.Directional) data).getFacing());
        }
        if (data instanceof Bed) {
            return height(0.5625);
        }
        if (data instanceof MultipleFacing faces) {
            return post(faces.hasFace(BlockFace.NORTH), faces.hasFace(BlockFace.EAST),
                    faces.hasFace(BlockFace.SOUTH), faces.hasFace(BlockFace.WEST));
        }
        if (data instanceof Wall wall) {
            return post(wall.getHeight(BlockFace.NORTH) != Wall.Height.NONE,
                    wall.getHeight(BlockFace.EAST) != Wall.Height.NONE,
                    wall.getHeight(BlockFace.SOUTH) != Wall.Height.NONE,
                    wall.getHeight(BlockFace.WEST) != Wall.Height.NONE);
        }
        if (data instanceof org.bukkit.block.data.type.Snow snow) {
            return height(snow.getLayers() / 8.0);
        }
        String name = data.getMaterial().name();
        if (name.endsWith("_CARPET") || name.endsWith("PRESSURE_PLATE")) {
            return height(1 / 16.0);
        }
        if (name.equals(IRON_BARS) || name.endsWith("_FENCE")) {
            return POST;
        }
        return FULL;
    }

    private static final String IRON_BARS = Material.IRON_BARS.name();

    private static int yaw(BlockFace facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** Rotate a box about the cell centre; the quarter turns keep boxes axis-aligned. */
    private static Box turn(Box box, int quarter) {
        return switch (quarter & 3) {
            case 1 -> new Box(1 - box.maxZ(), box.minY(), box.minX(), 1 - box.minZ(), box.maxY(), box.maxX());
            case 2 -> new Box(1 - box.maxX(), box.minY(), 1 - box.maxZ(), 1 - box.minX(), box.maxY(),
                    1 - box.minZ());
            case 3 -> new Box(box.minZ(), box.minY(), 1 - box.maxX(), box.maxZ(), box.maxY(), 1 - box.minX());
            default -> box;
        };
    }

    /** @return the boxes this cell fills, at least one */
    public static Box[] boxes(byte packed) {
        int at = packed & 0xFF;
        Box[] cached = CACHE[at];
        if (cached != null) {
            return cached;
        }
        Box[] built = build(shapeOf(packed), orientOf(packed));
        CACHE[at] = built;
        return built;
    }

    private static Box[] build(byte shape, int orient) {
        switch (shape) {
            case BOTTOM:
                return new Box[] {TREAD};
            case TOP:
                return new Box[] {new Box(0, 0.5, 0, 1, 1, 1)};
            case SLIVER:
                return new Box[] {new Box(0, 0, 0, 1, 1 / 16.0, 1)};
            case HEIGHT: {
                double top = Math.max(1, Math.min(15, orient)) / 16.0;
                return new Box[] {new Box(0, 0, 0, 1, top, 1)};
            }
            case POST: {
                Box[] arms = new Box[5];
                int count = 0;
                arms[count++] = POST_BOX;
                for (int bit = 0; bit < 4; bit++) {
                    if ((orient & (1 << bit)) != 0) {
                        arms[count++] = ARM[bit];
                    }
                }
                return count == arms.length ? arms : java.util.Arrays.copyOf(arms, count);
            }
            case STAIR:
                return new Box[] {TREAD, turn(RISER, orient)};
            case PANEL:
                return new Box[] {turn(MOUNT, orient)};
            case CROSS:
                return CROSS_BOXES;
            default:
                return new Box[] {UNIT};
        }
    }

    /**
     * Whether the ray actually passes through the cell's own volume between the two distances the voxel
     * walk spent inside it. A miss means the walk has to keep going: a low slab leaves the air above it
     * open, a fence leaves the gaps between posts open.
     *
     * @param cellX the world block the cell sits at, which is where the unit box starts
     */
    public static boolean fills(byte shape, int cellX, int cellY, int cellZ, Vec3 eye, Vec3 dir, double from,
            double to) {
        if (shape == FULL) {
            return true;
        }
        for (Box box : boxes(shape)) {
            if (overlaps(box, cellX, cellY, cellZ, eye, dir, from, to)) {
                return true;
            }
        }
        return false;
    }

    private static boolean overlaps(Box box, int cellX, int cellY, int cellZ, Vec3 eye, Vec3 dir, double from,
            double to) {
        double enter = from;
        double leave = to;
        enter = Math.max(enter, axis(eye.x(), dir.x(), cellX + box.minX(), cellX + box.maxX(), from, to));
        leave = Math.min(leave, axisFar(eye.x(), dir.x(), cellX + box.minX(), cellX + box.maxX(), from, to));
        enter = Math.max(enter, axis(eye.y(), dir.y(), cellY + box.minY(), cellY + box.maxY(), from, to));
        leave = Math.min(leave, axisFar(eye.y(), dir.y(), cellY + box.minY(), cellY + box.maxY(), from, to));
        enter = Math.max(enter, axis(eye.z(), dir.z(), cellZ + box.minZ(), cellZ + box.maxZ(), from, to));
        leave = Math.min(leave, axisFar(eye.z(), dir.z(), cellZ + box.minZ(), cellZ + box.maxZ(), from, to));
        return enter <= leave;
    }

    /**
     * The distance where the ray enters this face pair, or the far end of the cell when the ray runs
     * parallel to it. Parallel is only possible inside the box, so the near side is the cell entry.
     */
    private static double axis(double origin, double direction, double low, double high, double from,
            double to) {
        if (direction == 0) {
            return origin >= low && origin <= high ? from : to + 1;
        }
        double near = (low - origin) / direction;
        double far = (high - origin) / direction;
        return Math.min(near, far);
    }

    private static double axisFar(double origin, double direction, double low, double high, double from,
            double to) {
        if (direction == 0) {
            return origin >= low && origin <= high ? to : from - 1;
        }
        double near = (low - origin) / direction;
        double far = (high - origin) / direction;
        return Math.max(near, far);
    }
}
