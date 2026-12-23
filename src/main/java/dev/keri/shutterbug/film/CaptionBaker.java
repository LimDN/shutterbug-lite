package dev.keri.shutterbug.film;

import org.bukkit.map.MapFont;
import org.bukkit.map.MinecraftFont;

/** Bakes the ASCII caption straight into the map pixels so the wall art and the exported PNG agree. */
public final class CaptionBaker {

    private CaptionBaker() {
    }

    /** The font is eight rows tall but only the top five carry ink; stretching all eight smears the digits. */
    private static final int INK_ROWS = 5;

    /**
     * @param height how tall the caption should stand in map pixels; the font is only 8 rows, so the rows
     *        are stretched to fill it - a wall-mounted print is otherwise unreadable
     * @return how many pixels of width the caption used
     */
    public static int bake(byte[] pixels, int width, int x, int y, String text, byte colour, int height) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int tall = Math.max(INK_ROWS, height);
        MapFont font = MinecraftFont.Font;
        int cursor = x;
        for (int i = 0; i < text.length(); i++) {
            MapFont.CharacterSprite sprite = font.getChar(text.charAt(i));
            if (sprite == null) {
                cursor += 3 * Math.max(1, tall / INK_ROWS);
                continue;
            }
            for (int gx = 0; gx < sprite.getWidth(); gx++) {
                for (int gy = 0; gy < Math.min(sprite.getHeight(), INK_ROWS); gy++) {
                    if (!sprite.get(gx, gy)) {
                        continue;
                    }
                    for (int dy = gy * tall / INK_ROWS; dy < (gy + 1) * tall / INK_ROWS; dy++) {
                        dot(pixels, width, cursor + gx, y + dy, colour);
                    }
                }
            }
            cursor += sprite.getWidth() + 1;
        }
        return cursor - x;
    }

    private static void dot(byte[] pixels, int width, int x, int y, byte colour) {
        if (x < 0 || y < 0 || x >= width || y >= pixels.length / width) {
            return;
        }
        pixels[y * width + x] = colour;
    }
}
