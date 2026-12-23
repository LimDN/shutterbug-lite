package dev.keri.shutterbug.hd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import org.junit.jupiter.api.Test;

class HdFilmTest {

    private static final HdFilm.Frame SMALL = new HdFilm.Frame(64, 2, 4, 56, 40, 50);

    @Test
    void onlySizesThatTileTheMapGridGetAFrame() {
        Layout layout = Layout.of("polaroid");
        assertNull(HdFilm.frame(layout, 12));
        assertNull(HdFilm.frame(layout, 7));
        assertEquals(2, HdFilm.frame(layout, 16).scale());
        assertEquals(3, HdFilm.frame(layout, 24).scale());
    }

    @Test
    void eightBlocksReproducesTheMapFrameAndBiggerSizesScaleIt() {
        Layout layout = Layout.of("polaroid");
        HdFilm.Frame map = HdFilm.frame(layout, 8);
        assertEquals(ShutterbugFilm.MAP_SIZE, map.size());
        assertEquals(layout.margin(), map.margin());
        assertEquals(layout.photoWidth(), map.photoWidth());
        assertEquals(layout.photoHeight(), map.photoHeight());
        assertEquals(layout.captionY(), map.captionY());

        HdFilm.Frame big = HdFilm.frame(layout, 16);
        assertEquals(256, big.size());
        assertEquals(layout.margin() * 2, big.margin());
        assertEquals(layout.photoWidth() * 2, big.photoWidth());
        assertEquals(layout.captionY() * 2, big.captionY());
    }

    @Test
    void framelessLayoutsAreNotCaptioned() {
        HdFilm.Frame plain = HdFilm.frame(Layout.of("plain"), 16);
        assertFalse(plain.captioned());
        assertEquals(-1, plain.captionY());
        assertEquals(0, plain.margin());
    }

    @Test
    void composePutsPaperAroundThePhoto() {
        int[] graded = flat(112, 104, 0x204060);
        int[] canvas = HdFilm.compose(graded, 112, 104, HdFilm.frame(Layout.of("polaroid"), 16));
        assertEquals(256 * 256, canvas.length);
        assertEquals(0xFF000000 | ShutterbugFilm.FRAME_RGB, canvas[0]);
        assertEquals(0xFF000000 | 0x204060, canvas[16 * 256 + 16]);
        assertEquals(0xFF000000 | 0x204060, canvas[(16 + 207) * 256 + (16 + 223)]);
        assertEquals(0xFF000000 | ShutterbugFilm.FRAME_RGB, canvas[255 * 256 + 255]);
    }

    /** The pressed-in top/left band and the raised bottom/right band, one texture pixel per map pixel. */
    @Test
    void frameSeamsScaleWithThePainting() {
        int[] canvas = HdFilm.compose(flat(112, 104, 0x204060), 112, 104, HdFilm.frame(Layout.of("polaroid"), 16));
        assertEquals(0xFF000000 | 0xCFC9BC, canvas[15 * 256 + 16]);
        assertEquals(0xFF000000 | 0xCFC9BC, canvas[14 * 256 + 16]);
        assertEquals(0xFF000000 | 0xFFFFFF, canvas[224 * 256 + 16]);
        assertEquals(0xFF000000 | 0xFFFFFF, canvas[225 * 256 + 16]);
        assertEquals(0xFF000000 | 0xFFFFFF, canvas[16 * 256 + 240]);
        assertEquals(0xFF000000 | 0xCFC9BC, canvas[16 * 256 + 15]);
    }

