package dev.keri.shutterbug.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import dev.keri.shutterbug.render.SceneRayTracer.Settings;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * The camera maths, checked against hand-computed pixels in scenes built out of nothing but a grid,
 * plus PNG dumps so a human can look at what the tracer actually produced.
 */
class SceneRayTracerTest {

    private static final int STONE = 0x7F7F7F;
    private static final int GRASS_TOP = 0x5D9E3C;
    private static final int GRASS_SIDE = 0x6B5031;
    private static final int GLASS = 0xBBD4E4;
    private static final int LAMP = 0xF2C14E;

    private static final class World {

        final PaletteTable palette = PaletteTable.empty();
        final short stone = palette.register(STONE, STONE, PaletteTable.OPAQUE, (byte) 0);
        final short grass = palette.register(GRASS_TOP, GRASS_SIDE, PaletteTable.OPAQUE, (byte) 0);
        final short glass = palette.register(GLASS, GLASS, PaletteTable.TINT, (byte) 0);
        final short lamp = palette.register(LAMP, LAMP, PaletteTable.OPAQUE, (byte) 15);
        final SceneGrid grid = new SceneGrid(0, 0, 0, 24, 24, 24);

        World() {
            /**
             * The tracer reads light from the air next to the face a ray came through, which is where the
             * game stores it: an opaque block's own sky light is 0. Empty cells therefore have to carry
             * daylight too, or a fixture lights every surface from nothing.
             */
            for (int x = 0; x < 24; x++) {
                for (int y = 0; y < 24; y++) {
                    for (int z = 0; z < 24; z++) {
                        grid.put(x, y, z, (short) 0, 0, 15);
                    }
                }
            }
        }

        void floor(short block, int light) {
            for (int x = 0; x < 24; x++) {
                for (int z = 0; z < 24; z++) {
                    grid.put(x, 7, z, block, 0, light);
                }
            }
        }

        void wall(short block, int atZ, int light) {
            for (int x = 0; x < 24; x++) {
                for (int y = 8; y < 24; y++) {
                    grid.put(x, y, atZ, block, 0, light);
                }
            }
        }

