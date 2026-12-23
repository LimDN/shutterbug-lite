package dev.keri.shutterbug.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

/**
 * The geometry of a cell that is not a whole cube: a ray that only passes through the empty part of the
 * cell must not be stopped by it, or a row of slabs photographs as a wall twice as tall as it is.
 */
class PartialBlocksTest {

    /** A ray along +x through the middle of the cell's depth, at the given height. */
    private static boolean stopsHeight(byte shape, double y) {
        return SceneShapes.fills(shape, 0, 0, 0, new Vec3(0, y, 0.5), new Vec3(1, 0, 0), 0, 1);
    }

    /** A ray along +x through the middle of the cell's height, at the given depth. */
    private static boolean stopsDepth(byte shape, double z) {
        return SceneShapes.fills(shape, 0, 0, 0, new Vec3(0, 0.5, z), new Vec3(1, 0, 0), 0, 1);
    }

    @Test
    void aFullCellStopsEverything() {
        assertTrue(stopsHeight(SceneShapes.FULL, 0.1));
        assertTrue(stopsHeight(SceneShapes.FULL, 0.9));
        assertTrue(stopsDepth(SceneShapes.FULL, 0.1));
    }

    @Test
    void aBottomSlabLeavesTheAirAboveItOpen() {
        assertTrue(stopsHeight(SceneShapes.BOTTOM, 0.25), "through the stone");
        assertFalse(stopsHeight(SceneShapes.BOTTOM, 0.75), "over the stone");
    }

    @Test
    void aTopSlabLeavesTheAirBelowItOpen() {
        assertFalse(stopsHeight(SceneShapes.TOP, 0.25));
        assertTrue(stopsHeight(SceneShapes.TOP, 0.75));
    }

    @Test
    void aCarpetIsOnlyItsOwnThickness() {
        assertTrue(stopsHeight(SceneShapes.SLIVER, 0.03));
        assertFalse(stopsHeight(SceneShapes.SLIVER, 0.2), "a carpet is not a metre of wool");
    }

    @Test
    void aFenceLeavesTheGapsBetweenPostsOpen() {
        assertTrue(stopsDepth(SceneShapes.POST, 0.5), "through the post");
        assertFalse(stopsDepth(SceneShapes.POST, 0.1), "past the side of the post");
        assertFalse(stopsDepth(SceneShapes.POST, 0.9));
    }

    /**
     * A stair is two boxes, and the tall half sits opposite the facing: facing north means the low side is
     * north, so a ray that only passes through the north half at head height is still looking at air.
     */
    @Test
    void aStairFillsItsTreadAndItsRiser() {
        assertTrue(stopsHeight(SceneShapes.stair(BlockFace.NORTH), 0.25), "the tread is stone");
        assertTrue(SceneShapes.fills(SceneShapes.stair(BlockFace.NORTH), 0, 0, 0, new Vec3(0, 0.75, 0.75),
                new Vec3(1, 0, 0), 0, 1), "the riser is stone");
        assertFalse(SceneShapes.fills(SceneShapes.stair(BlockFace.NORTH), 0, 0, 0, new Vec3(0, 0.75, 0.25),
                new Vec3(1, 0, 0), 0, 1), "the low half is open");
    }

    /** Facing east moves the tall half to the west side of the cell, which is what the block state means. */
    @Test
    void aStairTurnsWithItsFacing() {
        assertTrue(SceneShapes.fills(SceneShapes.stair(BlockFace.EAST), 0, 0, 0, new Vec3(0.25, 0.75, 0.5),
                new Vec3(0, 0, 1), 0, 1), "facing east leaves the west half tall");
        assertFalse(SceneShapes.fills(SceneShapes.stair(BlockFace.EAST), 0, 0, 0, new Vec3(0.75, 0.75, 0.5),
                new Vec3(0, 0, 1), 0, 1), "and the east half open");
        assertTrue(SceneShapes.fills(SceneShapes.stair(BlockFace.SOUTH), 0, 0, 0, new Vec3(0, 0.75, 0.25),
                new Vec3(1, 0, 0), 0, 1), "facing south puts the riser north");
    }

