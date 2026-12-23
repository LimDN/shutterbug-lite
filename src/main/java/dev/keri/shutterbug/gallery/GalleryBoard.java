package dev.keri.shutterbug.gallery;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * The wall: what is hung, in what order, and how much a single player may add in a day.
 *
 * <p>Only the listing lives here. The picture itself stays in {@link dev.keri.shutterbug.photo.PhotoStore}, so
 * taking a work off the wall never touches the photographer's original.
 */
public final class GalleryBoard {

    /** How the wall is ordered, cycled through by the hopper on the control row. */
    public enum Sort {
        NAME, LIKES, AUTHOR, RECENT;

        public Sort next() {
            Sort[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    private final File indexFile;
    private final Logger logger;
    private final Map<Integer, GalleryListing> hung = new LinkedHashMap<>();
    private int nextId = 1;

    public GalleryBoard(File dataFolder, Logger logger) {
        this.indexFile = new File(dataFolder, "gallery.yml");
        this.logger = logger;
    }

    public void load() {
        hung.clear();
        if (!indexFile.exists()) {
            return;
        }
        YamlConfiguration index = YamlConfiguration.loadConfiguration(indexFile);
        ConfigurationSection section = index.getConfigurationSection("listings");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(key);
            if (entry == null) {
                logger.warning("gallery.yml 里有一条记录不是段落，已跳过：" + key);
                continue;
            }
            try {
                int id = Integer.parseInt(key);
                hung.put(id, GalleryListing.read(id, entry));
                nextId = Math.max(nextId, id + 1);
            } catch (NumberFormatException ignored) {
                logger.warning("gallery.yml 里有一条记录的编号不是数字，已跳过：" + key);
            }
        }
    }

    /** Writes the whole wall; it is a small file and every change should survive a crash. */
    public void save() {
        YamlConfiguration index = new YamlConfiguration();
        for (GalleryListing listing : hung.values()) {
            listing.write(index.createSection("listings." + listing.id()));
        }
        try {
            index.save(indexFile);
        } catch (IOException ex) {
            logger.warning("画廊没能存档：" + ex.getMessage());
        }
    }

    public int size() {
        return hung.size();
    }

    public GalleryListing find(int id) {
        return hung.get(id);
    }

    /** Whether this photo is already on the wall, which is what makes a second push of it pointless. */
    public boolean holds(int photoId) {
        for (GalleryListing listing : hung.values()) {
            if (listing.photoId() == photoId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Hangs a photo.
     *
     * @return the listing, or {@code null} when that photo is already on the wall
     */
    public GalleryListing hang(int photoId, String author) {
        if (holds(photoId)) {
            return null;
        }
        GalleryListing listing =
                new GalleryListing(nextId++, photoId, author, System.currentTimeMillis(), Set.of());
        hung.put(listing.id(), listing);
        save();
        return listing;
    }

    /**
     * Takes a work down, but only for the person who hung it or whoever runs the gallery.
     *
     * @return false when the listing is unknown or the player may not remove it
     */
    public boolean remove(int id, String by, boolean admin) {
        GalleryListing listing = hung.get(id);
        if (listing == null || !listing.canRemove(by, admin)) {
            return false;
        }
        hung.remove(id);
        save();
        return true;
    }

    /**
     * Records or withdraws a vote.
     *
     * @return false when the listing is unknown or the vote stood as it was
     */
    public boolean vote(int id, String player, boolean like) {
        GalleryListing listing = hung.get(id);
        if (listing == null) {
            return false;
        }
        GalleryListing voted = listing.voted(player, like);
        if (voted == listing) {
            return false;
        }
        hung.put(id, voted);
        save();
        return true;
    }

    /**
     * The whole wall in the requested order.
     *
     * @param titles how to read a photo's name, since the gallery does not own the archive
     */
    public List<GalleryListing> ordered(Sort sort, IntFunction<String> titles) {
        Comparator<GalleryListing> order = switch (sort) {
            case NAME -> Comparator.comparing((GalleryListing listing) -> label(listing, titles),
                            Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                    .thenComparingInt(GalleryListing::photoId);
            case LIKES -> Comparator.comparingInt(GalleryListing::likes).reversed()
                    .thenComparingLong(GalleryListing::listedAt);
            case AUTHOR -> Comparator.comparing(GalleryListing::author, String.CASE_INSENSITIVE_ORDER)
                    .thenComparingLong(GalleryListing::listedAt);
            case RECENT -> Comparator.comparingLong(GalleryListing::listedAt).reversed();
        };
        List<GalleryListing> out = new ArrayList<>(hung.values());
        out.sort(order);
        return out;
    }

    /** @return how many pages a wall of this size needs */
    public static int pages(int size, int perPage) {
        return Math.max(1, (size + perPage - 1) / perPage);
    }

    /** One page of the wall, clamped so a stale page number cannot show an empty wall. */
    public List<GalleryListing> page(Sort sort, IntFunction<String> titles, int page, int perPage) {
        List<GalleryListing> all = ordered(sort, titles);
        int last = pages(all.size(), perPage);
        int wanted = Math.max(0, Math.min(last - 1, page));
        int from = wanted * perPage;
        int to = Math.min(all.size(), from + perPage);
        return new ArrayList<>(all.subList(from, to));
    }

    /** @return the page a listing sits on, or -1 when it is not on the wall */
    public int indexOf(Sort sort, IntFunction<String> titles, int listingId, int perPage) {
        List<GalleryListing> all = ordered(sort, titles);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id() == listingId) {
                return i / perPage;
            }
        }
        return -1;
    }

    /** The first moment of the current day, so a limit resets when the server's date turns over. */
    public static long dayStart(long now) {
        return LocalDate.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** @return how many works this player has hung since the given moment */
    public int hungSince(String author, long since) {
        int count = 0;
        for (GalleryListing listing : hung.values()) {
            if (listing.author().equalsIgnoreCase(author) && listing.listedAt() >= since) {
                count++;
            }
        }
        return count;
    }

    public boolean mayHang(String author, int limit, long since) {
        return limit <= 0 || hungSince(author, since) < limit;
    }

    /** The photographer's own handle for a work, or {@code null} when they never named it. */
    private static String label(GalleryListing listing, IntFunction<String> titles) {
        String title = titles.apply(listing.photoId());
        return title == null || title.isEmpty() ? null : title.toLowerCase(Locale.ROOT);
    }
}