        void patch(short block, int x0, int x1, int y0, int y1, int atZ) {
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    grid.put(x, y, atZ, block, 0, 15);
                }
            }
        }

        /**
         * Marks a slab of the grid as sampled air carrying skylight, which is what a chunk snapshot gives
         * the tracer. An untouched cell reads skylight 0, and the creature tests below need to tell those
         * two situations apart.
         */
        void air(int zFrom, int zTo, int light) {
            for (int x = 0; x < 24; x++) {
                for (int y = 8; y < 24; y++) {
                    for (int z = zFrom; z <= zTo; z++) {
                        grid.put(x, y, z, (short) 0, 0, light);
                    }
                }
            }
        }

        /** A creature-shaped pile of boxes, in the same split the capture code produces. */
        EntityBoxes creature(short colour, double x, double y, double z, double width, double height) {
            EntityBoxes.Builder boxes = new EntityBoxes.Builder();
            EntityShapes.add(boxes, colour, x, y, z, width, height);
            return boxes.build();
        }
    }

    /** No moonlight, so the hand-computed pixels below stay the numbers they always were. */
    private static Settings settings(World world, Vec3 view, double daylight, double fogStrength, long dayTime) {
        return new Settings(32, 32, 60.0, 24.0, new Vec3(12.5, 9.5, 2.5), view, daylight, false, 0.0, 0.0, 0.35,
                fogStrength, dayTime, false, false);
    }

    private static int centre(SceneRayTracer.Result result) {
        return result.rgb[16 * 32 + 16];
    }

    private static int at(SceneRayTracer.Result result, int px, int py) {
        return result.rgb[py * 32 + px];
    }

    private static int channel(int rgb, int shift) {
        return (rgb >> shift) & 0xFF;
    }

    private static double luma(int rgb) {
        return 0.299 * channel(rgb, 16) + 0.587 * channel(rgb, 8) + 0.114 * channel(rgb, 0);
    }

    private static double meanLuma(int[] rgb) {
        double total = 0.0;
        for (int pixel : rgb) {
            total += luma(pixel);
        }
        return total / rgb.length;
    }

    private static int brightPixels(int[] rgb) {
        int count = 0;
        for (int pixel : rgb) {
            if (luma(pixel) > 60.0) {
                count++;
            }
        }
        return count;
    }

    @Test
    void opaqueWallBlocksTheSkyExactly() {
        World world = new World();
        world.floor(world.grass, 15);
        world.wall(world.stone, 18, 15);
        SceneRayTracer.Result result = new SceneRayTracer(world.grid, world.palette)
                .render(settings(world, new Vec3(0, 0, 1), 1.0, 0.0, 6000L));

        int pixel = centre(result);
        // stone 127 x the z-facing shade 0.88, fully lit, no fog, no shadow mixing
        assertEquals(112, channel(pixel, 16), 2);
        assertEquals(112, channel(pixel, 8), 2);
        assertEquals(112, channel(pixel, 0), 2);
        assertEquals(0, result.sky);
        assertEquals(32 * 32, result.hits);
    }

    @Test
    void tintedGlassColoursWhatItCoversWithoutStoppingTheRay() {
        World clear = new World();
        clear.floor(clear.grass, 15);
        clear.wall(clear.stone, 18, 15);
        SceneRayTracer.Result plain = new SceneRayTracer(clear.grid, clear.palette)
                .render(settings(clear, new Vec3(0, 0, 1), 1.0, 0.0, 6000L));

        World glazed = new World();
        glazed.floor(glazed.grass, 15);
        glazed.wall(glazed.stone, 18, 15);
        glazed.patch(glazed.glass, 8, 16, 8, 14, 12);
        SceneRayTracer.Result through = new SceneRayTracer(glazed.grid, glazed.palette)
                .render(settings(glazed, new Vec3(0, 0, 1), 1.0, 0.0, 6000L));

        int before = centre(plain);
        int after = centre(through);
        assertEquals(32 * 32, through.hits);
        assertEquals(0, through.sky);
        assertTrue(channel(after, 16) < channel(before, 16), "glass should darken: " + before + " -> " + after);
        assertTrue(channel(after, 0) > channel(after, 16), "glass is cool tinted: " + Integer.toHexString(after));
        assertTrue(luma(after) > luma(before) * 0.5, "the wall behind the glass must still be there");
    }

    @Test
    void lookingUpReachesTheSkyAndLookingDownDoesNot() {
        World world = new World();
        world.floor(world.grass, 15);
        SceneRayTracer.Result up = new SceneRayTracer(world.grid, world.palette)
                .render(settings(world, new Vec3(0, 0.85, 0.5), 1.0, 0.0, 6000L));
        SceneRayTracer.Result down = new SceneRayTracer(world.grid, world.palette)
                .render(settings(world, new Vec3(0, -0.85, 0.5), 1.0, 0.0, 6000L));
        assertTrue(up.sky > 32 * 20, "mostly sky: " + up.sky);
        assertEquals(0, down.sky);
        assertTrue(down.hits > 32 * 20, "mostly grass: " + down.hits);
        // grass seen from above: top colour, full shade
        int pixel = centre(down);
        assertEquals(channel(GRASS_TOP, 16), channel(pixel, 16), 6);
        assertTrue(channel(pixel, 8) > channel(pixel, 16), "grass is green: " + Integer.toHexString(pixel));
    }

    @Test
    void emissiveBlocksCarryThePictureAtNight() {
        World world = new World();
        world.floor(world.stone, 0);
        world.wall(world.stone, 18, 0);
        for (int y = 8; y < 17; y++) {
            world.grid.put(12, y, 18, world.lamp, 0, 0);
        }
        SceneRayTracer.Result result = new SceneRayTracer(world.grid, world.palette)
                .render(new Settings(32, 32, 60.0, 24.0, new Vec3(12.5, 9.5, 2.5), new Vec3(0, 0, 1), 0.0, false,
                        0.16, 0.0, 0.35, 0.0, 18000L, false, false));

        int lit = centre(result);
        int dark = at(result, 6, 16);
        assertTrue(luma(lit) > luma(dark) * 4.0, "lamp " + Integer.toHexString(lit) + " vs stone "
                + Integer.toHexString(dark));
        assertTrue(channel(lit, 16) > channel(lit, 0), "the lamp stays warm: " + Integer.toHexString(lit));
    }

    @Test
    void duskWarmsTheHorizonAndNightDarkensTheWholeSky() {
        World world = new World();
        world.floor(world.grass, 15);
        SceneRayTracer tracer = new SceneRayTracer(world.grid, world.palette);
        Vec3 nearHorizon = new Vec3(0, 0.12, 1);

        int noon = centre(tracer.render(settings(world, nearHorizon, 1.0, 0.0, 6000L)));
        int dusk = centre(tracer.render(settings(world, nearHorizon, 0.45, 0.0, 18000L)));
        assertTrue(channel(dusk, 16) > channel(dusk, 0), "dusk horizon is warm: " + Integer.toHexString(dusk));
        assertTrue(channel(noon, 0) > channel(noon, 16), "noon sky is blue: " + Integer.toHexString(noon));

        SceneRayTracer.Result day = tracer.render(settings(world, new Vec3(0, 0.9, 0.35), 1.0, 0.0, 6000L));
        SceneRayTracer.Result night = tracer.render(settings(world, new Vec3(0, 0.9, 0.35), 0.0, 0.0, 18000L));
        assertTrue(meanLuma(night.rgb) * 4.0 < meanLuma(day.rgb),
                "night sky is darker: " + meanLuma(night.rgb) + " vs " + meanLuma(day.rgb));
    }

    @Test
    void starsOnlyPierceADarkSky() {
        World world = new World();
        world.floor(world.grass, 15);
        SceneRayTracer tracer = new SceneRayTracer(world.grid, world.palette);
        Vec3 look = new Vec3(0, 0.9, 0.35);

        SceneRayTracer.Result plain = tracer.render(new Settings(32, 32, 60.0, 24.0, new Vec3(12.5, 9.5, 2.5), look,
                0.0, false, 0.16, 0.0, 0.35, 0.0, 18000L, false, false));
        SceneRayTracer.Result starred = tracer.render(new Settings(32, 32, 60.0, 24.0, new Vec3(12.5, 9.5, 2.5),
                look, 0.0, false, 0.16, 0.0, 0.35, 0.0, 18000L, false, true));
        assertEquals(0, brightPixels(plain.rgb), "no pins without the star field");
        assertTrue(brightPixels(starred.rgb) > 5, "a handful of stars: " + brightPixels(starred.rgb));

        SceneRayTracer.Result clear = tracer.render(settings(world, look, 1.0, 0.0, 6000L));
        SceneRayTracer.Result starredNoon = tracer.render(new Settings(32, 32, 60.0, 24.0,
                new Vec3(12.5, 9.5, 2.5), look, 1.0, false, 0.0, 0.0, 0.35, 0.0, 6000L, false, true));
        assertArrayEquals(clear.rgb, starredNoon.rgb, "daylight hides the stars");
    }

    /**
     * Midnight on the wire is daylight exactly zero, which zeroes {@code lit} and leaves every face of every
     * block at the ambient floor: the ground has no shading left to recover, only a flat plate. Moonlight is
     * what puts the faces back, and it has to do that without turning the sky into daytime.
     */
    @Test
    void moonlightPutsNightTerrainBackWithoutWakingTheSky() {
        World world = new World();
        world.floor(world.stone, 15);
        world.wall(world.stone, 18, 15);
        SceneRayTracer tracer = new SceneRayTracer(world.grid, world.palette);

        SceneRayTracer.Result moonless = tracer.render(night(0.0));
        SceneRayTracer.Result lit = tracer.render(night(0.6));
        assertEquals(32 * 32, moonless.hits);
        assertEquals(32 * 32, lit.hits);

        double flat = Math.abs(luma(at(moonless, 16, 31)) - luma(centre(moonless)));
        double lifted = Math.abs(luma(at(lit, 16, 31)) - luma(centre(lit)));
        assertTrue(flat < 2.0, "no moon, no faces: top " + Integer.toHexString(at(moonless, 16, 31))
                + " against side " + Integer.toHexString(centre(moonless)));
        assertTrue(lifted > 6.0, "a top face has to read brighter than a side again: " + lifted);
        assertTrue(luma(centre(lit)) > 55.0, "and both have to sit where the palette has steps: "
                + luma(centre(lit)));

        Vec3 up = new Vec3(0, 0.9, 0.35);
        assertEquals(tracer.skyRgb(night(0.0), up), tracer.skyRgb(night(0.6), up),
                "the sky stays night, or the stars have nothing dark to show against");
    }

    /** The floor fills the frame here, so every pixel of a {@code night} render is terrain. */
    private static Settings night(double moonlight) {
        return new Settings(32, 32, 60.0, 24.0, new Vec3(12.5, 9.5, 2.5), new Vec3(0, 0.06, 1.0), 0.0, false,
                0.16, moonlight, 0.35, 0.0, 18000L, false, false);
    }

    @Test
    void aCreatureStandsWhereTheWallBehindItWouldShow() {
        World world = new World();
        world.floor(world.grass, 15);
        world.wall(world.stone, 18, 15);
        world.air(9, 17, 15);
        Settings settings = settings(world, new Vec3(0, 0, 1), 1.0, 0.0, 6000L);
        SceneRayTracer.Result empty = new SceneRayTracer(world.grid, world.palette).render(settings);

        short hide = world.palette.register(0xB45C48, 0xA14F3E, PaletteTable.OPAQUE, (byte) 0);
        SceneRayTracer.Result shown = new SceneRayTracer(world.grid, world.palette,
                world.creature(hide, 12.5, 8.0, 14.0, 0.6, 1.8)).render(settings);

        assertEquals(32 * 32, empty.hits);
        assertEquals(empty.hits, shown.hits, "a box the ray lands on still counts as a surface");
        assertEquals(0, empty.actors);
        assertTrue(shown.actors > 4, "the figure should cover a real part of the frame: " + shown.actors);
        int wall = centre(empty);
        int body = centre(shown);
        assertEquals(112, channel(wall, 16), 2);
        assertNotEquals(wall, body);
        assertTrue(channel(body, 16) > channel(body, 0), "the creature reads warm against grey stone: "
                + Integer.toHexString(body));
    }

    @Test
    void aCreatureBehindAWallCannotBleedThrough() {
        World world = new World();
        world.floor(world.grass, 15);
        world.wall(world.stone, 18, 15);
        world.air(9, 17, 15);
        Settings settings = settings(world, new Vec3(0, 0, 1), 1.0, 0.0, 6000L);
        SceneRayTracer.Result empty = new SceneRayTracer(world.grid, world.palette).render(settings);

        short hide = world.palette.register(0xB45C48, 0xA14F3E, PaletteTable.OPAQUE, (byte) 0);
        SceneRayTracer.Result hidden = new SceneRayTracer(world.grid, world.palette,
                world.creature(hide, 12.5, 8.0, 20.0, 0.6, 1.8)).render(settings);

        assertArrayEquals(empty.rgb, hidden.rgb, "the wall is nearer than the box, so the box is not drawn");
        assertEquals(0, hidden.actors);
    }

    /**
     * The whole point of routing entities through {@code surface()}: a box face has to shade, light and dim
     * exactly like the block face it replaced, or the figures look pasted on. Same colour, same z-facing
     * face, same light, so the two pixels must come out the same number.
     */
    @Test
    void aCreatureFaceMatchesTheBlockFaceItReplaces() {
        World world = new World();
        world.floor(world.stone, 15);
        world.wall(world.stone, 18, 15);
        world.air(9, 17, 15);
        Settings settings = settings(world, new Vec3(0, 0, 1), 1.0, 0.0, 6000L);
        int wall = centre(new SceneRayTracer(world.grid, world.palette).render(settings));

        // One wide flat box, entered through its z face, filled with the light the wall cells carry.
        EntityBoxes.Builder boxes = new EntityBoxes.Builder();
        boxes.add(world.stone, 11.0, 8.0, 14.0, 14.0, 12.0, 14.4);
        int face = centre(new SceneRayTracer(world.grid, world.palette, boxes.build()).render(settings));

        assertEquals(wall, face, "an entity is lit and shaded by the scene, not by its own rules");
    }

    @Test
    void creaturesLiftWithTheMoonAndStayBuriedInTheDark() {
        World world = new World();
        world.floor(world.stone, 15);
        world.air(9, 17, 15);
        short hide = world.palette.register(0xB45C48, 0xA14F3E, PaletteTable.OPAQUE, (byte) 0);
        EntityBoxes open = world.creature(hide, 12.5, 8.0, 14.0, 0.6, 1.8);
        // A second world where the cell the ray enters through was sampled as unlit, the way a corridor is.
        World sealed = new World();
        sealed.floor(sealed.stone, 15);
        sealed.air(9, 17, 0);
        EntityBoxes buried = sealed.creature(
                sealed.palette.register(0xB45C48, 0xA14F3E, PaletteTable.OPAQUE, (byte) 0), 12.5, 8.0, 14.0, 0.6,
                1.8);

        int moonless = centre(new SceneRayTracer(world.grid, world.palette, open).render(midnight(0.0)));
        int sealedMoonless = centre(new SceneRayTracer(sealed.grid, sealed.palette, buried).render(midnight(0.0)));
        assertEquals(moonless, sealedMoonless, "with no light at all the two places agree");

        int outdoors = centre(new SceneRayTracer(world.grid, world.palette, open).render(midnight(0.6)));
        int indoors = centre(new SceneRayTracer(sealed.grid, sealed.palette, buried).render(midnight(0.6)));
        assertTrue(luma(outdoors) > luma(indoors) * 2.0,
                "moonlight reaches the figure under the sky and not the one in the dark: " + Integer.toHexString(
                        outdoors) + " against " + Integer.toHexString(indoors));
    }

    /** Midnight straight ahead, so the centre pixel is the chest of the figure rather than the sky over it. */
    private static Settings midnight(double moonlight) {
        return new Settings(32, 32, 60.0, 24.0, new Vec3(12.5, 9.5, 2.5), new Vec3(0, 0.0, 1.0), 0.0, false,
                0.16, moonlight, 0.35, 0.0, 18000L, false, false);
    }

    @Test
    void writesInspectablePreviews() throws IOException {
        World world = new World();
        world.floor(world.grass, 15);
        world.wall(world.stone, 18, 15);
        world.patch(world.glass, 8, 16, 8, 14, 12);
        for (int y = 8; y < 11; y++) {
            world.grid.put(4, y, 17, world.lamp, 0, 15);
            world.grid.put(20, y, 17, world.lamp, 0, 15);
        }
        SceneRayTracer.Result result = new SceneRayTracer(world.grid, world.palette)
                .render(new Settings(128, 128, 55.0, 24.0, new Vec3(12.5, 9.5, 2.5), new Vec3(0, 0.06, 1.0), 0.72,
                        false, 0.16, 0.34, 0.35, 0.55, 12500L, true, true));

        File folder = new File("build" + File.separator + "preview");
        folder.mkdirs();
        for (String style : new String[] {"polaroid", "plain", "slide"}) {
            Layout layout = Layout.of(style);
            int[] graded = ShutterbugFilm.grade(result.rgb, 128, 128, 1.06, 1.04, 0.06, 0.18);
            BufferedImage image = ShutterbugFilm.compose(graded, 128, 128, layout);
            byte[] pixels = ShutterbugFilm.toMapPixels(image);
            assertEquals(ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE, pixels.length);
            File target = new File(folder, "scene-" + style + ".png");
            assertTrue(ImageIO.write(ShutterbugFilm.previewPng(pixels), "png", target));
            assertTrue(target.length() > 512, "preview looks empty: " + target);
        }
    }

    @Test
    void gridKeepsLightOnBothChannels() {
        SceneGrid grid = new SceneGrid(0, 0, 0, 4, 4, 4);
        PaletteTable palette = PaletteTable.empty();
        short block = palette.register(0x112233, 0x445566, PaletteTable.OPAQUE, (byte) 7);
        grid.put(1, 2, 3, block, 7, 15);
        assertEquals(block, grid.blockAt(1, 2, 3));
        assertEquals(7, grid.blockLightAt(1, 2, 3));
        assertEquals(15, grid.skyLightAt(1, 2, 3));
        assertEquals(-1, grid.blockAt(9, 9, 9));
        assertEquals(0x11, palette.rgb(block, true) >> 16 & 0xFF);
        assertEquals(0x445566, palette.rgb(block, false));
        assertEquals(7, palette.emit(block));
    }

    @Test
    void snapshotFreezesTheTableForTheRenderThread() {
        PaletteTable live = PaletteTable.empty();
        short stone = live.register(STONE, STONE, PaletteTable.OPAQUE, (byte) 0);
        PaletteTable frozen = live.snapshot();
        live.register(0xFF00FF, 0xFF00FF, PaletteTable.OPAQUE, (byte) 12);
        assertEquals(2, frozen.size());
        assertEquals(3, live.size());
        assertEquals(STONE, frozen.rgb(stone));
    }
}
