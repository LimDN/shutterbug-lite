package dev.keri.shutterbug.photo;

import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import dev.keri.shutterbug.lang.Lang;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Photos live next to the plugin data: one archived render grid per exposure plus a YAML index.
 *
 * The grid is the raster at the resolution the ray tracer actually rendered at, so it is a quarter to a
 * thirteenth of the 16 KiB map canvas, and the canvas is rebuilt from it on read without losing a pixel.
 * Old 16 KiB {@code .map} files are folded into grids the first time they are read.
 *
 * The index is written in batches rather than per exposure: a shutter marks it dirty and the scheduler (or
 * shutdown) flushes it, so cost per photo stays flat as the archive grows. Naming flushes straight away,
 * because that is a deliberate player action that must not be lost to a crash.
 */
public final class PhotoStore {

    private static final String GRID_SUFFIX = ".grid";
    private static final String MAP_SUFFIX = ".map";
    /** gridWidth and gridHeight, big-endian, ahead of the indices. */
    private static final int HEADER_BYTES = 4;

    /** Why a name did not land. */
    public enum NameStatus {
        SET, TAKEN, INVALID, UNKNOWN
    }

    private final File folder;
    private final File indexFile;
    private final Logger logger;
    private final Lang lang;
    private YamlConfiguration index = new YamlConfiguration();
    private final Set<Integer> known = new LinkedHashSet<>();
    private final Map<String, Integer> byName = new LinkedHashMap<>();
    private boolean dirty;

    public PhotoStore(File dataFolder, Logger logger, Lang lang) {
        this.folder = new File(dataFolder, "photos");
        this.indexFile = new File(dataFolder, "photos.yml");
        this.logger = logger;
        this.lang = lang;
    }

