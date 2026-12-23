package dev.keri.shutterbug.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The stand-in bodies the camera draws for creatures. What matters on a 128 x 128 map is that a figure reads
 * as a figure: something on top, something below it, and nothing reaching outside the real hit box.
 */
class EntityShapesTest {

    private static EntityBoxes shape(double width, double height) {
        EntityBoxes.Builder boxes = new EntityBoxes.Builder();
        EntityShapes.add(boxes, (short) 1, 0.0, 0.0, 0.0, width, height);
        return boxes.build();
    }

    private static double lo(EntityBoxes boxes, int at, int axis) {
        return boxes.min[at * 3 + axis];
    }

    private static double hi(EntityBoxes boxes, int at, int axis) {
        return boxes.max[at * 3 + axis];
    }

    /** Sorted by height, because that is the order the body parts come back in. */
    private static int[] byTop(EntityBoxes boxes) {
        Integer[] order = new Integer[boxes.size()];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Double.compare(hi(boxes, b, 1), hi(boxes, a, 1)));
        int[] out = new int[order.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = order[i];
        }
        return out;
    }

    @Test
    void aPlayerSplitsIntoHeadTorsoAndLegs() {
        EntityBoxes boxes = shape(0.6, 1.8);
        assertEquals(3, boxes.size());
        for (int i = 0; i < boxes.size(); i++) {
            assertTrue(hi(boxes, i, 0) > lo(boxes, i, 0), "x span collapsed");
            assertTrue(hi(boxes, i, 1) > lo(boxes, i, 1), "y span collapsed");
            assertTrue(hi(boxes, i, 2) > lo(boxes, i, 2), "z span collapsed");
        }

        int[] order = byTop(boxes);
        int head = order[0];
        int torso = order[1];
        int legs = order[2];
        assertEquals(1.8, hi(boxes, head, 1), 1.0E-6);
        assertEquals(0.0, lo(boxes, legs, 1), 1.0E-6);
        assertEquals(hi(boxes, torso, 1), lo(boxes, head, 1), 1.0E-6);
        assertEquals(lo(boxes, torso, 1), hi(boxes, legs, 1), 1.0E-6);

        double headSpan = hi(boxes, head, 0) - lo(boxes, head, 0);
        double torsoSpan = hi(boxes, torso, 0) - lo(boxes, torso, 0);
        double legSpan = hi(boxes, legs, 0) - lo(boxes, legs, 0);
        assertTrue(headSpan < torsoSpan, "a narrower head than shoulders: " + headSpan + " " + torsoSpan);
        assertTrue(legSpan < torsoSpan, "legs tucked under the body: " + legSpan + " " + torsoSpan);
        assertTrue(headSpan > 0.3, "but a head that still shows up on the map: " + headSpan);
    }

    @Test
    void nothingLeaksOutsideTheRealHitBox() {
        double[][] sizes = {{0.6, 1.8}, {0.9, 1.4}, {1.4, 1.6}, {0.4, 0.7}, {0.2, 1.0}};
        for (double[] size : sizes) {
            EntityBoxes boxes = shape(size[0], size[1]);
            assertTrue(boxes.size() > 0, "no body at all for " + size[0] + " x " + size[1]);
            for (int i = 0; i < boxes.size(); i++) {
                assertTrue(lo(boxes, i, 0) >= -size[0] * 0.5 - 1.0E-6, "x overshoot");
                assertTrue(hi(boxes, i, 0) <= size[0] * 0.5 + 1.0E-6, "x overshoot");
                assertTrue(lo(boxes, i, 1) >= -1.0E-6, "below the feet");
                assertTrue(hi(boxes, i, 1) <= size[1] + 1.0E-6, "above the crown");
                assertTrue(lo(boxes, i, 2) >= -size[0] * 0.5 - 1.0E-6, "z overshoot");
                assertTrue(hi(boxes, i, 2) <= size[0] * 0.5 + 1.0E-6, "z overshoot");
            }
        }
    }

    @Test
    void aFlatCreatureStaysOneBlob() {
        EntityBoxes chicken = shape(0.4, 0.7);
        assertTrue(chicken.size() >= 1);
        EntityBoxes silverfish = shape(0.4, 0.3);
        assertEquals(1, silverfish.size());
        assertEquals(0.3, hi(silverfish, 0, 1) - lo(silverfish, 0, 1), 1.0E-6);
    }

    /** A 0.05 tall armour-stand-like box would vanish under a single map pixel, so it gets a minimum height. */
    @Test
    void aTooShortThingStillPunchesAPixel() {
        EntityBoxes boxes = shape(0.5, 0.02);
        assertEquals(1, boxes.size());
        assertEquals(0.08, hi(boxes, 0, 1) - lo(boxes, 0, 1), 1.0E-6);
    }

    @Test
    void aZeroWidthThingDrawsNothing() {
        assertEquals(0, shape(0.0, 1.8).size());
        assertTrue(EntityBoxes.NONE.isEmpty());
        assertEquals(0, EntityBoxes.NONE.size());
    }
}
