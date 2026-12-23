package dev.keri.shutterbug.render;

/**
 * Axis-aligned cuboids standing in for the entities in frame, in world space.
 *
 * A server never sees a client model, so a mob is drawn as the few boxes its bounding box splits into
 * (see {@link EntityShapes}). Colouring goes through the same {@link PaletteTable} the blocks use, which is
 * what lets an entity pick up the scene's face shading, light levels, fog and tinted glass for free.
 */
public final class EntityBoxes {

    /** The empty list every render falls back to when the camera was told to leave creatures out. */
    public static final EntityBoxes NONE = new EntityBoxes(new short[0], new double[0], new double[0]);

    public final short[] index;
    /** Three coordinates per box, so a hot loop reads one array instead of a list of records. */
    public final double[] min;
    public final double[] max;

    private EntityBoxes(short[] index, double[] min, double[] max) {
        this.index = index;
        this.min = min;
        this.max = max;
    }

    public int size() {
        return index.length;
    }

    public boolean isEmpty() {
        return index.length == 0;
    }

    public static final class Builder {

        private short[] index = new short[16];
        private double[] min = new double[48];
        private double[] max = new double[48];
        private int size;

        public void add(short colour, double minX, double minY, double minZ, double maxX, double maxY,
                        double maxZ) {
            if (maxX <= minX || maxY <= minY || maxZ <= minZ) {
                return;
            }
            if (size == index.length) {
                int grown = size * 2;
                index = java.util.Arrays.copyOf(index, grown);
                min = java.util.Arrays.copyOf(min, grown * 3);
                max = java.util.Arrays.copyOf(max, grown * 3);
            }
            index[size] = colour;
            int at = size * 3;
            min[at] = minX;
            min[at + 1] = minY;
            min[at + 2] = minZ;
            max[at] = maxX;
            max[at + 1] = maxY;
            max[at + 2] = maxZ;
            size++;
        }

        public EntityBoxes build() {
            return new EntityBoxes(java.util.Arrays.copyOf(index, size),
                    java.util.Arrays.copyOf(min, size * 3), java.util.Arrays.copyOf(max, size * 3));
        }
    }
}
