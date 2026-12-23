package dev.keri.shutterbug;

import dev.keri.shutterbug.camera.BlockPalette;
import dev.keri.shutterbug.command.ShutterbugCommand;
import dev.keri.shutterbug.crafting.CameraRecipes;
import dev.keri.shutterbug.gallery.GalleryBoard;
import dev.keri.shutterbug.gallery.GalleryCommand;
import dev.keri.shutterbug.gallery.GalleryViews;
import dev.keri.shutterbug.hd.HdCamera;
import dev.keri.shutterbug.hd.HdPrints;
import dev.keri.shutterbug.lang.Lang;
import dev.keri.shutterbug.pack.PackBuilder;
import dev.keri.shutterbug.photo.PhotoService;
import dev.keri.shutterbug.share.ShareViews;
import dev.keri.shutterbug.view.Viewfinders;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** Shutterbug - turn the view through a spyglass into a map-photo. */
public final class ShutterbugPlugin extends JavaPlugin {

    private ShutterbugConfig config;
    private BlockPalette palette;
    private dev.keri.shutterbug.camera.Skins skins;
    private PhotoService service;
    private Viewfinders viewfinders;
    private CameraRecipes recipes;
    private PackBuilder packs;
    private HdPrints hd;
    private HdCamera hdCamera;
    private ShareViews shares;
    private GalleryBoard gallery;
    private GalleryViews galleryViews;
    private YamlConfiguration paletteFile;
    private Lang lang = Lang.of(Lang.DEFAULT);

    /** The server scans {@code datapacks} before it loads plugins, so the print pool is written here and the
     *  painting variants it declares join the frozen registry on the next boot. */
    @Override
    public void onLoad() {
        adoptOldFolder();
        saveDefaultConfig();
        hd = new HdPrints(this);
        hd.install();
    }

    /**
     * The data folder is named after the plugin, so a rename leaves the old one behind. Whatever the new folder
     * does not have yet is copied over - the photo archive and the colour table cannot be reproduced - and the
     * old folder is left in place rather than deleted, since something may still be holding a file open.
     */
    private void adoptOldFolder() {
        File previous = new File(getDataFolder().getParentFile(), "Polaroid");
        if (!previous.isDirectory() || previous.equals(getDataFolder())) {
            return;
        }
        int moved = copyMissing(previous, getDataFolder());
        if (moved > 0) {
            getLogger().info("Took over " + moved + " file(s) from " + previous.getName()
                    + " - the old folder is left where it is");
        }
    }

    private int copyMissing(File from, File to) {
        if (!to.isDirectory() && !to.mkdirs()) {
            return 0;
        }
        File[] children = from.listFiles();
        if (children == null) {
            return 0;
        }
        int moved = 0;
        for (File child : children) {
            File target = new File(to, child.getName());
            if (child.isDirectory()) {
                moved += copyMissing(child, target);
            } else if (!target.exists()) {
                try {
                    java.nio.file.Files.copy(child.toPath(), target.toPath());
                    moved++;
                } catch (IOException ex) {
                    getLogger().warning("Could not take over " + child.getName() + ": " + ex);
                }
            }
        }
        return moved;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResource("palette.yml", false);
        config = readConfig();
        paletteFile = readPaletteFile();
        palette = BlockPalette.load(paletteFile.getConfigurationSection("overrides"),
                paletteFile.getConfigurationSection("entities"));
        palette.skins(skins());
        service = new PhotoService(this);
        service.store().load();
        service.reload();
        viewfinders = new Viewfinders(this);
        recipes = new CameraRecipes(this);
        recipes.register(config.defaults);
        packs = new PackBuilder(this);
        hdCamera = new HdCamera(this);
        String hash = packs.build();
        if (hash != null) {
            getLogger().info(t("log-pack-built", hash));
            getLogger().info(t("log-pack-host"));
        }
        getServer().getPluginManager().registerEvents(new ShutterbugListener(this), this);
        shares = new ShareViews(this);
        gallery = new GalleryBoard(getDataFolder(), getLogger());
        gallery.load();
        galleryViews = new GalleryViews(this, gallery);
        ShutterbugCommand executor = new ShutterbugCommand(this);
        PluginCommand command = getCommand("photo");
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
        PluginCommand share = getCommand("share");
        if (share != null) {
            share.setExecutor(executor);
            share.setTabCompleter(executor);
        }
        PluginCommand wall = getCommand("gallery");
        if (wall != null) {
            GalleryCommand galleryCommand = new GalleryCommand(galleryViews);
            wall.setExecutor(galleryCommand);
            wall.setTabCompleter(galleryCommand);
        }
        int revived = service.refreshRenderers();
        getServer().getScheduler().runTaskTimer(this, () -> viewfinders.tick(), 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, () -> {
            int attached = service.refreshRenderers();
            if (attached > 0) {
                getLogger().info(t("log-renderers-attached", attached));
            }
        }, config.rescanTicks * 2L, config.rescanTicks);
        getServer().getScheduler().runTaskTimer(this, () -> service.store().flush(),
                config.flushTicks * 2L, config.flushTicks);
        printBanner();
        getLogger().info(t("log-enabled", service.store().count(), revived));
    }

