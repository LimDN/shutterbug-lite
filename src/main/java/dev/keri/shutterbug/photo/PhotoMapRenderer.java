package dev.keri.shutterbug.photo;

import dev.keri.shutterbug.film.ShutterbugFilm;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/** Paints a finished photo onto a map. The content never depends on who is looking. */
public final class PhotoMapRenderer extends MapRenderer {

    private final byte[] pixels;
    private boolean painted;

    public PhotoMapRenderer(byte[] pixels) {
        super(false);
        this.pixels = pixels;
    }

    @Override
    public boolean allowsMapUnload() {
        return false;
    }

    @Override
    public void render(MapView map, MapCanvas canvas, Player player) {
        if (painted) {
            return;
        }
        int size = ShutterbugFilm.MAP_SIZE;
        for (int y = 0; y < size; y++) {
            int row = y * size;
            for (int x = 0; x < size; x++) {
                canvas.setPixel(x, y, pixels[row + x]);
            }
        }
        painted = true;
    }
}
