package dev.keri.shutterbug;

import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.lang.Lang;
import dev.keri.shutterbug.view.Framing;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/** Typed view over config.yml; everything the camera pipeline needs, read once per reload. */
public final class ShutterbugConfig {

    public final Lang lang;
    public final CameraSpec defaults;
    /** {@code realistic}: only a crafted camera item shoots. {@code vanilla}: the plain base item does. */
    public final String mode;
    public final boolean requireSneaking;
    public final boolean allowOffhand;
    public final int maxChunks;
    public final int maxCells;
    public final int maxConcurrent;
    public final boolean captureEntities;
    public final int entityLimit;
    public final Set<String> entityExclude;
    public final double ambientFloor;
    public final double moonlight;
    public final double fogStart;
    public final double fogStrength;
    public final double vignette;
    public final double exposure;
    public final boolean autoExposure;
    public final double autoExposureTarget;
    public final double saturation;
    public final double warmShift;
    public final boolean dither;
    public final double ditherStrength;
    public final boolean sunDisc;
    public final boolean stars;
    public final String title;
    public final List<String> lore;
    public final boolean dropIfFull;
    /** Which zone the burned-in time strip is read in; the server's own zone by default. */
    public final ZoneId captionZone;
    public final boolean savePngPreview;
    public final boolean playSounds;
    public final int rescanTicks;
    public final int flushTicks;
    public final Set<String> blacklistedWorlds;
    public final boolean timings;

    public final boolean viewEnabled;
    public final boolean viewRequireMap;
    public final boolean viewFreeze;
    public final int viewMaxSeconds;
    public final boolean viewFocalEffect;
    public final String viewHint;
    public final double[] viewFov;
    public final String[] viewFovLabels;
    public final double[] viewExposure;
    public final String[] viewExposureLabels;
    public final int[] viewGrain;
    public final String[] viewGrainLabels;
    public final String[] viewFrames;
    public final String[] viewFrameLabels;
    public final double[] viewEntities;
    public final String[] viewEntitiesLabels;
    public final double viewEntityDefault;
    public final double[] viewColour;
    public final String[] viewColourLabels;
    public final double viewColourDefault;
    public final boolean lockCameraRecipes;
    public final boolean craftCamera;
    public final List<String> craftPattern;
    public final ConfigurationSection craftKeys;
    public final String craftBase;
    public final boolean autoSendPack;
    public final String packUrl;
    public final String packHash;

    public final boolean hdEnabled;
    public final int hdSlots;
    public final int hdSize;
    public final int hdSupersample;
    public final boolean hdCaption;

    public final int galleryLimit;
    public final int galleryPerPage;

