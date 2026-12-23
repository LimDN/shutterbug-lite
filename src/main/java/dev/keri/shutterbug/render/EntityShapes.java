package dev.keri.shutterbug.render;

/**
 * Splits an entity's bounding box into the cuboids the tracer draws: a head, a torso and a leg block.
 *
 * The ratios are the vanilla player's proportions (0.6 wide, 1.8 tall, head about a quarter of the height)
 * scaled onto whatever box the entity reports, so a creeper, a cow and a chicken all come out as figures
 * rather than as posts. Nothing here knows about entity types: a server has no model to read, and the shape
 * must stay reproducible from the four numbers {@code WorldCapture} hands it.
 */
public final class EntityShapes {

    /** Below this height a creature is one blob; a head and legs would only eat the silhouette. */
    private static final double MIN_TALL = 0.55;
    private static final double HEAD_RATIO = 0.72;
    private static final double HEAD_HEIGHT_CAP = 0.45;
    private static final double LEG_HEIGHT_RATIO = 0.42;
    private static final double LEG_WIDTH_RATIO = 0.86;

    private EntityShapes() {
    }

    /**
     * The palette entries for the three body blocks. One colour for all three is what a mob with no
     * declared parts gets; a player whose skin was read gets skin, shirt and trousers instead.
     */
    public record Parts(short head, short torso, short legs) {

        public static Parts single(short colour) {
            return new Parts(colour, colour, colour);
        }
    }

    /**
     * @param x the entity's own x, which is the centre of its box
     * @param y the feet: Bukkit reports an entity's position at the bottom of its bounding box
     * @param z the entity's own z
     * @param width the bounding box width, used for depth as well since vanilla boxes are square
     * @param height the bounding box height
     */
    public static void add(EntityBoxes.Builder boxes, short colour, double x, double y, double z, double width,
                           double height) {
        add(boxes, Parts.single(colour), x, y, z, width, height);
    }

    public static void add(EntityBoxes.Builder boxes, Parts parts, double x, double y, double z, double width,
                           double height) {
        double half = width * 0.5;
        if (width <= 0.0 || height < MIN_TALL) {
            boxes.add(parts.torso(), x - half, y, z - half, x + half, y + Math.max(0.08, height), z + half);
            return;
        }
        double headSide = Math.max(0.12, width * HEAD_RATIO) * 0.5;
        double headTop = y + height;
        double headBottom = headTop - Math.min(headSide * 2.0, height * HEAD_HEIGHT_CAP);
        boxes.add(parts.head(), x - headSide, headBottom, z - headSide, x + headSide, headTop, z + headSide);

        double legHalf = half * LEG_WIDTH_RATIO;
        double torsoBottom = y + height * LEG_HEIGHT_RATIO;
        if (torsoBottom - y < 0.12) {
            boxes.add(parts.torso(), x - half, y, z - half, x + half, headBottom, z + half);
            return;
        }
        boxes.add(parts.torso(), x - half, torsoBottom, z - half, x + half, headBottom, z + half);
        boxes.add(parts.legs(), x - legHalf, y, z - legHalf, x + legHalf, torsoBottom, z + legHalf);
    }
}
