package dev.keri.shutterbug.film;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import org.junit.jupiter.api.Test;

/**
 * The archive keeps the render grid and rebuilds the map canvas from it, so the two paths have to agree
 * down to the byte - otherwise a photo would look different after a restart than it did when it was shot.
 */
class GridArchiveTest {

    private static final byte BACK = 12;
    private static final byte DARK = 30;
    private static final byte LIGHT = 44;

    private static byte[] countingGrid(int width, int height) {
        byte[] grid = new byte[width * height];
        for (int i = 0; i < grid.length; i++) {
            grid[i] = (byte) (i % 100);
        }
        return grid;
    }

    @Test
    void grainOneExpandsToTheCanvasWithoutMovingAnything() {
        Layout layout = Layout.of("polaroid");
        byte[] grid = countingGrid(layout.photoWidth(), layout.photoHeight());
        byte[] canvas = ShutterbugFilm.expandGrid(grid, layout.photoWidth(), layout.photoHeight(), layout,
                BACK, DARK, LIGHT);
        assertEquals(ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE, canvas.length);
        for (int y = 0; y < layout.photoHeight(); y++) {
            for (int x = 0; x < layout.photoWidth(); x++) {
                assertEquals(grid[y * layout.photoWidth() + x],
                        canvas[(layout.margin() + y) * ShutterbugFilm.MAP_SIZE + layout.margin() + x],
                        "pixel " + x + "," + y);
            }
        }
    }

    @Test
    void coarserGrainsRepeatEachCellAcrossItsRegion() {
        Layout layout = Layout.of("polaroid");
        int width = layout.photoWidth() / 2;
        int height = layout.photoHeight() / 2;
        byte[] grid = countingGrid(width, height);
        byte[] canvas = ShutterbugFilm.expandGrid(grid, width, height, layout, BACK, DARK, LIGHT);
        for (int cell = 0; cell < width; cell++) {
            int first = canvas[layout.margin() * ShutterbugFilm.MAP_SIZE + layout.margin() + cell * 2];
            assertEquals(grid[cell], first);
            assertEquals(first, canvas[layout.margin() * ShutterbugFilm.MAP_SIZE + layout.margin() + cell * 2 + 1],
                    "the cell should cover two pixels");
        }
    }

    @Test
    void theFrameIsDrawnFromTheSameConstantsTheCanvasIs() {
        Layout layout = Layout.of("polaroid");
        int width = layout.photoWidth() / 4;
        byte[] canvas = ShutterbugFilm.expandGrid(countingGrid(width, layout.photoHeight() / 4), width,
                layout.photoHeight() / 4, layout, BACK, DARK, LIGHT);
        int right = layout.margin() + layout.photoWidth();
        int bottom = layout.margin() + layout.photoHeight();
        assertEquals(BACK, canvas[0]);
        assertEquals(DARK, canvas[(layout.margin() - 1) * ShutterbugFilm.MAP_SIZE + layout.margin()]);
        assertEquals(DARK, canvas[layout.margin() * ShutterbugFilm.MAP_SIZE + layout.margin() - 1]);
        assertEquals(LIGHT, canvas[bottom * ShutterbugFilm.MAP_SIZE + layout.margin()]);
        assertEquals(LIGHT, canvas[layout.margin() * ShutterbugFilm.MAP_SIZE + right]);
    }

    @Test
    void aFramelessLayoutFillsTheWholeCanvasWithCells() {
        Layout layout = Layout.of("plain");
        byte[] grid = countingGrid(layout.photoWidth() / 4, layout.photoHeight() / 4);
        byte[] canvas = ShutterbugFilm.expandGrid(grid, layout.photoWidth() / 4, layout.photoHeight() / 4, layout,
                BACK, DARK, LIGHT);
        assertEquals(grid[0], canvas[0]);
        assertEquals(grid[grid.length - 1], canvas[canvas.length - 1]);
    }

    @Test
    void samplingAnExpandedCanvasReturnsTheGridItCameFrom() {
        for (String style : new String[] {"polaroid", "plain", "slide"}) {
            Layout layout = Layout.of(style);
            for (int grain : new int[] {1, 2, 3}) {
                int width = Math.max(8, layout.photoWidth() / grain);
                int height = Math.max(8, layout.photoHeight() / grain);
                byte[] grid = countingGrid(width, height);
                byte[] canvas = ShutterbugFilm.expandGrid(grid, width, height, layout, BACK, DARK, LIGHT);
                assertArrayEquals(grid, ShutterbugFilm.sampleGrid(canvas, width, height, layout),
                        style + " at grain " + grain);
            }
        }
    }

    /**
     * The load-bearing equality: quantising the grid then expanding it must give the same 16 KiB buffer as
     * expanding the colours then quantising the canvas, because that is what lets the archive drop the
     * canvas. {@code MapPalette} is a static colour table, so this runs without a server. Only the
     * per-pixel path can claim it: error diffusion leans on already-decided neighbours, so {@code dither}
     * has its own test rather than sneaking in here.
     */
    @Test
    void quantisingEarlyAndExpandingLateLandOnTheSamePixels() {
        for (String style : new String[] {"polaroid", "plain", "slide"}) {
            Layout layout = Layout.of(style);
            for (int grain : new int[] {1, 2, 3}) {
                int width = Math.max(8, layout.photoWidth() / grain);
                int height = Math.max(8, layout.photoHeight() / grain);
                int[] graded = shading(width, height);
                byte[] throughCanvas = ShutterbugFilm.toMapPixels(ShutterbugFilm.compose(graded, width, height, layout));
                byte[] throughGrid = ShutterbugFilm.rebuild(ShutterbugFilm.quantizeGrid(graded, width, height, false),
                        width, height, layout);
                assertArrayEquals(throughCanvas, throughGrid, style + " at grain " + grain);
            }
        }
    }

    /** A raster with gradients and hard edges, so nearest-colour ties would show up on either path. */
    private static int[] shading(int width, int height) {
        int[] rgb = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = (x * 255) / Math.max(1, width - 1);
                int g = (y * 255) / Math.max(1, height - 1);
                int b = ((x + y) * 255) / Math.max(1, width + height - 2);
                if ((x / 7 + y / 11) % 2 == 0) {
                    r = 255 - r;
                }
                rgb[y * width + x] = r << 16 | g << 8 | b;
            }
        }
        return rgb;
    }
}