    private ShutterbugConfig(FileConfiguration c, Lang lang) {
        this.lang = lang;
        captureEntities = c.getBoolean("capture.entities", true);
        entityLimit = (int) clamp(c.getInt("capture.entity-limit", 24), 0, 256);
        entityExclude = new HashSet<>();
        for (String type : c.getStringList("capture.entities-exclude")) {
            entityExclude.add(type.toLowerCase(Locale.ROOT));
        }
        defaults = new CameraSpec("SPYGLASS",
                c.getDouble("cameras.SPYGLASS.fov", 30.0),
                c.getInt("cameras.SPYGLASS.pixel-size", 1),
                c.getInt("cameras.SPYGLASS.reach", 64),
                c.getInt("cameras.SPYGLASS.cooldown", 4),
                c.getInt("cameras.SPYGLASS.develop-ticks", 16),
                c.getString("cameras.SPYGLASS.frame", "white"),
                c.getDouble("cameras.SPYGLASS.exposure", 1.0),
                c.getBoolean("cameras.SPYGLASS.entities", captureEntities));
        requireSneaking = c.getBoolean("interaction.require-sneaking", true);
        mode = readMode(c.getString("mode", MODE_REALISTIC));
        allowOffhand = c.getBoolean("interaction.allow-offhand", true);
        maxChunks = Math.max(4, c.getInt("capture.max-chunks", 81));
        maxCells = Math.max(10_000, c.getInt("capture.max-cells", 420_000));
        maxConcurrent = Math.max(1, c.getInt("capture.max-concurrent", 2));
        ambientFloor = clamp(c.getDouble("look.ambient-floor", 0.16), 0.0, 0.9);
        moonlight = clamp(c.getDouble("look.moonlight", 0.34), 0.0, 1.0);
        fogStart = clamp(c.getDouble("look.fog-start", 0.35), 0.0, 0.95);
        fogStrength = clamp(c.getDouble("look.fog-strength", 0.85), 0.0, 1.0);
        vignette = clamp(c.getDouble("look.vignette", 0.18), 0.0, 0.8);
        exposure = clamp(c.getDouble("look.exposure", 1.06), 0.2, 3.0);
        autoExposure = c.getBoolean("look.auto-exposure", true);
        autoExposureTarget = clamp(c.getDouble("look.auto-exposure-target", 150.0), 40.0, 240.0);
        saturation = clamp(c.getDouble("look.saturation", 1.04), 0.0, 2.5);
        warmShift = clamp(c.getDouble("look.warm-shift", 0.06), -1.0, 1.0);
        dither = c.getBoolean("look.dither", true);
        ditherStrength = clamp(c.getDouble("look.dither-strength", 0.45), 0.0, 1.0);
        sunDisc = c.getBoolean("look.sun-disc", true);
        stars = c.getBoolean("look.stars", true);
        title = lang.t(c.getString("output.title", "photo-title"));
        lore = new ArrayList<>();
        for (String line : c.getStringList("output.lore")) {
            lore.add(lang.t(line));
        }
        dropIfFull = c.getBoolean("output.drop-if-full", true);
        captionZone = zone(c.getString("output.caption-zone", "system"));
        savePngPreview = c.getBoolean("output.save-png-preview", false);
        playSounds = c.getBoolean("output.sounds", true);
        rescanTicks = Math.max(20, c.getInt("storage.rescan-ticks", 200));
        flushTicks = Math.max(20, c.getInt("storage.flush-ticks", 200));
        blacklistedWorlds = new HashSet<>();
        for (String world : c.getStringList("worlds.blacklist")) {
            blacklistedWorlds.add(world.toLowerCase(Locale.ROOT));
        }
        timings = c.getBoolean("debug.timings", true);

        viewEnabled = c.getBoolean("view.enabled", true);
        viewRequireMap = c.getBoolean("view.require-empty-map", true);
        viewFreeze = c.getBoolean("view.freeze", true);
        viewMaxSeconds = Math.max(10, c.getInt("view.max-seconds", 180));
        viewFocalEffect = c.getBoolean("view.focal-effect", true);
        viewHint = lang.t(c.getString("view.hint", "tips-view-hint"));
        viewFov = doubles(c, "view.focal.values", new double[] {70.0, 45.0, 26.0});
        viewFovLabels = labels(c, "view.focal.labels", viewFov.length);
        viewExposure = doubles(c, "view.light.values", new double[] {0.82, 1.0, 1.32});
        viewExposureLabels = labels(c, "view.light.labels", viewExposure.length);
        int[] grain = ints(c, "view.grain.values", new int[] {1, 2, 3});
        viewGrain = grain;
        viewGrainLabels = labels(c, "view.grain.labels", grain.length);
        viewFrames = strings(c, "view.frame.values", new String[] {"white", "plain", "slide"});
        viewFrameLabels = labels(c, "view.frame.labels", viewFrames.length);
        viewEntities = doubles(c, "view.entities.values", new double[] {0.0, 1.0});
        viewEntitiesLabels = labels(c, "view.entities.labels", viewEntities.length);
        viewEntityDefault = c.getDouble("view.entities.default", captureEntities ? 1.0 : 0.0);
        viewColour = doubles(c, "view.colour.values", new double[] {0.0, 1.0});
        viewColourLabels = labels(c, "view.colour.labels", viewColour.length);
        viewColourDefault = c.getDouble("view.colour.default", 1.0);
        lockCameraRecipes = c.getBoolean("crafting.lock-camera-recipes", true);
        craftCamera = c.getBoolean("crafting.enabled", true);
        craftPattern = new ArrayList<>(c.getStringList("crafting.pattern"));
        craftKeys = c.getConfigurationSection("crafting.keys");
        craftBase = c.getString("crafting.base-item", "SPYGLASS");
        autoSendPack = c.getBoolean("resources.auto-send", false) && !c.getString("resources.pack-url", "").isEmpty();
        packUrl = c.getString("resources.pack-url", "");
        packHash = c.getString("resources.pack-hash", "");
        hdEnabled = c.getBoolean("hd.enabled", true);
        hdSlots = (int) clamp(c.getInt("hd.slots", 24), 1, 96);
        hdSize = (int) clamp(c.getInt("hd.size", 16), 8, 128);
        hdSupersample = (int) clamp(c.getInt("hd.supersample", 2), 1, 4);
        hdCaption = c.getBoolean("hd.caption", true);
        galleryLimit = (int) clamp(c.getInt("gallery.daily-push-limit", 3), 0, 999);
        galleryPerPage = (int) clamp(c.getInt("gallery.per-page", 27), 1, 45);
    }

