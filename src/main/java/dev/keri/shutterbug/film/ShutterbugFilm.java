package dev.keri.shutterbug.film;

import java.awt.Color;
import java.awt.image.BufferedImage;
import org.bukkit.map.MapPalette;

/** Turns the raw camera raster into a 128x128 instant photo, then into map pixels. */
public final class ShutterbugFilm {

    public static final int MAP_SIZE = 128;
    public static final int FRAME_RGB = 0xF1EDE3;
    /**
     * The backdrop behind a photo with no white border. It is deliberately a neutral warm grey: the map
     * palette's darkest entries lean blue, and anything close to the void colour reads as the vanilla map
     * background bleeding through rather than as shadow.
     */
    public static final int BACK_RGB = 0x2E2C28;
    private static final double HIGHLIGHT_KNEE = 0.72;
    private static final double AUTO_MIN = 0.62;
    private static final double AUTO_MAX = 1.6;

    private ShutterbugFilm() {
    }

    /** Blank rows left above and below the burned caption inside the 16 pixel strip under the photo. */
    public static final int CAPTION_INSET = 3;

    public record Layout(int margin, int photoWidth, int photoHeight, int captionY) {

        public static Layout of(String style) {
            return switch (style == null ? "polaroid" : style.toLowerCase()) {
                case "plain" -> new Layout(0, MAP_SIZE, MAP_SIZE, -1);
                case "slide" -> new Layout(6, MAP_SIZE - 12, MAP_SIZE - 12, -1);
                default -> new Layout(8, MAP_SIZE - 16, MAP_SIZE - 24, 8 + MAP_SIZE - 24 + CAPTION_INSET);
            };
        }
    }

    /**
     * Exposure, colour cast, corner falloff, and a shoulder on the highlights.
     *
     * The shoulder is not decoration. The 128 colour palette is not spread evenly over the range: a neutral
     * ramp gets twelve steps below luminance 64, sixteen between 64 and 127, ten between 128 and 191 and only
     * five in the last stretch up to 255. A straight multiply therefore pushes every bright pixel into those
     * last five and a sunlit wall turns into one flat plate, while the shoulder keeps the pixels in the order
     * {@link #quantizeGrid} has to work with. {@link #autoExposure} moves the bulk of the histogram into the
     * dense part of that range before any of this happens.
     */
    public static int[] grade(int[] rgb, int width, int height, double exposure, double saturation,
                              double warmShift, double vignette) {
        int[] out = new int[rgb.length];
        double cx = (width - 1) * 0.5;
        double cy = (height - 1) * 0.5;
        double radius = Math.sqrt(cx * cx + cy * cy);
        for (int py = 0; py < height; py++) {
            for (int px = 0; px < width; px++) {
                int at = py * width + px;
                int source = rgb[at];
                double r = ((source >> 16) & 0xFF) / 255.0;
                double g = ((source >> 8) & 0xFF) / 255.0;
                double b = (source & 0xFF) / 255.0;

                double lum = 0.299 * r + 0.587 * g + 0.114 * b;
                r = lum + (r - lum) * saturation;
                g = lum + (g - lum) * saturation;
                b = lum + (b - lum) * saturation;

                r = rollOff(r * exposure + warmShift * 0.10);
                g = rollOff(g * exposure + warmShift * 0.02);
                b = rollOff(b * exposure - warmShift * 0.09);

                if (vignette > 0.0) {
                    double dx = (px - cx) / radius;
                    double dy = (py - cy) / radius;
                    double dist = Math.sqrt(dx * dx + dy * dy);
                    r *= 1.0 - vignette * dist * dist;
                    g *= 1.0 - vignette * dist * dist;
                    b *= 1.0 - vignette * dist * dist * 0.85;
                }

                out[at] = clamp255(r * 255.0) << 16 | clamp255(g * 255.0) << 8 | clamp255(b * 255.0);
            }
        }
        return out;
    }

