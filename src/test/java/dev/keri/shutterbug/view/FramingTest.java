package dev.keri.shutterbug.view;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.view.Framing.Dial;
import org.junit.jupiter.api.Test;

class FramingTest {

    private static final String[] TITLES = {"焦距", "曝光", "颗粒", "相框", "生物", "色彩"};

    private static Framing framing() {
        return Framing.of(
                TITLES,
                new double[] {70.0, 45.0, 26.0}, new String[] {"广角", "标准", "望远"},
                new double[] {0.82, 1.0, 1.32}, new String[] {"欠曝", "标准", "增亮"},
                new int[] {1, 2, 3}, new String[] {"清晰", "标准", "粗糙"},
                new String[] {"polaroid", "plain", "slide"}, new String[] {"白框", "无边", "幻灯"},
                Dial.FOCAL);
    }

    @Test
    void startsOnFocalWithTheMiddleTier() {
        Framing framing = framing();
        assertEquals(Dial.FOCAL, framing.dial());
        assertEquals(45.0, framing.fov(), 1.0E-6);
        assertEquals(1.0, framing.exposure(), 1.0E-6);
        assertEquals(1, framing.pixelSize());
        assertEquals("polaroid", framing.frame());
    }

    @Test
    void movementKeysWalkTheDialsAndWrapAround() {
        Framing framing = framing();
        framing.nextDial();
        assertEquals(Dial.LIGHT, framing.dial());
        framing.nextDial();
        assertEquals(Dial.GRAIN, framing.dial());
        framing.nextDial();
        assertEquals(Dial.FRAME, framing.dial());
        framing.nextDial();
        assertEquals(Dial.ENTITIES, framing.dial());
        framing.nextDial();
        assertEquals(Dial.COLOUR, framing.dial());
        framing.nextDial();
        assertEquals(Dial.FOCAL, framing.dial());
        framing.previousDial();
        assertEquals(Dial.COLOUR, framing.dial());
    }

    @Test
    void leftClickOnlyMovesTheLitDial() {
        Framing framing = framing();
        framing.step();
        assertEquals(26.0, framing.fov(), 1.0E-6);
        framing.step();
        assertEquals(70.0, framing.fov(), 1.0E-6);
        assertEquals(1.0, framing.exposure(), 1.0E-6);
        assertEquals(1, framing.pixelSize());
        assertEquals("polaroid", framing.frame());
    }

    @Test
    void frameDialCarriesStyleIds() {
        Framing framing = framing();
        framing.nextDial();
        framing.nextDial();
        framing.nextDial();
        assertEquals(Dial.FRAME, framing.dial());
        framing.step();
        assertEquals("plain", framing.frame());
        framing.step();
        assertEquals("slide", framing.frame());
        framing.stepBack();
        assertEquals("plain", framing.frame());
    }

    @Test
    void entitiesDialTogglesTheCreaturePass() {
        CameraSpec base = new CameraSpec("SPYGLASS", 30.0, 1, 64, 4, 16, "polaroid");
        Framing framing = framing();
        assertTrue(framing.entities(), "the plain factory opens with creatures in frame");
        assertTrue(framing.apply(base).entities());

        framing.nextDial();
        framing.nextDial();
        framing.nextDial();
        framing.nextDial();
        assertEquals(Dial.ENTITIES, framing.dial());
        framing.step();
        assertEquals(false, framing.entities());
        assertEquals(false, framing.apply(base).entities());
        assertEquals("生物", framing.lit().title());
    }

    @Test
    void creaturesCanStartOutOfFrame() {
        Framing off = Framing.of(TITLES, new double[] {45.0}, new String[0], new double[] {1.0}, new String[0],
                new int[] {1}, new String[0], new String[] {"polaroid"}, new String[0],
                new double[] {0.0, 1.0}, new String[] {"空镜", "入镜"}, 0.0, Dial.FOCAL);
        assertEquals(false, off.entities());
        assertEquals("空镜", off.track(Dial.ENTITIES).describe());
        for (int i = 0; i < Dial.ENTITIES.ordinal(); i++) {
            off.nextDial();
        }
        assertEquals(Dial.ENTITIES, off.dial());
        off.step();
        assertEquals(true, off.entities());
        assertEquals("入镜", off.track(Dial.ENTITIES).describe());
    }