    private String t(String phrase, Object... args) {
        return lang.t(phrase, args);
    }

    /** The wordmark the console gets once, at startup. Run {@code node tools/banner.mjs SHUTTERBUG} to retune it. */
    private void printBanner() {
        getLogger().info(String.join("\n", " #### #   # #   # ##### ##### ##### ####  ####  #   #  ####",
                "#     #   # #   #   #     #   #     #   # #   # #   # #",
                "#     #   # #   #   #     #   #     #   # #   # #   # #",
                " ###  ##### #   #   #     #   ####  ####  ####  #  ##",
                "    # #   # #   #   #     #   #     # #   #   # #   # #   #",
                "    # #   # #   #   #     #   #     #  #  #   # #   # #   #",
                "####  #   #  ###    #     #   ##### #   # ####   ###   ####"));
    }

    @Override
    public void onDisable() {
        if (viewfinders != null) {
            viewfinders.clearAll();
        }
        if (recipes != null) {
            recipes.unregister();
        }
        if (service != null) {
            service.shutdown();
            service.store().flush();
        }
    }

    private ShutterbugConfig readConfig() {
        lang = Lang.load(this, wantedLanguage());
        ShutterbugConfig read = ShutterbugConfig.read(getConfig(), lang);
        if (service != null) {
            service.cameras().setLang(lang);
            service.cameras().frameStyles(read);
            service.cameras().vanilla(read.vanillaMode());
        }
        return read;
    }

    /**
     * The language the server is running in. A code written by {@code /photo lang} wins over
     * {@code language:} in config.yml, because saving that key would strip the comments around it.
     */
    private String wantedLanguage() {
        Path remembered = getDataFolder().toPath().resolve("language.txt");
        if (Files.isReadable(remembered)) {
            try {
                String code = Files.readString(remembered, StandardCharsets.UTF_8).trim();
                if (!code.isEmpty()) {
                    return code;
                }
            } catch (IOException ex) {
                getLogger().warning(t("log-language-read", ex.getMessage()));
            }
        }
        return getConfig().getString("language", "en");
    }

    /** The wording every player-facing phrase goes through. */
    public Lang lang() {
        return lang;
    }

    /**
     * Switches the wording at once and remembers the choice for the next boot.
     *
     * @return false when no phrase table exists under that code
     */
    public boolean setLanguage(String code) {
        if (!Lang.knows(this, code)) {
            return false;
        }
        String wanted = code.trim().toLowerCase(Locale.ROOT);
        try {
            getDataFolder().mkdirs();
            Files.writeString(getDataFolder().toPath().resolve("language.txt"), wanted, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            getLogger().warning(t("log-language-kept", ex.getMessage()));
        }
        config = readConfig();
        return true;
    }

    public boolean reloadAll() {
        reloadConfig();
        config = readConfig();
        paletteFile = readPaletteFile();
        palette = BlockPalette.load(paletteFile.getConfigurationSection("overrides"),
                paletteFile.getConfigurationSection("entities"));
        palette.skins(skins());
        service.reload();
        viewfinders.clearAll();
        recipes.register(config.defaults);
        return true;
    }

    /** The recorded player skins, which a photograph of a person is tinted from. */
    public dev.keri.shutterbug.camera.Skins skins() {
        if (skins == null) {
            skins = new dev.keri.shutterbug.camera.Skins(new File(getDataFolder(), "skins").toPath(), getLogger());
        }
        return skins;
    }

    private YamlConfiguration readPaletteFile() {
        File file = new File(getDataFolder(), "palette.yml");
        return file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    public ShutterbugConfig config() {
        return config;
    }

    public BlockPalette palette() {
        return palette;
    }

    public PhotoService service() {
        return service;
    }

    public Viewfinders viewfinders() {
        return viewfinders;
    }

    public CameraRecipes recipes() {
        return recipes;
    }

    public PackBuilder packs() {
        return packs;
    }

    public HdPrints hd() {
        return hd;
    }

    public HdCamera hdCamera() {
        return hdCamera;
    }

    public ShareViews shares() {
        return shares;
    }

    /** What is hung in the gallery, and the panels that show it. */
    public GalleryBoard gallery() {
        return gallery;
    }

    public GalleryViews galleryViews() {
        return galleryViews;
    }

    public ConfigurationSection cameraSection() {
        return getConfig().getConfigurationSection("cameras");
    }

    public NamespacedKey key(String name) {
        return new NamespacedKey(this, name);
    }
}