    /** Above the knee each stop buys less than the one before, so highlights stay in order instead of clipping. */
    private static double rollOff(double value) {
        if (value <= HIGHLIGHT_KNEE) {
            return value;
        }
        double span = 1.0 - HIGHLIGHT_KNEE;
        return HIGHLIGHT_KNEE + span * Math.tanh((value - HIGHLIGHT_KNEE) / span);
    }

    /**
     * The multiplier that puts a frame's median luminance where the palette can still tell its steps apart.
     *
     * Against the live palette a neutral ramp reads as fourteen shades once it is pulled down to two thirds,
     * where the same ramp left alone shows ten, and a night scene lifted by half shows twenty-five shades
     * instead of sixteen. The meter covers the whole frame, sky included, and that is the point: metering only
     * the surfaces leaves a noon field and its sky sitting in the five-step top of the palette, which measured
     * twenty-seven distinct colours on a real capture against forty-six this way. The clamp bounds the extremes
     * so a wall filling an otherwise empty chunk is not brightened into paste.
     */
    public static double autoExposure(int[] rgb, double targetLuma) {
        int[] histogram = new int[256];
        for (int pixel : rgb) {
            int lum = (int) Math.round(0.299 * ((pixel >> 16) & 0xFF) + 0.587 * ((pixel >> 8) & 0xFF)
                    + 0.114 * (pixel & 0xFF));
            histogram[Math.min(255, Math.max(0, lum))]++;
        }
        int wanted = Math.max(1, (rgb.length + 1) / 2);
        int seen = 0;
        int median = 1;
        for (int bin = 0; bin < 256; bin++) {
            seen += histogram[bin];
            if (seen >= wanted) {
                median = Math.max(1, bin);
                break;
            }
        }
        return Math.min(AUTO_MAX, Math.max(AUTO_MIN, targetLuma / median));
    }

    public static BufferedImage compose(int[] graded, int gridWidth, int gridHeight, Layout layout) {
        BufferedImage canvas = new BufferedImage(MAP_SIZE, MAP_SIZE, BufferedImage.TYPE_INT_RGB);
        canvas.setRGB(0, 0, MAP_SIZE, MAP_SIZE, flat(layout.captionY() > 0 ? FRAME_RGB : BACK_RGB), 0, MAP_SIZE);
        if (layout.margin() > 0) {
            drawFrameShadow(canvas, layout);
        }
        for (int py = 0; py < layout.photoHeight(); py++) {
            int sourceY = Math.min(gridHeight - 1, py * gridHeight / layout.photoHeight());
            for (int px = 0; px < layout.photoWidth(); px++) {
                int sourceX = Math.min(gridWidth - 1, px * gridWidth / layout.photoWidth());
                canvas.setRGB(layout.margin() + px, layout.margin() + py, graded[sourceY * gridWidth + sourceX]);
            }
        }
        return canvas;
    }

    private static void drawFrameShadow(BufferedImage canvas, Layout layout) {
        int right = layout.margin() + layout.photoWidth();
        int bottom = layout.margin() + layout.photoHeight();
        for (int x = layout.margin(); x < right; x++) {
            canvas.setRGB(x, layout.margin() - 1, 0xCFC9BC);
        }
        for (int y = layout.margin(); y < bottom; y++) {
            canvas.setRGB(layout.margin() - 1, y, 0xCFC9BC);
        }
        for (int x = layout.margin(); x < right; x++) {
            canvas.setRGB(x, bottom, 0xFFFFFF);
        }
        for (int y = layout.margin(); y < bottom; y++) {
            canvas.setRGB(right, y, 0xFFFFFF);
        }
    }

    private static int[] flat(int rgb) {
        int[] values = new int[MAP_SIZE * MAP_SIZE];
        java.util.Arrays.fill(values, rgb);
        return values;
    }

    /** Map colour indices, exactly what the client receives for the map item. */
    public static byte[] toMapPixels(BufferedImage image) {
        byte[] pixels = MapPalette.imageToBytes(image);
        if (pixels.length != MAP_SIZE * MAP_SIZE) {
            byte[] fixed = new byte[MAP_SIZE * MAP_SIZE];
            System.arraycopy(pixels, 0, fixed, 0, Math.min(fixed.length, pixels.length));
            return fixed;
        }
        return pixels;
    }