    @Test
    void pointersRoundTripThroughTheCamera() {
        Framing framing = framing();
        framing.nextDial();
        framing.step();
        framing.nextDial();
        framing.step();
        framing.nextDial();
        framing.step();
        framing.nextDial();
        framing.step();
        int[] saved = framing.positions();
        assertEquals(Dial.values().length, saved.length);

        Framing reopened = framing();
        reopened.seek(saved);
        assertEquals(framing.fov(), reopened.fov(), 1.0E-6);
        assertEquals(framing.frame(), reopened.frame());
        assertEquals(framing.entities(), reopened.entities());
        assertArrayEquals(saved, reopened.positions());
    }

    @Test
    void dialValuesFoldOntoTheCamera() {
        CameraSpec base = new CameraSpec("SPYGLASS", 30.0, 1, 64, 4, 16, "polaroid");
        Framing framing = framing();
        framing.nextDial();
        framing.step();
        CameraSpec shot = framing.apply(base);
        assertEquals(1.32, shot.exposure(), 1.0E-6);
        assertEquals(45.0, shot.fov(), 1.0E-6);
        assertEquals(64, shot.reach());
        assertEquals("polaroid", shot.frame());
    }

    /**
     * The bar carries the dial the movement keys are on and nothing else, which is what keeps the line on
     * the screen once the wording is English.
     */
    @Test
    void onlyTheLitDialIsShown() {
        Framing framing = framing();
        assertEquals("焦距", framing.lit().title());
        assertEquals("标准", framing.lit().describe());
        framing.nextDial();
        assertEquals("曝光", framing.lit().title());
        assertEquals("标准", framing.lit().describe());
        framing.nextDial();
        framing.nextDial();
        framing.nextDial();
        assertEquals("生物", framing.lit().title());
    }

    @Test
    void labelsFallBackToNumbers() {
        Framing bare = Framing.of(TITLES, new double[] {50.0, 20.0}, new String[0], new double[] {1.0}, new String[0],
                new int[] {2}, new String[0], new String[] {"plain"}, new String[0], Dial.FOCAL);
        assertEquals("20", bare.lit().describe());
        bare.nextDial();
        assertEquals("1", bare.lit().describe());
        bare.nextDial();
        assertEquals("2", bare.lit().describe());
        bare.nextDial();
        assertEquals("plain", bare.lit().describe());
    }

    @Test
    void theColourDialOpensWhereConfiguredAndFoldsOntoTheCamera() {
        Framing colour = Framing.of(TITLES, new double[] {45.0}, new String[0], new double[] {1.0},
                new String[0], new int[] {1}, new String[0], new String[] {"polaroid"}, new String[0],
                new double[] {0.0, 1.0}, new String[0], 1.0,
                new double[] {0.0, 1.0}, new String[] {"黑白", "彩色"}, 1.0, Dial.FOCAL);
        assertTrue(colour.colour(), "a fresh camera comes out in colour");
        assertEquals("彩色", colour.track(Dial.COLOUR).describe());
        for (int i = 0; i < Dial.COLOUR.ordinal(); i++) {
            colour.nextDial();
        }
        colour.step();
        assertEquals(false, colour.colour(), "one turn takes it to black and white");
        assertEquals("黑白", colour.track(Dial.COLOUR).describe());
        assertEquals(false, colour.apply(new CameraSpec("SPYGLASS", 30.0, 1, 64, 4, 16, "polaroid")).colour());
        assertEquals(true, colour.apply(new CameraSpec("SPYGLASS", 30.0, 1, 64, 4, 16, "polaroid"))
                .with("colour", true).colour(), "the dial can be turned back on");
    }
}
