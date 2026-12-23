package dev.keri.shutterbug.photo;

import dev.keri.shutterbug.ShutterbugConfig;
import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.BlockPalette;
import dev.keri.shutterbug.camera.CameraItems;
import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.camera.WorldCapture;
import dev.keri.shutterbug.film.CaptionBaker;
import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import dev.keri.shutterbug.lang.Lang;
import dev.keri.shutterbug.render.PaletteTable;
import dev.keri.shutterbug.render.SceneRayTracer;
import dev.keri.shutterbug.render.SceneRayTracer.Settings;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;

/** The dark room: validate the shot, sample the world, render off-thread, hand out the print. */
public final class PhotoService {

    /** Twelve map pixels of the sixteen-row strip, so two rows of air stay above and below. */
    private static final int CAPTION_HEIGHT = 10;

    private final ShutterbugPlugin plugin;
    private final CameraItems cameras;
    private final PhotoStore store;
    private final ExecutorService workers = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "shutterbug-render");
        thread.setDaemon(true);
        return thread;
    });

    private final Map<UUID, Long> cooldownUntil = new HashMap<>();
    private final Set<UUID> developing = new HashSet<>();
    private final AtomicInteger inFlight = new AtomicInteger();

    private long shots;
    private long lastCaptureMillis;
    private long lastRenderMillis;
    private int lastHits;

    public PhotoService(ShutterbugPlugin plugin) {
        this.plugin = plugin;
        this.cameras = new CameraItems(plugin);
        this.store = new PhotoStore(plugin.getDataFolder(), plugin.getLogger(), plugin.lang());
    }

    public CameraItems cameras() {
        return cameras;
    }

    public PhotoStore store() {
        return store;
    }

    public void reload() {
        cameras.setDefaults(plugin.config().defaults);
    }

    /** Main thread entry point for a live player. */
    public void shoot(Player player, CameraSpec spec) {
        ShutterbugConfig cfg = plugin.config();
        UUID who = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long until = cooldownUntil.get(who);
        if (until != null && until > now) {
            say(player, NamedTextColor.RED, t("shoot-cooldown", (until - now) / 1000L + 1));
            return;
        }
        if (developing.contains(who)) {
            say(player, NamedTextColor.RED, t("shoot-still-developing"));
            return;
        }
        if (inFlight.get() >= cfg.maxConcurrent) {
            say(player, NamedTextColor.RED, t("shoot-queue-full"));
            return;
        }
        Location eye = player.getEyeLocation();
        WorldCapture.Captured captured;
        try {
            captured = WorldCapture.capture(player.getWorld(), eye, spec,
                    new WorldCapture.Limits(cfg.maxChunks, cfg.maxCells), palette(),
                    new WorldCapture.Actors(spec.entities(), cfg.entityLimit, who, cfg.entityExclude));
        } catch (RuntimeException ex) {
            plugin.getLogger().warning(t("log-sample-failed", ex.toString()));
            say(player, NamedTextColor.RED, t("shoot-world-unreadable"));
            return;
        }
        if (captured == null) {
            say(player, NamedTextColor.RED, t("view-too-wide"));
            return;
        }
        cooldownUntil.put(who, now + spec.cooldownSeconds() * 1000L);
        developing.add(who);
        inFlight.incrementAndGet();
        shots++;
        lastCaptureMillis = captured.millis();
        if (cfg.timings) {
            plugin.getLogger().info(t("log-capture", captured.describe(), player.getName()));
        }

        PaletteTable frozen = palette().table().snapshot();
        shutter(player, cfg);
        Runnable job = () -> {
            Developed developed = develop(captured, spec, cfg, frozen);
            plugin.getServer().getScheduler().runTask(plugin, () -> deliver(player, spec, eye, developed, cfg));
        };
        if (spec.developTicks() <= 0) {
            workers.submit(job);
        } else {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> workers.submit(job), spec.developTicks());
        }
    }

    /** Everything that does not need the server; safe off the main thread. */
    public Developed develop(WorldCapture.Captured shot, CameraSpec spec, ShutterbugConfig cfg, PaletteTable table) {
        Layout layout = Layout.of(spec.frame());
        int gridWidth = Math.max(8, layout.photoWidth() / Math.max(1, spec.pixelSize()));
        int gridHeight = Math.max(8, layout.photoHeight() / Math.max(1, spec.pixelSize()));
        long started = System.nanoTime();
        SceneRayTracer tracer = new SceneRayTracer(shot.grid(), table, shot.boxes());
        Settings settings = new Settings(gridWidth, gridHeight, spec.fov(), shot.reach(), shot.eye(),
                shot.viewDirection(), shot.daylight(), shot.storm(), cfg.ambientFloor, cfg.moonlight,
                cfg.fogStart, cfg.fogStrength, shot.dayTime(), cfg.sunDisc, cfg.stars);
        SceneRayTracer.Result result = tracer.render(settings);
        // The dial stays a relative control: auto exposure first moves the frame into the part of the map
        // palette that still has steps to spare, then the photographer's offset rides on top of it.
        double gain = cfg.autoExposure ? ShutterbugFilm.autoExposure(result.rgb, cfg.autoExposureTarget) : 1.0;
        int[] graded = ShutterbugFilm.grade(result.rgb, gridWidth, gridHeight, cfg.exposure * spec.exposure() * gain,
                spec.colour() ? cfg.saturation : 0.0, spec.colour() ? cfg.warmShift : 0.0, cfg.vignette);
        byte[] grid = ShutterbugFilm.quantizeGrid(graded, gridWidth, gridHeight, cfg.dither, cfg.ditherStrength);
        long millis = (System.nanoTime() - started) / 1_000_000L;
        return new Developed(grid, gridWidth, gridHeight, result.hits, millis, layout);
    }

    private void deliver(Player player, CameraSpec spec, Location eye, Developed developed, ShutterbugConfig cfg) {
        UUID who = player.getUniqueId();
        developing.remove(who);
        inFlight.decrementAndGet();
        lastRenderMillis = developed.millis();
        lastHits = developed.hits();
        if (cfg.timings) {
            plugin.getLogger().info(t("log-develop", developed.millis(), developed.hits()));
        }
        if (!player.isOnline()) {
            return;
        }
        PhotoRecord record = new PhotoRecord(0, player.getWorld().getName(), eye.getX(), eye.getY(), eye.getZ(),
                eye.getYaw(), eye.getPitch(), player.getName(), System.currentTimeMillis(),
                spec.fov(), spec.reach(), spec.pixelSize(), spec.frame(), null);
        Print print = print(player.getWorld(), developed, record, cfg);
        ItemStack photo = print.item();
        if (photo == null) {
            say(player, NamedTextColor.RED, t("shoot-no-map-id"));
            return;
        }
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(photo);
        for (ItemStack spill : leftover.values()) {
            if (cfg.dropIfFull) {
                player.getWorld().dropItem(eye, spill);
                say(player, NamedTextColor.YELLOW, t("shoot-bag-full-dropped"));
            } else {
                say(player, NamedTextColor.RED, t("shoot-bag-full-lost"));
            }
        }
        if (cfg.playSounds) {
            player.playSound(eye, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.4f);
        }
        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, eye, 14, 0.2, 0.2, 0.2, 0.02);
        player.getWorld().spawnParticle(Particle.POOF, eye, 3, 0.12, 0.12, 0.12, 0.004);
        player.sendActionBar(Component.text(t("shoot-developed"), NamedTextColor.GREEN));
        player.sendMessage(namingPrompt(plugin.lang(), print.record().id()));
    }

    /**
     * The chat line that asks the photographer for a handle. Clicking prefills their input box rather than
     * running anything, since the name is theirs to type, and the archive keys every later lookup on it.
     */
    public static Component namingPrompt(Lang lang, int photoId) {
        return Component.text(lang.t("photo-ready", photoId), NamedTextColor.GRAY)
                .append(Component.text(lang.t("photo-name-click"), NamedTextColor.GOLD)
                        .clickEvent(ClickEvent.suggestCommand("/photo name " + photoId + " "))
                        .hoverEvent(HoverEvent.showText(Component.text(lang.t("photo-name-hover"),
                                NamedTextColor.WHITE))))
                .append(Component.text(lang.t("photo-name-charset", PhotoNames.MAX_LENGTH),
                        NamedTextColor.GRAY));
    }

    /** Creates the map, bakes the caption, stores the record and returns the print with its record. */
    public Print print(World world, Developed developed, PhotoRecord draft, ShutterbugConfig cfg) {
        MapView map = Bukkit.createMap(world);
        PhotoRecord record = new PhotoRecord(map.getId(), draft.world(), draft.x(), draft.y(), draft.z(),
                draft.yaw(), draft.pitch(), draft.author(), draft.takenAt(), draft.fov(), draft.reach(),
                draft.pixelSize(), draft.frame(), draft.name());
        byte[] pixels = withCaption(canvas(developed), developed.layout(), record, cfg.captionZone);
        prepare(map);
        map.addRenderer(new PhotoMapRenderer(pixels));
        try {
            store.savePhoto(record, developed.grid(), developed.gridWidth(), developed.gridHeight());
        } catch (IOException ex) {
            plugin.getLogger().warning(t("log-photo-save", ex.getMessage()));
        }
        if (cfg.savePngPreview) {
            exportPng(pixels, store.pngFile(record.id()));
        }
        return new Print(record, buildItem(map, record, cfg));
    }

    /** The 128 x 128 map indices the archived grid expands into, frame included. */
    public static byte[] canvas(Developed developed) {
        return ShutterbugFilm.rebuild(developed.grid(), developed.gridWidth(), developed.gridHeight(),
                developed.layout());
    }

    /** The caption stands 12 map pixels tall inside the 16 pixel strip, leaving two rows of air above and below. */
    public static int captionHeight() {
        return CAPTION_HEIGHT;
    }

    public static byte[] withCaption(byte[] pixels, Layout layout, PhotoRecord record, ZoneId zone) {
        if (layout.captionY() <= 0) {
            return pixels;
        }
        byte[] copy = pixels.clone();
        int x = layout.margin() + 1;
        int y = layout.captionY();
        CaptionBaker.bake(copy, ShutterbugFilm.MAP_SIZE, x, y, record.caption(zone), MapPalette.GRAY_2, CAPTION_HEIGHT);
        return copy;
    }

    private void prepare(MapView map) {
        // A photo is a fixed 128 x 128 canvas: at any closer scale the client draws its own zoom chrome around
        // it, which reads as a purple-black background eating the edges of the print.
        map.setScale(MapView.Scale.FARTHEST);
        map.setTrackingPosition(false);
        map.setUnlimitedTracking(false);
        for (MapRenderer renderer : new ArrayList<>(map.getRenderers())) {
            map.removeRenderer(renderer);
        }
    }

    /** The map a photo item is bound to, or {@code 0} when the stack is not a filled map. */
    public static int mapId(ItemStack item) {
        if (item == null || item.getType() != Material.FILLED_MAP
                || !(item.getItemMeta() instanceof MapMeta meta)) {
            return 0;
        }
        return meta.hasMapId() ? meta.getMapId() : 0;
    }

    public ItemStack buildItem(MapView map, PhotoRecord record, ShutterbugConfig cfg) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        if (!(item.getItemMeta() instanceof MapMeta meta)) {
            return item;
        }
        meta.setMapView(map);
        meta.displayName(CameraItems.upright(Component.text(fill(cfg.title, record))));
        List<Component> lines = new ArrayList<>();
        for (String line : cfg.lore) {
            lines.add(CameraItems.upright(Component.text(fill(line, record))));
        }
        meta.lore(lines);
        meta.getPersistentDataContainer().set(plugin.key("photo"), PersistentDataType.INTEGER, record.id());
        meta.getPersistentDataContainer().set(plugin.key("author"), PersistentDataType.STRING, record.author());
        meta.setItemModel(plugin.key("photo"));
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Gives a photo the sprite the pack ships for it, so a print is recognisable in the bar instead of looking
     * like any other filled map. Only archived map ids are touched: a plain world map keeps the vanilla look.
     *
     * @return whether the stack was changed, which is the caller's cue to write it back into its slot
     */
    public boolean stamp(ItemStack item) {
        if (item == null || item.getType() != Material.FILLED_MAP || !(item.getItemMeta() instanceof MapMeta meta)
                || !store.knows(mapId(item))) {
            return false;
        }
        NamespacedKey model = plugin.key("photo");
        if (model.equals(meta.getItemModel())) {
            return false;
        }
        meta.setItemModel(model);
        item.setItemMeta(meta);
        return true;
    }

    /**
     * Brings one stack up to the current namespace: a photo gets the sprite, a camera written before the rename
     * gets its tags and model moved over.
     *
     * @return whether the stack changed
     */
    public boolean upgrade(ItemStack item) {
        boolean stamped = stamp(item);
        return cameras().upgrade(item) || stamped;
    }

    /** Upgrades what a player is carrying, which is how prints and cameras made before the rename catch up. */
    public int upgradeAll(Player player) {
        PlayerInventory bag = player.getInventory();
        int changed = 0;
        for (int slot = 0; slot < bag.getSize(); slot++) {
            ItemStack item = bag.getItem(slot);
            if (upgrade(item)) {
                bag.setItem(slot, item);
                changed++;
            }
        }
        return changed;
    }

    public static String fill(String template, PhotoRecord record) {
        return template
                .replace("%id%", String.valueOf(record.id()))
                .replace("%author%", record.author())
                .replace("%date%", record.date())
                .replace("%world%", record.world())
                .replace("%x%", String.valueOf((int) Math.round(record.x())))
                .replace("%y%", String.valueOf((int) Math.round(record.y())))
                .replace("%z%", String.valueOf((int) Math.round(record.z())))
                .replace("%fov%", String.format(Locale.ROOT, "%.0f", record.fov()))
                .replace("%reach%", String.valueOf(record.reach()))
                .replace("%pixel-size%", String.valueOf(record.pixelSize()))
                .replace("%name%", record.named() ? record.name() : "unnamed");
    }

    /** Re-attaches renderers to photos that survived a restart, so wall art comes back. */
    public int refreshRenderers() {
        int attached = 0;
        for (World world : plugin.getServer().getWorlds()) {
            for (ItemFrame frame : world.getEntitiesByClass(ItemFrame.class)) {
                ItemStack held = frame.getItem();
                if (ensureRenderer(held)) {
                    attached++;
                }
                if (upgrade(held)) {
                    frame.setItem(held, false);
                }
            }
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            for (ItemStack item : player.getInventory().getContents()) {
                if (ensureRenderer(item)) {
                    attached++;
                }
            }
            attached += upgradeAll(player);
        }
        return attached;
    }

    public boolean ensureRenderer(ItemStack item) {
        if (item == null || item.getType() != Material.FILLED_MAP) {
            return false;
        }
        if (!(item.getItemMeta() instanceof MapMeta meta) || !meta.hasMapId()) {
            return false;
        }
        return ensureRenderer(meta.getMapId());
    }

    public boolean ensureRenderer(int mapId) {
        if (!store.knows(mapId)) {
            return false;
        }
        MapView map = Bukkit.getMap(mapId);
        if (map == null) {
            return false;
        }
        for (MapRenderer renderer : map.getRenderers()) {
            if (renderer instanceof PhotoMapRenderer) {
                return false;
            }
        }
        byte[] saved = store.pixels(mapId);
        if (saved == null) {
            plugin.getLogger().warning(t("log-photo-grid-missing", mapId));
            return false;
        }
        PhotoRecord record = store.record(mapId);
        byte[] pixels = saved;
        if (record != null) {
            pixels = withCaption(saved, Layout.of(record.frame()), record, plugin.config().captionZone);
        }
        prepare(map);
        map.addRenderer(new PhotoMapRenderer(pixels));
        return true;
    }

    /** Console-side exposure: shoot from fixed coordinates and write a PNG, no player involved. */
    public String shootAt(World world, Location eye, CameraSpec spec, File pngTarget) {
        ShutterbugConfig cfg = plugin.config();
        WorldCapture.Captured captured = WorldCapture.capture(world, eye, spec,
                new WorldCapture.Limits(cfg.maxChunks, cfg.maxCells), palette(),
                new WorldCapture.Actors(spec.entities(), cfg.entityLimit, null, cfg.entityExclude));
        if (captured == null) {
            return t("shoot-range-lower-cells");
        }
        Developed developed = develop(captured, spec, cfg, palette().table().snapshot());
        PhotoRecord draft = new PhotoRecord(0, world.getName(), eye.getX(), eye.getY(), eye.getZ(),
                eye.getYaw(), eye.getPitch(), "console", System.currentTimeMillis(),
                spec.fov(), spec.reach(), spec.pixelSize(), spec.frame(), null);
        PhotoRecord record = print(world, developed, draft, cfg).record();
        byte[] pixels = withCaption(canvas(developed), developed.layout(), record, cfg.captionZone);
        String status = t("photo-status", record.id(),
                captured.millis(), developed.millis(), developed.hits());
        if (pngTarget != null) {
            boolean written = exportPng(pixels, pngTarget);
            status = status + (written ? t("photo-exported", pngTarget.getName()) : t("photo-png-failed"));
        }
        return status;
    }

    public record Sample(Material material, int rgb, String kind, double distance) {
    }

    /** Walks the crosshair ray so admins can see which colour a block prints as. */
    public Sample sample(Player player, int reach) {
        Location eye = player.getEyeLocation();
        org.bukkit.util.Vector step = eye.getDirection();
        for (double t = 0.2; t < reach; t += 0.2) {
            Block block = player.getWorld().getBlockAt(
                    (int) Math.floor(eye.getX() + step.getX() * t),
                    (int) Math.floor(eye.getY() + step.getY() * t),
                    (int) Math.floor(eye.getZ() + step.getZ() * t));
            Material type = block.getType();
            if (type == Material.AIR) {
                continue;
            }
            BlockPalette.Entry entry = palette().lookup(type);
            String kind = entry == null ? "fallback"
                    : entry.kind() == PaletteTable.PASS ? "pass"
                    : entry.kind() == PaletteTable.TINT ? "tint" : "opaque";
            return new Sample(type, palette().colourOf(type), kind, t);
        }
        return null;
    }

    public static boolean exportPng(byte[] pixels, File target) {
        try {
            if (target.getParentFile() != null) {
                target.getParentFile().mkdirs();
            }
            return ImageIO.write(ShutterbugFilm.previewPng(pixels), "png", target);
        } catch (IOException ex) {
            return false;
        }
    }

    private void shutter(Player player, ShutterbugConfig cfg) {
        Location eye = player.getEyeLocation();
        if (cfg.playSounds) {
            player.playSound(eye, Sound.ENTITY_CAT_HISS, 2.4f, 1.0f);
            player.playSound(eye, Sound.ENTITY_COD_HURT, 2.4f, 1.1f);
        }
        player.getWorld().spawnParticle(Particle.FLASH, eye, 1, Color.fromRGB(0xFFF6E8));
        player.getWorld().spawnParticle(Particle.POOF, eye.getX(), eye.getY() - 0.2, eye.getZ(), 6, 0.08, 0.08, 0.08, 0.01);
        player.sendActionBar(Component.text(t("shoot-snap"), NamedTextColor.GOLD));
    }

    private static void say(Player player, NamedTextColor colour, String message) {
        player.sendMessage(Component.text(message, colour));
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }

    public void clearCooldown(UUID player) {
        cooldownUntil.remove(player);
    }

    public void forget(Player player) {
        cooldownUntil.remove(player.getUniqueId());
        developing.remove(player.getUniqueId());
    }

    public void shutdown() {
        workers.shutdownNow();
    }

    private BlockPalette palette() {
        return plugin.palette();
    }

    public long shots() {
        return shots;
    }

    public long lastCaptureMillis() {
        return lastCaptureMillis;
    }

    public long lastRenderMillis() {
        return lastRenderMillis;
    }

    public int lastHits() {
        return lastHits;
    }

    public int queue() {
        return inFlight.get();
    }

    /** A finished print: the record that was filed and the item that carries it. */
    public record Print(PhotoRecord record, ItemStack item) {
    }

    /** Output of the off-thread stage: the archived render grid plus telemetry. */
    public record Developed(byte[] grid, int gridWidth, int gridHeight, int hits, long millis, Layout layout) {
    }
}
