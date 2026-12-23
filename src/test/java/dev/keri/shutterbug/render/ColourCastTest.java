package dev.keri.shutterbug.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The colour contract for a lit field: grass has to stay green rather than drift to the sky's blue-grey, and
 * a creature has to print in its own tint instead of the ambient floor. Both once failed for the same reason -
 * light was read from the solid cell, where the game stores none.
 */
class ColourCastTest {

    private static final int GRASS_TOP = 0x6EA83B;
    private static final int SLIME = 0x6BE34A;
    private static final int SKELETON = 0xC4C2BC;

    private static final class Field {

        final PaletteTable palette = PaletteTable.empty();
        final short grass = palette.register(GRASS_TOP, 0x5D7023, PaletteTable.OPAQUE, (byte) 0);
        final short slime = palette.register(SLIME, 0x5BC73E, PaletteTable.OPAQUE, (byte) 0);
        final short skeleton = palette.register(SKELETON, 0xA8A6A0, PaletteTable.OPAQUE, (byte) 0);
        final SceneGrid grid = new SceneGrid(0, 0, 0, 48, 24, 48);

        Field() {
            for (int x = 0; x < 48; x++) {
                for (int z = 0; z < 48; z++) {
                    for (int y = 0; y < 24; y++) {
                        /** A solid block carries no sky light of its own; the air above it does. */
                        grid.put(x, y, z, y == 7 ? grass : (short) 0, 0, y >= 7 ? 15 : 0);
                    }
                }
            }
        }

        SceneRayTracer.Result render(EntityBoxes boxes) {
            return new SceneRayTracer(grid, palette, boxes).render(new SceneRayTracer.Settings(64, 64, 30.0,
                    40.0, new Vec3(24, 8.4, 6), new Vec3(0, -0.12, 1).normalize(), 1.0, false,
                    0.16, 0.34, 0.35, 0.85, 6000L, false, false));
        }
    }

    @Test
    void nearbyGrassStaysGreenInsteadOfDriftingToTheSky() {
        int[] pixels = new Field().render(EntityBoxes.NONE).rgb;
        int near = pixels[(60 * 64) + 32];
        int r = (near >> 16) & 0xFF;
        int g = (near >> 8) & 0xFF;
        int b = near & 0xFF;
        assertEquals(0x6E, r, 4, "red channel of the grass top: " + Integer.toHexString(near));
        assertEquals(0xA8, g, 4, "green channel of the grass top: " + Integer.toHexString(near));
        assertTrue(g - b > 60, "grass has to read green, not blue-grey: " + Integer.toHexString(near));
    }

    /** The far half of the frame may haze, but it must not lose the hue it started with. */
    @Test
    void distanceHazesWithoutFlippingTheHue() {
        int[] pixels = new Field().render(EntityBoxes.NONE).rgb;
        int far = pixels[(20 * 64) + 32];
        assertTrue(((far >> 8) & 0xFF) >= (far & 0xFF), "haze stays green-leaning: " + Integer.toHexString(far));
    }

    @Test
    void aCreaturePrintsInItsOwnColour() {
        Field field = new Field();
        EntityBoxes.Builder boxes = new EntityBoxes.Builder();
        EntityShapes.add(boxes, field.slime, 22.0, 8.0, 14.0, 0.8, 0.8);
        EntityShapes.add(boxes, field.skeleton, 26.0, 8.0, 22.0, 0.9, 1.9);
        SceneRayTracer.Result actors = field.render(boxes.build());
        SceneRayTracer.Result bare = field.render(EntityBoxes.NONE);
        assertTrue(actors.actors > 150, "the creatures cover a real part of the frame: " + actors.actors);

        int green = 0;
        int pale = 0;
        for (int i = 0; i < actors.rgb.length; i++) {
            if (actors.rgb[i] == bare.rgb[i]) {
                continue;
            }
            int r = (actors.rgb[i] >> 16) & 0xFF;
            int g = (actors.rgb[i] >> 8) & 0xFF;
            int b = actors.rgb[i] & 0xFF;
            if (g > r && g > b) {
                green++;
            } else if (r > 120 && g > 120 && b > 120) {
                pale++;
            }
        }
        assertTrue(green > 40, "the slime stays green: " + green);
        assertTrue(pale > 40, "the skeleton stays pale: " + pale);
    }
}
