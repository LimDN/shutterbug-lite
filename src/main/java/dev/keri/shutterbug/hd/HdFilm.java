package dev.keri.shutterbug.hd;

import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import java.util.Arrays;

/**
 * The same instant photo, lifted onto a texture that is not capped at 128 pixels.
 * Plain arithmetic on int arrays, so the framing can be checked without a running server.
 */
public final class HdFilm {

    /** One map pixel wide, which is what a 8x8 block painting reproduces exactly. */
    public static final int MAP_GRID = ShutterbugFilm.MAP_SIZE;

    private HdFilm() {
    }

    /**
     * A {@link Layout} scaled up to a painting texture. Painting textures are {@code blocks * 16}
     * pixels, and the map grid is 128, so an integer scale factor keeps every frame seam crisp.
     */
    public record Frame(int size, int scale, int margin, int photoWidth, int photoHeight, int captionY) {

        public boolean captioned() {
            return captionY > 0;
        }
    }

    /** The map font, seen as pixels so this class stays free of Bukkit. */
    public interface Font {

        int width(char ch);

        int height(char ch);

        boolean on(char ch, int x, int y);
    }

    /**
     * @param blocks the painting's edge in blocks, which is also its texture edge divided by 16
     * @return the frame geometry, or {@code null} when the size is not a whole multiple of the map grid
     */
    public static Frame frame(Layout layout, int blocks) {
        int texture = blocks * 16;
        if (blocks < 8 || texture % MAP_GRID != 0) {
            return null;
        }
        int scale = texture / MAP_GRID;
        return new Frame(texture, scale, layout.margin() * scale, layout.photoWidth() * scale,
                layout.photoHeight() * scale, layout.captionY() < 0 ? -1 : layout.captionY() * scale);
    }

    /**
     * Nearest-neighbour blit of a graded raster into the frame. The source may be larger than the
     * destination, which is how supersampled renders get averaged down without a resampler.
     */
    public static int[] compose(int[] graded, int gridWidth, int gridHeight, Frame frame) {
        int[] canvas = new int[frame.size() * frame.size()];
        int paper = 0xFF000000 | ShutterbugFilm.FRAME_RGB;
        int back = frame.captioned() ? paper : 0xFF000000 | ShutterbugFilm.BACK_RGB;
        Arrays.fill(canvas, back);
        if (frame.margin() > 0) {
            seams(canvas, frame);
        }
        for (int py = 0; py < frame.photoHeight(); py++) {
            int sourceY = Math.min(gridHeight - 1, py * gridHeight / frame.photoHeight());
            int row = (frame.margin() + py) * frame.size();
            for (int px = 0; px < frame.photoWidth(); px++) {
                int sourceX = Math.min(gridWidth - 1, px * gridWidth / frame.photoWidth());
                canvas[row + frame.margin() + px] = 0xFF000000 | (graded[sourceY * gridWidth + sourceX] & 0xFFFFFF);
            }
        }
        return canvas;
    }

    /** The pressed-in top/left edge and the raised bottom/right edge, scaled with the frame. */
    private static void seams(int[] canvas, Frame frame) {
        int right = frame.margin() + frame.photoWidth();
        int bottom = frame.margin() + frame.photoHeight();
        int dark = 0xFF000000 | 0xCFC9BC;
        int light = 0xFF000000 | 0xFFFFFF;
        for (int band = 1; band <= frame.scale(); band++) {
            for (int x = frame.margin(); x < right; x++) {
                canvas[(frame.margin() - band) * frame.size() + x] = dark;
                canvas[(bottom + band - 1) * frame.size() + x] = light;
            }
            for (int y = frame.margin(); y < bottom + frame.scale() - 1; y++) {
                canvas[y * frame.size() + frame.margin() - band] = dark;
                canvas[y * frame.size() + right + band - 1] = light;
            }
        }
    }

    /**
     * Burns the ASCII caption into the frame at the map font's proportions, one map pixel per
     * {@code scale} texture pixels, so the HD print and the 128 pixel photo letter the same line.
     *
     * @return how many texture pixels of width the caption used
     */
    public static int bakeCaption(int[] canvas, Frame frame, Font font, String text, int colourRgb) {
        if (!frame.captioned() || text == null || text.isEmpty()) {
            return 0;
        }
        int step = frame.scale();
        int ink = 0xFF000000 | (colourRgb & 0xFFFFFF);
        int cursor = frame.margin() + step;
        int limit = frame.size() - step;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            int width = font.width(ch);
            int height = font.height(ch);
            if (width <= 0 || height <= 0) {
                cursor += 2 * step;
                continue;
            }
            for (int gx = 0; gx < width; gx++) {
                for (int gy = 0; gy < height; gy++) {
                    if (font.on(ch, gx, gy)) {
                        block(canvas, frame.size(), cursor + gx * step, frame.captionY() + gy * step, step, ink);
                    }
                }
            }
            cursor += (width + 1) * step;
            if (cursor > limit) {
                break;
            }
        }
        return Math.min(cursor, frame.size()) - frame.margin() - step;
    }

    private static void block(int[] canvas, int size, int x, int y, int step, int argb) {
        for (int dy = 0; dy < step; dy++) {
            int row = (y + dy) * size;
            if (row < 0 || row >= canvas.length) {
                continue;
            }
            for (int dx = 0; dx < step; dx++) {
                int at = row + x + dx;
                if (x >= 0 && at >= 0 && at < canvas.length) {
                    canvas[at] = argb;
                }
            }
        }
    }

    /** The colour a caption should be printed in, judged from the paper underneath it. */
    public static int inkFor(int background) {
        double luminance = 0.299 * ((background >> 16) & 0xFF) + 0.587 * ((background >> 8) & 0xFF)
                + 0.114 * (background & 0xFF);
        return luminance > 140 ? 0x2B2B2B : 0xF2F2F2;
    }

    /** @return the pixels per side that a render should use to fill this frame without softening */
    public static int gridSize(Frame frame, int supersample) {
        return Math.max(8, frame.photoWidth() * Math.max(1, Math.min(4, supersample)));
    }
}