    @Test
    void composeTakesTheFirstSourcePixelOfEachSupersampledBlock() {
        int[] graded = new int[4 * 4];
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                graded[y * 4 + x] = (x * 16) << 16 | (y * 16) << 8;
            }
        }
        HdFilm.Frame frame = new HdFilm.Frame(2, 1, 0, 2, 2, -1);
        int[] canvas = HdFilm.compose(graded, 4, 4, frame);
        assertEquals(0x000000, canvas[0] & 0xFFFFFF);
        assertEquals(0x200000, canvas[1] & 0xFFFFFF);
        assertEquals(0x002000, canvas[2] & 0xFFFFFF);
        assertEquals(0x202000, canvas[3] & 0xFFFFFF);
    }

    @Test
    void aFramelessLayoutPrintsOnADarkBackboard() {
        int[] canvas = HdFilm.compose(flat(128, 128, 0x305070), 128, 128, HdFilm.frame(Layout.of("plain"), 8));
        assertEquals(0xFF305070, canvas[0]);
        assertEquals(0xFF305070, canvas[128 * 128 - 1]);
    }

    @Test
    void captionGlyphsBecomeScaleWideBlocks() {
        int[] canvas = new int[64 * 64];
        int written = HdFilm.bakeCaption(canvas, SMALL, barFont(), "X", 0x2B2B2B);
        assertEquals(8, written);
        for (int row = 0; row < 5; row++) {
            int at = (50 + row * 2) * 64 + 6;
            assertEquals(0xFF000000 | 0x2B2B2B, canvas[at]);
            assertEquals(0xFF000000 | 0x2B2B2B, canvas[at + 1]);
            assertEquals(0xFF000000 | 0x2B2B2B, canvas[at + 64]);
        }
        assertEquals(0, canvas[50 * 64 + 8]);
        assertEquals(0, canvas[60 * 64 + 6]);
    }

    @Test
    void captionsOnlyGoWhereTheFrameHasRoomForThem() {
        assertEquals(0, HdFilm.bakeCaption(new int[64 * 64],
                new HdFilm.Frame(64, 2, 4, 56, 40, -1), barFont(), "X", 0x2B2B2B));
        int[] canvas = new int[64 * 64];
        int written = HdFilm.bakeCaption(canvas, SMALL, barFont(), "XXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX", 0x2B2B2B);
        assertTrue(written > 0);
        assertFalse(written > 60);
    }

    @Test
    void unknownGlyphsStillTakeUpTheirGap() {
        HdFilm.Font blank = new HdFilm.Font() {

            @Override
            public int width(char ch) {
                return 0;
            }

            @Override
            public int height(char ch) {
                return 0;
            }

            @Override
            public boolean on(char ch, int x, int y) {
                return false;
            }
        };
        int[] canvas = new int[64 * 64];
        assertEquals(4, HdFilm.bakeCaption(canvas, SMALL, blank, "X", 0x2B2B2B));
    }

    @Test
    void inkStaysReadableOnBothEndsOfThePaper() {
        assertEquals(0x2B2B2B, HdFilm.inkFor(0xFFFFFF));
        assertEquals(0xF2F2F2, HdFilm.inkFor(0x101010));
        assertEquals(0xF2F2F2, HdFilm.inkFor(0x808080));
    }

    @Test
    void supersampleWidensTheRenderGridAndStaysClamped() {
        HdFilm.Frame frame = HdFilm.frame(Layout.of("polaroid"), 16);
        assertEquals(224, HdFilm.gridSize(frame, 1));
        assertEquals(448, HdFilm.gridSize(frame, 2));
        assertEquals(224, HdFilm.gridSize(frame, 0));
        assertEquals(896, HdFilm.gridSize(frame, 9));
    }

    /** A one pixel wide vertical bar, three map pixels tall, matching the vanilla font's footprint. */
    private static HdFilm.Font barFont() {
        return new HdFilm.Font() {

            @Override
            public int width(char ch) {
                return 3;
            }

            @Override
            public int height(char ch) {
                return 5;
            }

            @Override
            public boolean on(char ch, int x, int y) {
                return x == 0;
            }
        };
    }

    private static int[] flat(int width, int height, int rgb) {
        int[] out = new int[width * height];
        for (int i = 0; i < out.length; i++) {
            out[i] = rgb;
        }
        return out;
    }
}
