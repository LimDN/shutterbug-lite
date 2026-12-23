package dev.keri.shutterbug.command;

import dev.keri.shutterbug.ShutterbugConfig;
import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import dev.keri.shutterbug.hd.HdCamera;
import dev.keri.shutterbug.hd.HdPrints;
import dev.keri.shutterbug.hd.HdWall;
import dev.keri.shutterbug.photo.PhotoNames;
import dev.keri.shutterbug.photo.PhotoRecord;
import dev.keri.shutterbug.photo.PhotoService;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Art;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;

public final class ShutterbugCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of("shoot", "give", "sample", "dump", "list", "print", "name",
            "find", "share", "view", "hd", "hdpack", "pack", "config", "info", "language", "reload");

    /** How many config lines one reply carries before it asks for a narrower prefix. */
    private static final int CONFIG_PAGE = 40;

    /** Subcommands that take a photo handle, which is either a number or a filed name. */
    private static final List<String> HANDLE_SUBS = List.of("print", "name", "find", "hd");

    private final ShutterbugPlugin plugin;

    public ShutterbugCommand(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("share")) {
            if (args.length > 0) {
                say(sender, NamedTextColor.RED, t("use-share"));
                return true;
            }
            plugin.shares().broadcast(sender);
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(sender);
            case "shoot" -> shoot(sender);
            case "give" -> give(sender, args);
            case "sample" -> sample(sender);
            case "dump" -> dump(sender, args);
            case "list" -> list(sender, args);
            case "print" -> print(sender, args);
            case "name" -> name(sender, args);
            case "find" -> find(sender, args);
            case "share" -> plugin.shares().broadcast(sender);
            case "view" -> view(sender, args);
            case "hd" -> hd(sender, args);
            case "hdpack" -> hdpack(sender);
            case "pack" -> pack(sender);
            case "config" -> config(sender, args);
            case "info" -> info(sender);
            case "language" -> language(sender, args);
            case "reload" -> reload(sender);
            default -> help(sender);
        }
        return true;
    }

    /** Whatever a chat line pointed at: open the locked showcase for that share. */
    private void view(CommandSender sender, String[] args) {
        if (args.length < 2) {
            say(sender, NamedTextColor.RED, t("use-view"));
            return;
        }
        plugin.shares().view(sender, parseInt(args[1], -1));
    }

    /**
     * `/photo language <code>` - switch the wording at once and remember the choice, so a restart keeps
     * it. A code with no table behind it is refused rather than silently falling back.
     */
    private void language(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.admin")) {
            say(sender, NamedTextColor.RED, t("err-admin-permission"));
            return;
        }
        if (args.length < 2) {
            say(sender, NamedTextColor.GRAY, t("lang-current",
                    plugin.lang().code(), plugin.lang().size()));
            return;
        }
        if (!plugin.setLanguage(args[1])) {
            say(sender, NamedTextColor.RED,
                    t("lang-unknown", args[1]));
            return;
        }
        say(sender, NamedTextColor.GREEN,
                t("lang-switched", plugin.lang().code(), plugin.lang().size()));
    }

    private void help(CommandSender sender) {
        say(sender, NamedTextColor.GOLD, t("cmd-title"));
        say(sender, NamedTextColor.GRAY, t("cmd-give"));
        say(sender, NamedTextColor.GRAY, t("cmd-shoot"));
        say(sender, NamedTextColor.GRAY, t("cmd-sample"));
        say(sender, NamedTextColor.GRAY, t("cmd-dump"));
        say(sender, NamedTextColor.GRAY, t("cmd-list"));
        say(sender, NamedTextColor.GRAY, t("cmd-name"));
        say(sender, NamedTextColor.GRAY, t("cmd-find"));
        say(sender, NamedTextColor.GRAY, t("cmd-config"));
        say(sender, NamedTextColor.GRAY, t("cmd-share"));
        say(sender, NamedTextColor.GRAY, t("cmd-hd"));
        say(sender, NamedTextColor.GRAY, t("cmd-hdpack"));
        say(sender, NamedTextColor.GRAY, t("hd-restart-note"));
        say(sender, NamedTextColor.GRAY, t("cmd-how-to-frame"));
        say(sender, NamedTextColor.GRAY, t("cmd-framing-help"));
        say(sender, NamedTextColor.GRAY, t("tips-photo-frame"));
    }

    private void shoot(CommandSender sender) {
        Player player = player(sender);
        if (player == null) {
            return;
        }
        CameraSpec spec = plugin.service().cameras().resolve(player.getInventory().getItemInMainHand(),
                plugin.cameraSection());
        if (spec == null) {
            spec = plugin.service().cameras().resolve(player.getInventory().getItemInOffHand(), plugin.cameraSection());
        }
        if (spec == null) {
            say(sender, NamedTextColor.RED, t("cmd-no-camera"));
            return;
        }
        if (!player.hasPermission("shutterbug.shoot")) {
            say(sender, NamedTextColor.RED, t("err-shoot-permission"));
            return;
        }
        plugin.service().shoot(player, spec);
    }

    private void give(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.give")) {
            say(sender, NamedTextColor.RED, t("need-give"));
            return;
        }
        Material material = args.length > 1 ? Material.matchMaterial(args[1].toUpperCase(Locale.ROOT))
                : Material.SPYGLASS;
        if (material == null || material == Material.AIR) {
            say(sender, NamedTextColor.RED, t("cmd-unknown-material", args[1]));
            return;
        }
        int amount = args.length > 2 ? Math.max(1, Math.min(64, parseInt(args[2], 1))) : 1;
        CameraSpec spec = plugin.service().cameras().fromConfig(material, plugin.cameraSection());
        if (spec == null) {
            spec = plugin.config().defaults;
        }
        ItemStack camera = plugin.service().cameras().build(material, spec, amount);
        if (sender instanceof Player player) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(camera);
            for (ItemStack spill : leftover.values()) {
                player.getWorld().dropItem(player.getLocation(), spill);
            }
            say(sender, NamedTextColor.GREEN, t("cmd-given-camera", material.name()));
        } else {
            say(sender, NamedTextColor.RED, t("cmd-console-no-inventory"));
        }
    }

    private void sample(CommandSender sender) {
        Player player = player(sender);
        if (player == null) {
            return;
        }
        PhotoService.Sample hit = plugin.service().sample(player, 96);
        if (hit == null) {
            say(sender, NamedTextColor.YELLOW, t("sample-no-block"));
            return;
        }
        String hex = String.format("#%06X", hit.rgb());
        boolean known = plugin.palette().lookup(hit.material()) != null;
        say(sender, NamedTextColor.GREEN, t("cmd-sample-line", hit.material().name(), hex, hit.kind(),
                String.format(Locale.ROOT, "%.1f", hit.distance()))
                + (known ? "" : t("cmd-sample-unknown")));
    }

    private void dump(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.admin")) {
            say(sender, NamedTextColor.RED, t("need-admin"));
            return;
        }
        ShutterbugConfig config = plugin.config();
        CameraSpec spec = config.defaults;
        World world;
        Location eye;
        if (args.length >= 7) {
            world = Bukkit.getWorld(args[1]);
            if (world == null) {
                say(sender, NamedTextColor.RED, t("cmd-no-world", args[1]));
                return;
            }
            eye = new Location(world, parseDouble(args[2], 0), parseDouble(args[3], 0), parseDouble(args[4], 0),
                    (float) parseDouble(args[5], 0), (float) parseDouble(args[6], 0));
            if (args.length > 7) {
                spec = spec.with("fov", parseDouble(args[7], spec.fov()));
            }
            if (args.length > 8) {
                spec = spec.with("reach", (int) parseDouble(args[8], spec.reach()));
            }
        } else if (sender instanceof Player player) {
            world = player.getWorld();
            eye = player.getEyeLocation();
        } else {
            say(sender, NamedTextColor.RED, t("cmd-console-needs-coords"));
            return;
        }
        String name = "dump-" + System.currentTimeMillis() + ".png";
        File target = new File(plugin.getDataFolder(), "dump" + File.separator + name);
        say(sender, NamedTextColor.YELLOW, plugin.service().shootAt(world, eye, spec, target));
    }

    private void list(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.shoot")) {
            return;
        }
        List<Integer> ids = new ArrayList<>(plugin.service().store().ids());
        ids.sort((a, b) -> Integer.compare(b, a));
        int page = Math.max(1, parseInt(args.length > 1 ? args[1] : "1", 1));
        int perPage = 10;
        int from = (page - 1) * perPage;
        if (from >= ids.size()) {
            say(sender, NamedTextColor.YELLOW, t("cmd-list-no-page", page, ids.size()));
            return;
        }
        say(sender, NamedTextColor.GOLD, t("cmd-list-head", ids.size(), page));
        for (int i = from; i < Math.min(ids.size(), from + perPage); i++) {
            PhotoRecord record = plugin.service().store().record(ids.get(i));
            if (record == null) {
                say(sender, NamedTextColor.GRAY, t("cmd-list-missing", ids.get(i)));
                continue;
            }
            say(sender, NamedTextColor.GRAY, "#" + record.id() + (record.named() ? " " + record.name() : "")
                    + " - " + record.author() + " - " + record.date() + " - " + record.world() + " - "
                    + record.frame());
        }
    }

    private void print(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.give")) {
            say(sender, NamedTextColor.RED, t("need-give"));
            return;
        }
        if (args.length < 2) {
            say(sender, NamedTextColor.RED, t("use-print"));
            return;
        }
        int id = resolve(args[1]);
        PhotoRecord record = id >= 0 ? plugin.service().store().record(id) : null;
        if (record == null || !plugin.service().ensureRenderer(id)) {
            say(sender, NamedTextColor.RED, t("cmd-print-no-data", args[1]));
            return;
        }
        if (!(sender instanceof Player player)) {
            say(sender, NamedTextColor.RED, t("cmd-console-no-item"));
            return;
        }
        ItemStack photo = plugin.service().buildItem(Bukkit.getMap(id), record, plugin.config());
        player.getInventory().addItem(photo);
        plugin.service().ensureRenderer(id);
        say(sender, NamedTextColor.GREEN, t("cmd-printed", id));
    }

    /**
     * Files a handle under a photo. Names are the archive's lookup key, so they are ASCII, short and unique
     * regardless of case - the chat line the shutter sends off is a prefilled version of this command.
     */
    private void name(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.name")) {
            say(sender, NamedTextColor.RED, t("need-name"));
            return;
        }
        if (args.length < 3) {
            say(sender, NamedTextColor.RED, t("use-name"));
            return;
        }
        // The whole tail is the wanted name, so a space in it lands as an invalid name instead of a silent truncation.
        String wanted = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        int id = resolve(args[1]);
        if (id < 0 || plugin.service().store().record(id) == null) {
            say(sender, NamedTextColor.RED, t("cmd-no-photo", args[1]));
            return;
        }
        switch (plugin.service().store().rename(id, wanted)) {
            case SET -> say(sender, NamedTextColor.GREEN, t("cmd-renamed", id, wanted));
            case TAKEN -> say(sender, NamedTextColor.RED, t("cmd-name-taken", wanted));
            case INVALID -> say(sender, NamedTextColor.RED, t("photo-name-hint", PhotoNames.MAX_LENGTH));
            case UNKNOWN -> say(sender, NamedTextColor.RED, t("cmd-name-unknown", id));
        }
    }

    /** Looks a photo up by name or number and offers the print again, which is how a lost item is recovered. */
    private void find(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.shoot")) {
            return;
        }
        if (args.length < 2) {
            say(sender, NamedTextColor.RED, t("use-find"));
            return;
        }
        int id = resolve(args[1]);
        PhotoRecord record = id >= 0 ? plugin.service().store().record(id) : null;
        if (record == null) {
            List<String> close = plugin.service().store().namesStartingWith(args[1]);
            say(sender, NamedTextColor.YELLOW, t("cmd-find-none", args[1])
                    + (close.isEmpty() ? "" : t("cmd-find-close", String.join(" / ", close))));
            return;
        }
        say(sender, NamedTextColor.GOLD, t("cmd-find-head", record.named() ? record.name() : t("photo-unnamed"), record.id()));
        say(sender, NamedTextColor.GRAY, t("cmd-find-where", record.author(), record.date(), record.world(),
                (int) Math.round(record.x()), (int) Math.round(record.y()), (int) Math.round(record.z())));
        say(sender, NamedTextColor.GRAY, t("cmd-find-light", plugin.config().frameLabel(record.frame()),
                String.format(Locale.ROOT, "%.0f", record.fov()), record.reach(), record.pixelSize()));
        say(sender, plugin.service().store().holds(record.id()) ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                plugin.service().store().holds(record.id()) ? t("cmd-find-held")
                        : t("cmd-find-lost", record.id()));
        sender.sendMessage(reprintLine(record));
    }

    /** @return the number a handle points at, or {@code -1}; a bare number always wins as a number */
    private int resolve(String handle) {
        int id = parseInt(handle, -1);
        return id >= 0 ? id : plugin.service().store().byName(handle);
    }

    private Component reprintLine(PhotoRecord record) {
        return Component.text(t("photo-reprint-click"), NamedTextColor.YELLOW)
                .clickEvent(ClickEvent.runCommand("/photo print " + record.id()))
                .hoverEvent(HoverEvent.showText(Component.text(t("photo-reprint-hover", record.id()), NamedTextColor.WHITE)));
    }

    private void hd(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.give")) {
            say(sender, NamedTextColor.RED, t("need-give"));
            return;
        }
        if (!plugin.config().hdEnabled) {
            say(sender, NamedTextColor.RED, t("hd-disabled"));
            return;
        }
        if (args.length < 2) {
            say(sender, NamedTextColor.RED, t("use-hd"));
            return;
        }
        int id = resolve(args[1]);
        PhotoRecord record = id >= 0 ? plugin.service().store().record(id) : null;
        if (record == null) {
            say(sender, NamedTextColor.RED, t("cmd-no-photo", args[1]));
            return;
        }
        World world = Bukkit.getWorld(record.world());
        if (world == null) {
            say(sender, NamedTextColor.RED, t("cmd-hd-world-out", record.world()));
            return;
        }
        int blocks = plugin.hd().blocks();
        if (!HdPrints.isPaintable(blocks)) {
            say(sender, NamedTextColor.RED, t("cmd-hd-size", blocks));
            return;
        }
        int slot = plugin.hd().reserve(id);
        Art art = plugin.hd().art(slot);
        if (art == null) {
            say(sender, NamedTextColor.YELLOW, t("cmd-hd-slot-cold", slot));
            return;
        }
        // The registry entry, not hd.size, decides how much wall the print can occupy: a pack that was
        // written for one edge and loaded as another would otherwise ask for space the painting never uses.
        int wide = art.getBlockWidth();
        int tall = art.getBlockHeight();
        if (wide != blocks || tall != blocks) {
            say(sender, NamedTextColor.YELLOW, t("cmd-hd-size-mismatch", blocks, wide, tall));
        }
        CameraSpec spec = plugin.config().defaults.with("fov", record.fov()).with("reach", record.reach())
                .with("frame", record.frame());
        Location eye = new Location(world, record.x(), record.y(), record.z(), record.yaw(), record.pitch());
        HdCamera.Job job;
        try {
            job = plugin.hdCamera().prepare(world, eye, spec, Layout.of(record.frame()), blocks, record.caption(plugin.config().captionZone));
        } catch (RuntimeException ex) {
            say(sender, NamedTextColor.RED, t("cmd-hd-read-fail", ex.getMessage()));
            return;
        }
        if (job == null) {
            say(sender, NamedTextColor.YELLOW, t("shoot-range-lower-reach"));
            return;
        }
        say(sender, NamedTextColor.GOLD, t("cmd-hd-start", id, blocks, blocks * 16));
        long started = System.currentTimeMillis();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            BufferedImage image;
            try {
                image = plugin.hdCamera().paint(job);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning(t("log-hd-render-failed", String.valueOf(ex)));
                Bukkit.getScheduler().runTask(plugin,
                        () -> say(sender, NamedTextColor.RED, t("hd-render-failed")));
                return;
            }
            long millis = System.currentTimeMillis() - started;
            Bukkit.getScheduler().runTask(plugin, () -> hang(sender, id, slot, art, blocks, image, millis));
        });
    }

    /** Back on the main thread: store the texture, then try to hang it where the player is looking. */
    private void hang(CommandSender sender, int photoId, int slot, Art art, int blocks, BufferedImage image,
                      long millis) {
        int wide = art.getBlockWidth();
        int tall = art.getBlockHeight();
        if (plugin.hd().put(photoId, slot, image) < 0) {
            say(sender, NamedTextColor.RED, t("hd-artwork-unwritable"));
            return;
        }
        // The artwork a painting reads lives in the resource pack, not the datapack, so a reprint has to
        // reissue the pack or every viewer sees a missing texture where the photo should be.
        plugin.packs().refresh();
        if (!(sender instanceof Player player)) {
            say(sender, NamedTextColor.GREEN, t("cmd-hd-console-done", photoId, slot, blocks * 16, millis));
            return;
        }
        HdWall.Spot spot = HdWall.find(player, wide, tall, 32);
        if (spot == null) {
            say(sender, NamedTextColor.YELLOW, t("cmd-hd-no-wall", millis, wide, tall));
            return;
        }
        Painting painting = HdWall.hang(spot, art);
        if (painting == null) {
            say(sender, NamedTextColor.YELLOW, t("hd-wall-too-small"));
            return;
        }
        say(sender, NamedTextColor.GREEN, t("cmd-hd-hung", photoId, blocks * 16, millis, slot, wide, tall));
        say(sender, NamedTextColor.GRAY, t("pack-reload-tip"));
    }

    private void hdpack(CommandSender sender) {
        if (!sender.hasPermission("shutterbug.admin")) {
            say(sender, NamedTextColor.RED, t("need-admin"));
            return;
        }
        plugin.hd().install();
        for (String line : plugin.hd().describe()) {
            say(sender, NamedTextColor.GRAY, line);
        }
        say(sender, NamedTextColor.YELLOW, t("hd-reload-useless"));
    }

    private void pack(CommandSender sender) {
        if (!sender.hasPermission("shutterbug.admin")) {
            say(sender, NamedTextColor.RED, t("need-admin"));
            return;
        }
        String hash = plugin.packs().build();
        if (hash == null) {
            say(sender, NamedTextColor.RED, t("pack-write-failed"));
            return;
        }
        say(sender, NamedTextColor.GREEN, t("pack-exported"));
        say(sender, NamedTextColor.GRAY, "sha1 " + hash);
        say(sender, NamedTextColor.GRAY, t("pack-host-it"));
    }

    private void info(CommandSender sender) {
        PhotoService service = plugin.service();
        ShutterbugConfig config = plugin.config();
        say(sender, NamedTextColor.GOLD, t("cmd-info-title", plugin.getDescription().getVersion()));
        say(sender, NamedTextColor.GRAY, t("cmd-info-usage", service.shots(), service.queue(),
                service.store().count(), plugin.viewfinders().count(), plugin.shares().published()));
        say(sender, NamedTextColor.GRAY, t("cmd-info-archive",
                String.format(Locale.ROOT, "%.1f", service.store().bytesOnDisk() / 1024.0),
                service.store().names().size(), config.flushTicks));
        say(sender, NamedTextColor.GRAY, t("cmd-info-last", service.lastCaptureMillis(), service.lastRenderMillis(),
                service.lastHits()));
        say(sender, NamedTextColor.GRAY, t("cmd-info-camera", config.defaults.id(), config.defaults.fov(),
                config.defaults.reach(), config.frameLabel(config.defaults.frame())));
        int unresolved = plugin.palette().unresolved().size();
        say(sender, unresolved == 0 ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                t("cmd-info-palette", unresolved) + (unresolved == 0 ? "" : t("cmd-info-palette-hint")));
    }

    /**
     * <pre>/photo config [key] [value]</pre>
     *
     * Reads and writes any setting the plugin runs on, without anyone opening a file: the value goes into
     * config.yml and the config is re-read on the spot, so it holds from the next action rather than the next
     * restart. Two things are baked in before plugins load - the painting pool and the scanned datapacks - and
     * those say so instead of pretending to apply.
     */
    private void config(CommandSender sender, String[] args) {
        if (!sender.hasPermission("shutterbug.admin")) {
            say(sender, NamedTextColor.RED, t("need-admin"));
            return;
        }
        if (args.length < 2) {
            listConfig(sender, "");
            return;
        }
        String key = args[1].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            showConfig(sender, key);
            return;
        }
        setConfig(sender, key, String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
    }

    /**
     * Every leaf the config holds, so an operator can see what is even settable. Keys that only the shipped
     * defaults carry are included: Paper treats the jar's config.yml as the default layer, so a setting the
     * server has never needed to write is still live and settable.
     */
    private void listConfig(CommandSender sender, String prefix) {
        var file = plugin.getConfig();
        List<String> keys = new ArrayList<>();
        for (String key : file.getKeys(true)) {
            if (!key.startsWith(prefix) || file.get(key) instanceof ConfigurationSection
                    || keys.contains(key)) {
                continue;
            }
            keys.add(key);
        }
        if (file.getDefaults() != null) {
            for (String key : file.getDefaults().getKeys(true)) {
                if (key.startsWith(prefix) && !keys.contains(key)) {
                    keys.add(key);
                }
            }
        }
        java.util.Collections.sort(keys);
        say(sender, NamedTextColor.GOLD, t("cfg-list-head", keys.size())
                + (prefix.isEmpty() ? "" : " under " + prefix));
        int shown = 0;
        for (String key : keys) {
            if (shown++ == CONFIG_PAGE) {
                say(sender, NamedTextColor.GRAY, t("cfg-list-more", keys.size() - CONFIG_PAGE));
                break;
            }
            say(sender, NamedTextColor.GRAY, key + ": " + display(file.get(key)));
        }
    }

    private void showConfig(CommandSender sender, String key) {
        var file = plugin.getConfig();
        Object value = file.get(key);
        if (value instanceof ConfigurationSection section) {
            listConfig(sender, key + ".");
            return;
        }
        if (value == null && !file.isSet(key)) {
            say(sender, NamedTextColor.YELLOW, t("cfg-unknown", key));
            return;
        }
        say(sender, NamedTextColor.GREEN, key + ": " + display(value));
    }

    private void setConfig(CommandSender sender, String key, String raw) {
        var file = plugin.getConfig();
        boolean known = file.isSet(key) || file.get(key) != null;
        Object before = file.get(key);
        if (before instanceof ConfigurationSection) {
            listConfig(sender, key + ".");
            say(sender, NamedTextColor.RED, t("cfg-is-section", key));
            return;
        }
        Object value = typedValue(raw);
        if (value instanceof String text && text.isEmpty()) {
            say(sender, NamedTextColor.RED, t("use-config", key));
            return;
        }
        file.set(key, value);
        plugin.saveConfig();
        plugin.reloadAll();
        say(sender, NamedTextColor.GREEN, t("cfg-set", key, display(before), display(value)));
        if (!known) {
            say(sender, NamedTextColor.YELLOW, t("cfg-new-key", key));
        }
        if (key.startsWith("hd.") || key.startsWith("resources.pack-hash")) {
            say(sender, NamedTextColor.YELLOW, t("hd-reload-useless"));
        }
        if (key.equals("mode")) {
            say(sender, NamedTextColor.GRAY, t("cfg-mode-now", plugin.config().mode));
        }
    }

    /** @return the text as the type it reads as, so a number does not land in config.yml inside quotes */
    static Object typedValue(String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        if (raw.equalsIgnoreCase("true") || raw.equalsIgnoreCase("false")) {
            return Boolean.valueOf(raw);
        }
        if (raw.matches("-?\\d+")) {
            try {
                return Long.valueOf(raw);
            } catch (NumberFormatException ex) {
                return raw;
            }
        }
        if (raw.matches("-?\\d*\\.\\d+")) {
            return Double.valueOf(raw);
        }
        if (raw.matches("(?i)\\[.*\\]")) {
            List<String> parts = new ArrayList<>();
            for (String part : raw.substring(1, raw.length() - 1).split(",")) {
                if (!part.isBlank()) {
                    parts.add(part.trim().replaceAll("^\"|\"$", ""));
                }
            }
            return parts;
        }
        return raw;
    }

    private static String display(Object value) {
        if (value == null) {
            return "(unset)";
        }
        if (value instanceof List<?> list) {
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < list.size(); i++) {
                out.append(i == 0 ? "" : ", ").append(list.get(i));
            }
            return out.append(']').toString();
        }
        return String.valueOf(value);
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("shutterbug.admin")) {
            say(sender, NamedTextColor.RED, t("need-admin"));
            return;
        }
        plugin.reloadAll();
        say(sender, NamedTextColor.GREEN, t("cmd-reloaded"));
    }

    private Player player(CommandSender sender) {
        if (sender instanceof Player player) {
            return player;
        }
        say(sender, NamedTextColor.RED, t("cmd-in-game-only"));
        return null;
    }

    private static void say(CommandSender sender, NamedTextColor colour, String message) {
        sender.sendMessage(Component.text(message, colour));
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static double parseDouble(String raw, double fallback) {
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(SUBS, args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            List<String> materials = new ArrayList<>();
            if (plugin.cameraSection() != null) {
                for (String key : plugin.cameraSection().getKeys(false)) {
                    materials.add(key.toLowerCase(Locale.ROOT));
                }
            }
            return filter(materials, args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("config")) {
            return filter(new ArrayList<>(plugin.getConfig().getKeys(true)), args[1]);
        }
        if (args.length == 2 && isHandleSub(args[0])) {
            return filter(handles(), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("dump") && !(sender instanceof Player)) {
            List<String> worlds = new ArrayList<>();
            for (World world : Bukkit.getWorlds()) {
                worlds.add(world.getName());
            }
            return filter(worlds, args[1]);
        }
        return List.of();
    }

    private static boolean isHandleSub(String sub) {
        for (String candidate : HANDLE_SUBS) {
            if (candidate.equalsIgnoreCase(sub)) {
                return true;
            }
        }
        return false;
    }

    /** @return every way a photo can be addressed: its number first, then the names filed in the archive */
    private List<String> handles() {
        List<String> out = new ArrayList<>();
        for (Integer id : plugin.service().store().ids()) {
            out.add(String.valueOf(id));
        }
        out.addAll(plugin.service().store().names());
        return out;
    }

    private static List<String> filter(List<String> options, String prefix) {
        String head = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(head)) {
                out.add(option);
            }
        }
        return out;
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }
}