    /**
     * The graded raster as map colour indices at the render grid's own resolution, which is all the archive
     * needs: the 128 x 128 buffer is a pure nearest-neighbour expansion of it, so nothing is lost by keeping
     * the small one. A quarter of the file at grain 1, a thirteenth at grain 3.
     *
     * Dithering belongs here rather than in {@link #grade}, because the map palette is what is coarse: a pale
     * sky ramp from 150 to 255 rounds down to three colour indices on its own. Floyd-Steinberg hands the
     * rounding error to the neighbours, so the gradient spends its budget on real steps instead of turning
     * into two-tone speckle, and the archived grid keeps whichever indices it chose.
     */
    public static byte[] quantizeGrid(int[] graded, int gridWidth, int gridHeight, boolean dither) {
        return quantizeGrid(graded, gridWidth, gridHeight, dither, 1.0);
    }


    /**
     * @param strength how much of the rounding error is handed to the neighbours, where {@code 1} is the
     *         textbook diffusion and {@code 0} is a plain nearest colour
     */
    public static byte[] quantizeGrid(int[] graded, int gridWidth, int gridHeight, boolean dither,
            double strength) {
        BufferedImage tile = new BufferedImage(gridWidth, gridHeight, BufferedImage.TYPE_INT_RGB);
        tile.setRGB(0, 0, gridWidth, gridHeight, graded, 0, gridWidth);
        if (!dither || strength <= 0) {
            return MapPalette.imageToBytes(tile);
        }
        float toRight = (float) (7 * strength / 16);
        float toBelow = (float) (5 * strength / 16);
        float toOuter = (float) (3 * strength / 16);
        float toInner = (float) (strength / 16);
        int[] rgb = tile.getRGB(0, 0, gridWidth, gridHeight, null, 0, gridWidth);
        float[] red = new float[rgb.length];
        float[] green = new float[rgb.length];
        float[] blue = new float[rgb.length];
        for (int at = 0; at < rgb.length; at++) {
            red[at] = (rgb[at] >> 16) & 0xFF;
            green[at] = (rgb[at] >> 8) & 0xFF;
            blue[at] = rgb[at] & 0xFF;
        }
        byte[] indices = new byte[rgb.length];
        for (int y = 0; y < gridHeight; y++) {
            boolean forward = (y & 1) == 0;
            int walk = forward ? 1 : -1;
            for (int i = 0; i < gridWidth; i++) {
                int x = forward ? i : gridWidth - 1 - i;
                int at = y * gridWidth + x;
                byte index = MapPalette.matchColor(clampChannel(red[at]), clampChannel(green[at]),
                        clampChannel(blue[at]));
                Color chosen = MapPalette.getColor(index);
                indices[at] = index;
                float er = red[at] - chosen.getRed();
                float eg = green[at] - chosen.getGreen();
                float eb = blue[at] - chosen.getBlue();
                if (x + walk >= 0 && x + walk < gridWidth) {
                    spread(red, green, blue, at + walk, er * toRight, eg * toRight, eb * toRight);
                }
                if (y + 1 >= gridHeight) {
                    continue;
                }
                int below = (y + 1) * gridWidth + x;
                spread(red, green, blue, below, er * toBelow, eg * toBelow, eb * toBelow);
                if (x - walk >= 0 && x - walk < gridWidth) {
                    spread(red, green, blue, below - walk, er * toOuter, eg * toOuter, eb * toOuter);
                }
                if (x + walk >= 0 && x + walk < gridWidth) {
                    spread(red, green, blue, below + walk, er * toInner, eg * toInner, eb * toInner);
                }
            }
        }
        return indices;
    }

    private static void spread(float[] red, float[] green, float[] blue, int at, float er, float eg, float eb) {
        red[at] += er;
        green[at] += eg;
        blue[at] += eb;
    }

    /** {@code MapPalette.matchColor} throws on an out-of-range channel, and error diffusion produces them. */
    private static int clampChannel(float value) {
        return value < 0 ? 0 : (value > 255 ? 255 : Math.round(value));
    }