    public void load() {
        if (!folder.exists() && !folder.mkdirs()) {
            logger.warning(lang.t("log-store-folder", folder.getAbsolutePath()));
        }
        if (indexFile.exists()) {
            index = YamlConfiguration.loadConfiguration(indexFile);
        }
        ConfigurationSection section = index.getConfigurationSection("photos");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                ConfigurationSection entry = section.getConfigurationSection(key);
                if (entry == null) {
                    logger.warning(lang.t("log-store-bad-entry", key));
                    continue;
                }
                try {
                    int id = Integer.parseInt(key);
                    known.add(id);
                    PhotoRecord record = PhotoRecord.read(id, entry);
                    if (record.named()) {
                        byName.put(record.name().toLowerCase(Locale.ROOT), id);
                    }
                } catch (NumberFormatException ignored) {
                    logger.warning(lang.t("log-store-bad-id", key));
                }
            }
        }
        File[] orphans = folder.listFiles((dir, name) -> name.endsWith(GRID_SUFFIX) || name.endsWith(MAP_SUFFIX));
        if (orphans != null) {
            for (File file : orphans) {
                String id = suffixOf(file.getName());
                try {
                    known.add(Integer.parseInt(id));
                } catch (NumberFormatException ignored) {
                    logger.warning(lang.t("log-store-bad-name", file.getName()));
                }
            }
        }
    }

    /** Files the archived grid. The caller keeps the 128 x 128 canvas it just built for the map itself. */
    public void savePhoto(PhotoRecord record, byte[] grid, int gridWidth, int gridHeight) throws IOException {
        Files.write(new File(folder, record.id() + GRID_SUFFIX).toPath(), header(gridWidth, gridHeight, grid));
        ConfigurationSection section = index.getConfigurationSection("photos." + record.id());
        if (section == null) {
            section = index.createSection("photos." + record.id());
        }
        record.write(section);
        known.add(record.id());
        if (record.named()) {
            byName.put(record.name().toLowerCase(Locale.ROOT), record.id());
        }
        dirty = true;
    }

    /** @return whether the archive still holds the picture, which is what makes a lost item recoverable */
    public boolean holds(int id) {
        return new File(folder, id + GRID_SUFFIX).exists() || new File(folder, id + MAP_SUFFIX).exists();
    }

    /**
     * @return the 128 x 128 map colour indices for a photo, without the caption, or {@code null}
     */
    public byte[] pixels(int id) {
        File grid = new File(folder, id + GRID_SUFFIX);
        if (grid.exists()) {
            return fromGrid(id, grid);
        }
        return fromLegacyMap(id);
    }

    private byte[] fromGrid(int id, File grid) {
        try {
            byte[] raw = Files.readAllBytes(grid.toPath());
            if (raw.length <= HEADER_BYTES) {
                logger.warning(lang.t("log-store-no-header", grid.getName()));
                return null;
            }
            int gridWidth = ((raw[0] & 0xFF) << 8) | (raw[1] & 0xFF);
            int gridHeight = ((raw[2] & 0xFF) << 8) | (raw[3] & 0xFF);
            if (raw.length != HEADER_BYTES + gridWidth * gridHeight) {
                logger.warning(lang.t("log-store-size", grid.getName()));
                return null;
            }
            byte[] indices = new byte[gridWidth * gridHeight];
            System.arraycopy(raw, HEADER_BYTES, indices, 0, indices.length);
            return ShutterbugFilm.rebuild(indices, gridWidth, gridHeight, layout(id));
        } catch (IOException ex) {
            logger.log(Level.WARNING, lang.t("log-store-read", grid.getName(), ex.getMessage()), ex);
            return null;
        }
    }

    /**
     * Reads a pre-grid 16 KiB file and folds it into a grid, which is exact: the canvas was a
     * nearest-neighbour expansion of the grid, and the caption and frame live outside the photo region.
     */
    private byte[] fromLegacyMap(int id) {
        File file = new File(folder, id + MAP_SUFFIX);
        if (!file.exists()) {
            return null;
        }
        try {
            byte[] canvas = Files.readAllBytes(file.toPath());
            if (canvas.length != ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE) {
                logger.warning(lang.t("log-store-pixels", id));
                return canvas;
            }
            PhotoRecord record = record(id);
            if (record == null) {
                return canvas;
            }
            Layout layout = Layout.of(record.frame());
            int grain = Math.max(1, record.pixelSize());
            int gridWidth = Math.max(8, layout.photoWidth() / grain);
            int gridHeight = Math.max(8, layout.photoHeight() / grain);
            byte[] grid = ShutterbugFilm.sampleGrid(canvas, gridWidth, gridHeight, layout);
            Files.write(new File(folder, id + GRID_SUFFIX).toPath(), header(gridWidth, gridHeight, grid));
            if (!file.delete()) {
                logger.warning(lang.t("log-store-old-file", file.getName()));
            }
            return canvas;
        } catch (IOException ex) {
            logger.log(Level.WARNING, lang.t("log-store-read", String.valueOf(id), ex.getMessage()), ex);
            return null;
        }
    }

    /** @return the layout a photo was framed with, defaulting when its index record is missing */
    private Layout layout(int id) {
        PhotoRecord record = record(id);
        return Layout.of(record == null ? "white" : record.frame());
    }

    private static String suffixOf(String fileName) {
        int cut = fileName.lastIndexOf('.');
        return fileName.substring(0, cut < 0 ? fileName.length() : cut);
    }

    private static byte[] header(int gridWidth, int gridHeight, byte[] grid) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(HEADER_BYTES + grid.length);
        try (DataOutputStream write = new DataOutputStream(out)) {
            write.writeShort(gridWidth);
            write.writeShort(gridHeight);
            write.write(grid);
        }
        return out.toByteArray();
    }

    /**
     * Files a name under a photo. Names are the lookup key, so they are unique regardless of case.
     *
     * @return what happened; {@link NameStatus#SET} also writes the index through immediately
     */
    public NameStatus rename(int id, String name) {
        if (!PhotoNames.valid(name)) {
            return NameStatus.INVALID;
        }
        String key = PhotoNames.key(name);
        Integer holder = byName.get(key);
        if (holder != null && holder != id) {
            return NameStatus.TAKEN;
        }
        PhotoRecord record = record(id);
        if (record == null) {
            return NameStatus.UNKNOWN;
        }
        ConfigurationSection section = index.getConfigurationSection("photos." + id);
        if (section == null) {
            section = index.createSection("photos." + id);
        }
        PhotoRecord renamed = record.withName(name);
        renamed.write(section);
        String previous = PhotoNames.key(record.name());
        if (previous != null && !previous.equals(key)) {
            byName.remove(previous);
        }
        byName.put(key, id);
        dirty = true;
        flush();
        return NameStatus.SET;
    }

    /** @return the photo carrying that name, or {@code -1} */
    public int byName(String name) {
        String key = PhotoNames.key(name);
        return key == null ? -1 : byName.getOrDefault(key, -1);
    }

    /** @return every filed name, oldest first, for tab completion and search suggestions */
    public List<String> names() {
        return new ArrayList<>(byName.keySet());
    }

    /** @return names starting with the prefix, for the "did you mean" line of a failed lookup */
    public List<String> namesStartingWith(String prefix) {
        String head = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : byName.entrySet()) {
            if (entry.getKey().startsWith(head)) {
                out.add(entry.getKey());
            }
        }
        return out;
    }

    public PhotoRecord record(int id) {
        ConfigurationSection section = index.getConfigurationSection("photos." + id);
        return section == null ? null : PhotoRecord.read(id, section);
    }

    public boolean knows(int id) {
        return known.contains(id);
    }

    public Set<Integer> ids() {
        return Collections.unmodifiableSet(known);
    }

    public int count() {
        return known.size();
    }

    public File pngFile(int id) {
        return new File(folder, id + ".png");
    }

    /** @return how many bytes the archive occupies, so {@code /photo info} can report it */
    public long bytesOnDisk() {
        File[] files = folder.listFiles();
        if (files == null) {
            return 0;
        }
        long total = indexFile.exists() ? indexFile.length() : 0;
        for (File file : files) {
            total += file.length();
        }
        return total;
    }

    /** Writes the index when a shutter or a rename left it dirty. */
    public void flush() {
        if (!dirty) {
            return;
        }
        try {
            index.save(indexFile);
            dirty = false;
        } catch (IOException ex) {
            logger.log(Level.WARNING, lang.t("log-store-save", ex.getMessage()), ex);
        }
    }
}