    public static final String MODE_REALISTIC = "realistic";
    public static final String MODE_VANILLA = "vanilla";

    /** @return whether the mode was written as one of the two known values */
    public static boolean knowsMode(String raw) {
        return MODE_REALISTIC.equalsIgnoreCase(raw) || MODE_VANILLA.equalsIgnoreCase(raw);
    }

    /** @return the mode as written, or realistic when it is anything else */
    private static String readMode(String raw) {
        return knowsMode(raw) ? raw.trim().toLowerCase(Locale.ROOT) : MODE_REALISTIC;
    }

    /**
     * Vanilla mode: an untagged base item from the {@code cameras:} section is a camera, no crafting step and no
     * declaration, and a shot spends the map held in the off hand. Realistic mode keeps the tag as the only gate.
     */
    public boolean vanillaMode() {
        return MODE_VANILLA.equals(mode);
    }

    public static ShutterbugConfig read(FileConfiguration configuration, Lang lang) {        return new ShutterbugConfig(configuration, lang);
    }

    /** The dial names as the player should read them, in the order the strip prints them. */
    public String[] dialNames() {
        return new String[] {lang.t("dial-focal"), lang.t("dial-light"), lang.t("dial-grain"),
                lang.t("dial-frame"), lang.t("dial-entities"), lang.t("dial-colour")};
    }

    /**
     * The wording a player reads for a frame style, so a tooltip or a chat line says 白框 rather than the
     * config id. An unlabelled style keeps its raw value, which is what a hand-written value deserves.
     */
    public String frameLabel(String style) {
        if (style == null) {
            return "";
        }
        for (int i = 0; i < viewFrames.length && i < viewFrameLabels.length; i++) {
            if (viewFrames[i].equalsIgnoreCase(style)) {
                return viewFrameLabels[i];
            }
        }
        return style;
    }

    /**
     * A fresh set of dials for a player stepping up to the camera, opened where the camera was last left.
     *
     * @param positions the saved pointer of each dial, or {@code null} for the configured starting tier
     */
    public Framing framing(int[] positions) {
        Framing framing = Framing.of(dialNames(), viewFov, viewFovLabels, viewExposure, viewExposureLabels,
                viewGrain, viewGrainLabels, viewFrames, viewFrameLabels, viewEntities, viewEntitiesLabels,
                viewEntityDefault, viewColour, viewColourLabels, viewColourDefault, Framing.Dial.FOCAL);
        framing.seek(positions);
        return framing;
    }

    private static double[] doubles(FileConfiguration c, String path, double[] fallback) {
        List<Double> raw = c.getDoubleList(path);
        if (raw.isEmpty()) {
            return fallback;
        }
        double[] out = new double[raw.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = raw.get(i) == null ? fallback[Math.min(i, fallback.length - 1)] : raw.get(i);
        }
        return out;
    }

    private static int[] ints(FileConfiguration c, String path, int[] fallback) {
        List<Integer> raw = c.getIntegerList(path);
        if (raw.isEmpty()) {
            return fallback;
        }
        int[] out = new int[raw.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.max(1, Math.min(4, raw.get(i) == null ? fallback[Math.min(i, fallback.length - 1)]
                    : raw.get(i)));
        }
        return out;
    }

    private static String[] strings(FileConfiguration c, String path, String[] fallback) {
        List<String> raw = c.getStringList(path);
        return raw.isEmpty() ? fallback : raw.toArray(new String[0]);
    }

    private String[] labels(FileConfiguration c, String path, int size) {
        List<String> raw = c.getStringList(path);
        if (raw.isEmpty()) {
            return new String[0];
        }
        String[] out = new String[Math.min(size, raw.size())];
        for (int i = 0; i < out.length; i++) {
            out[i] = lang.t(raw.get(i));
        }
        return out;
    }

    /** {@code system}, {@code UTC} or any IANA id; anything unreadable falls back to the server zone. */
    private static ZoneId zone(String raw) {
        if (raw == null || raw.isBlank() || raw.equalsIgnoreCase("system")) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (DateTimeException ex) {
            return ZoneId.systemDefault();
        }
    }

    private static double clamp(double value, double low, double high) {
        return value < low ? low : (value > high ? high : value);
    }
}