    /** A ladder hangs on the wall it faces away from, so the room in front of it stays see-through. */
    @Test
    void aPanelIsAFaceNotACube() {
        assertTrue(stopsDepth(SceneShapes.panel(BlockFace.NORTH), 0.97));
        assertFalse(stopsDepth(SceneShapes.panel(BlockFace.NORTH), 0.5), "a ladder is not a wall");
        assertFalse(stopsDepth(SceneShapes.panel(BlockFace.NORTH), 0.05), "the room side is air");
        byte west = SceneShapes.panel(BlockFace.WEST);
        assertTrue(SceneShapes.fills(west, 0, 0, 0, new Vec3(0.03, 0.5, 0.5), new Vec3(1, 0, 0), 0, 1),
                "a ladder facing west is mounted on the east wall");
    }

    /**
     * The arms reach out from the post towards a neighbour, which is the only part of a fence line a ray can
     * meet before it gets to the post itself: look along the row and an arm closes the gap, look the other way
     * and it does not.
     */
    @Test
    void aFenceGrowsAnArmPerConnection() {
        Vec3 eye = new Vec3(0.5, 0.5, 0.0);
        Vec3 south = new Vec3(0, 0, 1);
        assertFalse(SceneShapes.fills(SceneShapes.post(false, false, false, false), 0, 0, 0, eye, south,
                0.05, 0.3), "a lone post leaves the space in front of it open");
        assertTrue(SceneShapes.fills(SceneShapes.post(true, false, false, false), 0, 0, 0, eye, south,
                0.05, 0.3), "the arm towards the neighbour fills it");
        assertFalse(SceneShapes.fills(SceneShapes.post(true, false, false, false), 0, 0, 0,
                new Vec3(0.5, 0.5, 0.625), south, 0.05, 0.3), "and only on the side it grows from");
    }

    /** A carpet, a snow layer and a pressure plate are all the same shape at a different height. */
    @Test
    void aThinThingIsOnlyAsTallAsItIs() {
        assertTrue(stopsHeight(SceneShapes.height(2 / 8.0), 0.2), "two snow layers are a quarter of a block");
        assertFalse(stopsHeight(SceneShapes.height(2 / 8.0), 0.4));
        assertFalse(stopsHeight(SceneShapes.height(1 / 16.0), 0.2), "a carpet is not a metre of wool");
    }

    /** The cross a flower fills is two thin planes, so most of the cell around it stays open. */
    @Test
    void aFlowerFillsTwoPlanes() {
        assertTrue(SceneShapes.fills(SceneShapes.CROSS, 0, 0, 0, new Vec3(0, 0.3, 0.5), new Vec3(1, 0, 0), 0, 1),
                "through the middle of one plane");
        assertFalse(SceneShapes.fills(SceneShapes.CROSS, 0, 0, 0, new Vec3(0, 0.3, 0.02), new Vec3(1, 0, 0), 0, 1),
                "past the corner of the bed it grew in");
        assertFalse(SceneShapes.fills(SceneShapes.CROSS, 0, 0, 0, new Vec3(0, 0.9, 0.5), new Vec3(1, 0, 0), 0, 1),
                "over its head");
    }

    /** A packed byte still reads back as the shape it was built from, which is what the tracer branches on. */
    @Test
    void packingKeepsTheShapeReadable() {
        assertEquals(SceneShapes.STAIR, SceneShapes.shapeOf(SceneShapes.stair(BlockFace.EAST)));
        assertEquals(1, SceneShapes.orientOf(SceneShapes.stair(BlockFace.EAST)));
        assertEquals(SceneShapes.FULL, SceneShapes.shapeOf(SceneShapes.FULL));
        assertTrue(SceneShapes.fills(SceneShapes.FULL, 0, 0, 0, new Vec3(0, 0.5, 0.5), new Vec3(1, 0, 0), 0, 1));
    }
}
