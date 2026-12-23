package dev.keri.shutterbug.hd;

import dev.keri.shutterbug.ShutterbugConfig;
import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.camera.WorldCapture;
import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import dev.keri.shutterbug.render.PaletteTable;
import dev.keri.shutterbug.render.SceneRayTracer;
import java.awt.image.BufferedImage;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.map.MapFont;
import org.bukkit.map.MinecraftFont;

/**
 * Renders one photo at painting resolution.
 *
 * The 128 pixel map pass renders a coarse grid and lets {@link ShutterbugFilm} shrink it into the frame;
 * here the grid is the frame itself, optionally supersampled so the downsample does the antialiasing.
 * Same rays, same grading, same caption - only the pixel budget changes.
 */
public final class HdCamera {

    private final ShutterbugPlugin plugin;

    public HdCamera(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    /** Everything {@link #paint} needs, gathered while still on the main thread. */
    public record Job(WorldCapture.Captured shot, PaletteTable table, CameraSpec spec, HdFilm.Frame frame,
                      String caption) {
    }

    /**
     * Reads the chunks and freezes the palette.
     *
     * @return the work to render, or {@code null} when the framing exceeded the capture limits
     */
    public Job prepare(World world, Location eye, CameraSpec spec, Layout layout, int blocks, String caption) {
        HdFilm.Frame frame = HdFilm.frame(layout, blocks);
        if (frame == null) {
            throw new IllegalArgumentException("边长 " + blocks + " 方块的贴图不是 " + HdFilm.MAP_GRID + " 的整数倍");
        }
        ShutterbugConfig cfg = plugin.config();
        WorldCapture.Captured shot = WorldCapture.capture(world, eye, spec,
                new WorldCapture.Limits(cfg.maxChunks, cfg.maxCells), plugin.palette(),
                new WorldCapture.Actors(spec.entities(), cfg.entityLimit, null, cfg.entityExclude));
        if (shot == null) {
            return null;
        }
        return new Job(shot, plugin.palette().table().snapshot(), spec, frame, caption);
    }

    /** @return the finished painting texture, {@code blocks * 16} pixels on an edge */
    public BufferedImage paint(Job job) {
        ShutterbugConfig cfg = plugin.config();
        HdFilm.Frame frame = job.frame();
        WorldCapture.Captured shot = job.shot();
        CameraSpec spec = job.spec();
        int grid = HdFilm.gridSize(frame, cfg.hdSupersample);
        int gridHeight = Math.max(8, frame.photoHeight() * Math.max(1, Math.min(4, cfg.hdSupersample)));
        SceneRayTracer tracer = new SceneRayTracer(shot.grid(), job.table(), shot.boxes());
        SceneRayTracer.Result result = tracer.render(new SceneRayTracer.Settings(grid, gridHeight, spec.fov(),
                shot.reach(), shot.eye(), shot.viewDirection(), shot.daylight(), shot.storm(), cfg.ambientFloor,
                cfg.moonlight, cfg.fogStart, cfg.fogStrength, shot.dayTime(), cfg.sunDisc, cfg.stars));
        // No palette step here: a painting texture is full RGB, so the film grade is all this path needs. The
        // auto exposure still runs, because a painting shot in the sun blows out exactly like a map one does.
        double gain = cfg.autoExposure ? ShutterbugFilm.autoExposure(result.rgb, cfg.autoExposureTarget) : 1.0;
        int[] graded = ShutterbugFilm.grade(result.rgb, grid, gridHeight, cfg.exposure * spec.exposure() * gain,
                spec.colour() ? cfg.saturation : 0.0, spec.colour() ? cfg.warmShift : 0.0, cfg.vignette);
        int[] canvas = HdFilm.compose(graded, grid, gridHeight, frame);
        if (frame.captioned() && cfg.hdCaption) {
            HdFilm.bakeCaption(canvas, frame, mapFont(), job.caption(),
                    HdFilm.inkFor(canvas[frame.captionY() * frame.size() + frame.margin()]));
        }
        return image(canvas, frame.size());
    }

    /** The vanilla 5x7 map font, exposed through the narrow interface {@link HdFilm} is willing to know. */
    public static HdFilm.Font mapFont() {
        MapFont font = MinecraftFont.Font;
        return new HdFilm.Font() {

            @Override
            public int width(char ch) {
                MapFont.CharacterSprite sprite = font.getChar(ch);
                return sprite == null ? 0 : sprite.getWidth();
            }

            @Override
            public int height(char ch) {
                MapFont.CharacterSprite sprite = font.getChar(ch);
                return sprite == null ? 0 : sprite.getHeight();
            }

            @Override
            public boolean on(char ch, int x, int y) {
                MapFont.CharacterSprite sprite = font.getChar(ch);
                return sprite != null && sprite.get(x, y);
            }
        };
    }

    private static BufferedImage image(int[] argb, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        out.setRGB(0, 0, size, size, argb, 0, size);
        return out;
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }
}