    /** The indices of the three colours a frame is drawn from: backboard, pressed edge, raised edge. */
    public static byte[] frameIndices(Layout layout) {
        int back = layout.captionY() > 0 ? FRAME_RGB : BACK_RGB;
        BufferedImage strip = new BufferedImage(1, 3, BufferedImage.TYPE_INT_RGB);
        strip.setRGB(0, 0, 1, 3, new int[] {back, 0xCFC9BC, 0xFFFFFF}, 0, 1);
        return MapPalette.imageToBytes(strip);
    }

    /** @return the archived grid, expanded back into the 128 x 128 buffer the map canvas wants */
    public static byte[] rebuild(byte[] grid, int gridWidth, int gridHeight, Layout layout) {
        byte[] frame = frameIndices(layout);
        return expandGrid(grid, gridWidth, gridHeight, layout, frame[0], frame[1], frame[2]);
    }

    /**
     * The archive-side twin of {@link #compose}: same cells, same seams, same order, only in index space.
     * Left free of {@code MapPalette} so the layout arithmetic stays checkable without a server.
     */
    public static byte[] expandGrid(byte[] grid, int gridWidth, int gridHeight, Layout layout,
                                    byte back, byte dark, byte light) {
        byte[] canvas = new byte[MAP_SIZE * MAP_SIZE];
        java.util.Arrays.fill(canvas, back);
        if (layout.margin() > 0) {
            int right = layout.margin() + layout.photoWidth();
            int bottom = layout.margin() + layout.photoHeight();
            for (int x = layout.margin(); x < right; x++) {
                canvas[(layout.margin() - 1) * MAP_SIZE + x] = dark;
                canvas[bottom * MAP_SIZE + x] = light;
            }
            for (int y = layout.margin(); y < bottom; y++) {
                canvas[y * MAP_SIZE + layout.margin() - 1] = dark;
                canvas[y * MAP_SIZE + right] = light;
            }
        }
        for (int py = 0; py < layout.photoHeight(); py++) {
            int sourceY = Math.min(gridHeight - 1, py * gridHeight / layout.photoHeight());
            int row = (layout.margin() + py) * MAP_SIZE;
            for (int px = 0; px < layout.photoWidth(); px++) {
                int sourceX = Math.min(gridWidth - 1, px * gridWidth / layout.photoWidth());
                canvas[row + layout.margin() + px] = grid[sourceY * gridWidth + sourceX];
            }
        }
        return canvas;
    }

    /** The inverse of {@link #expandGrid}: the first canvas pixel of every cell, so old files can be re-read. */
    public static byte[] sampleGrid(byte[] canvas, int gridWidth, int gridHeight, Layout layout) {
        byte[] grid = new byte[gridWidth * gridHeight];
        boolean[] filled = new boolean[grid.length];
        for (int py = 0; py < layout.photoHeight(); py++) {
            int sourceY = Math.min(gridHeight - 1, py * gridHeight / layout.photoHeight());
            int row = (layout.margin() + py) * MAP_SIZE;
            for (int px = 0; px < layout.photoWidth(); px++) {
                int sourceX = Math.min(gridWidth - 1, px * gridWidth / layout.photoWidth());
                int cell = sourceY * gridWidth + sourceX;
                if (!filled[cell]) {
                    grid[cell] = canvas[row + layout.margin() + px];
                    filled[cell] = true;
                }
            }
        }
        return grid;
    }

    /** Same pixels the map shows, as an RGB image for the offline dump. */    public static BufferedImage previewPng(byte[] mapPixels) {
        BufferedImage image = new BufferedImage(MAP_SIZE, MAP_SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < MAP_SIZE; y++) {
            for (int x = 0; x < MAP_SIZE; x++) {
                java.awt.Color colour = MapPalette.getColor(mapPixels[y * MAP_SIZE + x]);
                image.setRGB(x, y, colour == null ? 0x000000 : colour.getRGB());
            }
        }
        return image;
    }

    private static int clamp255(double value) {
        return value < 0 ? 0 : (value > 255 ? 255 : (int) Math.round(value));
    }
}
