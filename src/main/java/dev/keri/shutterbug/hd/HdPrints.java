package dev.keri.shutterbug.hd;

import dev.keri.shutterbug.ShutterbugPlugin;
import io.papermc.paper.datapack.Datapack;
import io.papermc.paper.datapack.DatapackManager;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import javax.imageio.ImageIO;
import org.bukkit.Art;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * High resolution prints, hung on painting variants instead of maps.
 *
 * A map is stuck at 128 x 128 indexed pixels, but a {@code painting_variant} is a datapack registry
 * entry whose texture is whatever size the client can load, and a datapack may carry a {@code resources/}
 * folder that the server syncs to clients by itself. So this writes one pack into the level's
 * {@code datapacks} directory - the folder inside the world save, since the one next to
 * {@code server.properties} is never scanned - with a fixed pool of variants, one texture per slot, and a
 * photo's pixels land in the slot it owns. No HTTP hosting and no pack hash churn.
 *
 * Painting variants live in a frozen registry, and the server walks {@code datapacks} long before it loads
 * a plugin, so {@link #install()} cannot join the pack to this boot: it lands on disk now and the server
 * picks it up on the next start. {@code /reload} re-reads the packs it already knows about but never finds
 * a folder that appeared after boot, so both a new install and a pool that changed size need a restart.
 */
public final class HdPrints {

    public static final String PACK_NAME = "shutterbug-hd";
    /** {@code assets/shutterbug/textures/painting} - where a painting asset_id resolves to. */
    private static final String TEXTURE_DIR = String.join(File.separator,
            "assets", "shutterbug", "textures", "painting");
    private static final String SLOT_PREFIX = "photo_";
    private static final int DATAPACK_FORMAT = 129;
    /** Bumped whenever the generated pack layout changes, so an old folder gets rewritten in place. */
    private static final int PACK_REVISION = 2;
    private static final int MIN_BLOCKS = 8;
    private static final int MAX_BLOCKS = 128;

    private final ShutterbugPlugin plugin;
    private final File packRoot;
    private final File stateFile;
    private int packSlots = -1;
    private YamlConfiguration state = new YamlConfiguration();

    public HdPrints(ShutterbugPlugin plugin) {
        this.plugin = plugin;
        this.packRoot = new File(datapackFolder(plugin), PACK_NAME);
        this.stateFile = new File(plugin.getDataFolder(), "hd.yml");
    }

    /**
     * The folder a dedicated server scans: {@code datapacks} inside the level save. The directory next to
     * {@code server.properties} is never read, and {@code World#getWorldFolder} points at a dimension, so
     * the level name comes from {@code server.properties} - the only source available in {@code onLoad}.
     */
    private static File datapackFolder(ShutterbugPlugin plugin) {
        return new File(new File(plugin.getServer().getWorldContainer(), levelName(plugin)), "datapacks");
    }

    private static String levelName(ShutterbugPlugin plugin) {
        File properties = new File(plugin.getServer().getWorldContainer(), "server.properties");
        try (Reader in = new InputStreamReader(new FileInputStream(properties), StandardCharsets.UTF_8)) {
            Properties read = new Properties();
            read.load(in);
            String name = read.getProperty("level-name", "world").trim();
            return name.isEmpty() ? "world" : name;
        } catch (IOException ex) {
            return "world";
        }
    }

    public File packRoot() {
        return packRoot;
    }

    /** @return the texture a slot paints from */
    public File texture(int slot) {
        return new File(new File(new File(packRoot, "resources"), TEXTURE_DIR), SLOT_PREFIX + slot + ".png");
    }

    /** @return the registry key a slot hangs under */
    public NamespacedKey key(int slot) {
        return new NamespacedKey(plugin, SLOT_PREFIX + slot);
    }

    /** @return the registered variant, or {@code null} while the pack has not been loaded yet */
    public Art art(int slot) {
        return Registry.ART.get(key(slot));
    }

    /** @return how many variants the pack actually carries, which a running registry cannot change */
    public int slots() {
        return packSlots > 0 ? packSlots : Math.max(1, plugin.config().hdSlots);
    }

    /** @return the painting edge in blocks that the pack was written for */
    public int blocks() {
        return clampBlocks(state.getInt("size", plugin.config().hdSize));
    }

    /** Writes the pack skeleton as early as the plugin can, so the next datapack scan finds it. */
    public void install() {
        FileConfiguration c = plugin.getConfig();
        if (!c.getBoolean("hd.enabled", true)) {
            return;
        }
        int size = clampBlocks(c.getInt("hd.size", 16));
        int pool = Math.max(1, Math.min(96, c.getInt("hd.slots", 24)));
        packSlots = pool;
        state = YamlConfiguration.loadConfiguration(stateFile);
        boolean same = size == state.getInt("size", -1) && pool == state.getInt("slots", 1)
                && PACK_REVISION == state.getInt("revision", 1) && new File(packRoot, "pack.mcmeta").exists();
        if (same) {
            return;
        }
        writePack(size, pool);
        state.set("size", size);
        state.set("slots", pool);
        state.set("revision", PACK_REVISION);
        state.set("cursor", 0);
        save();
        plugin.getLogger().info(t("log-hd-written", packRoot.getPath(), pool, size, size * 16));
        plugin.getLogger().info(t("log-hd-restart"));
    }

    private void writePack(int size, int pool) {
        File variants = new File(new File(new File(packRoot, "data"), "shutterbug"), "painting_variant");
        try {
            Files.createDirectories(variants.toPath());
            Files.createDirectories(texture(0).getParentFile().toPath());
            Files.writeString(new File(packRoot, "pack.mcmeta").toPath(), packMcmeta(DATAPACK_FORMAT),
                    StandardCharsets.UTF_8);
            for (int slot = 0; slot < pool; slot++) {
                Files.writeString(new File(variants, SLOT_PREFIX + slot + ".json").toPath(),
                        variantJson(size, size, slot), StandardCharsets.UTF_8);
                if (!texture(slot).exists()) {
                    ImageIO.write(placeholder(size * 16), "png", texture(slot));
                }
            }
        } catch (IOException ex) {
            plugin.getLogger().warning(t("log-hd-failed", ex.getMessage()));
        }
    }

    /**
     * Since 1.21.9 the format lives in {@code min_format} / {@code max_format}; the older
     * {@code pack_format} plus {@code supported_formats} keys are what a pre-1.21.9 parser reads, so the
     * file carries both. The open-ended ranges mean a newer server never rejects the pack outright.
     */
    static String packMcmeta(int packFormat) {
        return "{\n"
                + "  \"pack\": {\n"
                + "    \"description\": \"Shutterbug HD prints\",\n"
                + "    \"min_format\": 0,\n"
                + "    \"max_format\": 9999,\n"
                + "    \"pack_format\": " + packFormat + ",\n"
                + "    \"supported_formats\": {\"min_inclusive\": 0, \"max_inclusive\": 9999}\n"
                + "  }\n"
                + "}\n";
    }

    /**
     * The vanilla shape, copied from {@code data/minecraft/painting_variant/kebab.json}: size in
     * blocks plus an {@code asset_id} that the client resolves to
     * {@code assets/shutterbug/textures/painting/photo_<slot>.png}.
     */
    static String variantJson(int width, int height, int slot) {
        return "{\n"
                + "  \"asset_id\": \"shutterbug:" + SLOT_PREFIX + slot + "\",\n"
                + "  \"width\": " + width + ",\n"
                + "  \"height\": " + height + ",\n"
                + "  \"title\": {\"text\": \"Shutterbug 照片\", \"color\": \"yellow\"},\n"
                + "  \"author\": {\"text\": \"Shutterbug\", \"color\": \"gray\"}\n"
                + "}\n";
    }

    /** @return the slot a photo already owns, or {@code -1} */
    public int slotOf(int photoId) {
        return state.getInt("photo." + photoId + ".slot", -1);
    }

    /**
     * Stores a rendered photo into a slot that {@link #reserve(int)} handed out.
     *
     * @return the slot written, or {@code -1} when the texture could not be saved
     */
    public int put(int photoId, int slot, BufferedImage image) {
        File target = texture(slot);
        target.getParentFile().mkdirs();
        try {
            if (!ImageIO.write(image, "png", target)) {
                plugin.getLogger().warning(t("log-hd-art-file", target.getPath()));
                return -1;
            }
        } catch (IOException ex) {
            plugin.getLogger().warning(t("log-hd-art-failed", ex.getMessage()));
            return -1;
        }
        state.set("photo." + photoId + ".slot", slot);
        state.set("photo." + photoId + ".pixels", image.getWidth());
        state.set("slot." + slot + ".photo", photoId);
        state.set("slot." + slot + ".pixels", image.getWidth());
        save();
        return slot;
    }

    /** @return a free slot, evicting whichever photo last held it */
    public int reserve(int photoId) {
        int owned = slotOf(photoId);
        return owned >= 0 ? owned : nextSlot(photoId);
    }

    /** Round robin over the pool, forgetting whichever photo is being overwritten. */
    private int nextSlot(int photoId) {
        int count = slots();
        int cursor = Math.floorMod(state.getInt("cursor", -1) + 1, count);
        state.set("cursor", cursor);
        int previous = state.getInt("slot." + cursor + ".photo", -1);
        if (previous >= 0 && previous != photoId) {
            state.set("photo." + previous + ".slot", null);
        }
        return cursor;
    }

    /** Status lines for {@code /photo hdpack}. */
    public List<String> describe() {
        File variants = new File(new File(new File(packRoot, "data"), "shutterbug"), "painting_variant");
        String[] written = variants.list();
        int loaded = 0;
        for (int slot = 0; slot < slots(); slot++) {
            if (art(slot) != null) {
                loaded++;
            }
        }
        String manager;
        try {
            DatapackManager packs = Bukkit.getDatapackManager();
            // A folder pack is listed as file/<name>, not by its bare directory name.
            Datapack pack = packs.getPack("file/" + PACK_NAME);
            if (pack == null) {
                pack = packs.getPack(PACK_NAME);
            }
            if (pack == null) {
                // The scan runs before onLoad, so a pack written on this boot is usually still missing.
                packs.refreshPacks();
                pack = packs.getPack("file/" + PACK_NAME);
            }
            manager = pack == null ? plugin.lang().t("hd-pack-missing")
                    : pack.getName() + (pack.isEnabled() ? plugin.lang().t("hd-pack-enabled")
                            : plugin.lang().t("hd-pack-disabled", PACK_NAME));
        } catch (RuntimeException ex) {
            manager = plugin.lang().t("hd-pack-no-datapack", ex.getMessage());
        }
        return List.of(
                t("hd-pack-dir", packRoot.getPath()),
                t("hd-pack-variants", written == null ? 0 : written.length, slots()),
                t("hd-pack-manager", manager),
                t("hd-pack-registry", loaded, slots()) + (loaded == 0 ? t("hd-pack-restart") : ""),
                t("hd-pack-shape", blocks(), declared(), describeFirst()),
                t("hd-pack-edge", blocks(), blocks() * 16));
    }

    /** @return what the first pooled slot actually resolved to in the running registry */
    private String describeFirst() {
        Art art = art(0);
        return art == null ? t("hd-pack-none") : art.getBlockWidth() + "x" + art.getBlockHeight();
    }

    /** @return the edge the variants on disk were written for */
    private int declared() {
        return clampBlocks(state.getInt("size", plugin.config().hdSize));
    }

    /** @return the requested edge, or {@code -1} when it cannot be a painting */
    public static int clampBlocks(int requested) {
        return Math.max(MIN_BLOCKS, Math.min(MAX_BLOCKS, requested));
    }

    public static boolean isPaintable(int blocks) {
        return blocks >= MIN_BLOCKS && blocks <= MAX_BLOCKS && (blocks * 16) % HdFilm.MAP_GRID == 0;
    }

    private static BufferedImage placeholder(int pixels) {
        BufferedImage image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_RGB);
        int band = Math.max(1, pixels / 16);
        for (int y = 0; y < pixels; y++) {
            for (int x = 0; x < pixels; x++) {
                boolean light = ((x + y) / band) % 2 == 0;
                image.setRGB(x, y, light ? 0x7E7A72 : 0x5C5952);
            }
        }
        return image;
    }

    /** @return the folder the slot textures are written to, which is what the resource pack ships */
    public File textureDir() {
        return texture(0).getParentFile();
    }

    /** @return the config the pack was written under, so callers can compare against a live change */
    public int configuredBlocks() {
        return clampBlocks(plugin.config().hdSize);
    }

    private void save() {
        try {
            state.save(stateFile);
        } catch (IOException ex) {
            plugin.getLogger().warning(t("log-hd-yml", ex.getMessage()));
        }
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }
}
