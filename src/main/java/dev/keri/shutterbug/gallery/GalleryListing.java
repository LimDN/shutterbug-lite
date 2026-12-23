package dev.keri.shutterbug.gallery;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * One artwork hung in the gallery: which photo it is, who put it up, when, and who has liked it.
 * Votes are kept as lower-cased names so nobody can vote twice by changing their capitalisation.
 */
public record GalleryListing(int id, int photoId, String author, long listedAt, Set<String> votes) {

    public GalleryListing {
        votes = Set.copyOf(votes);
    }

    /** @return how many players have liked this artwork */
    public int likes() {
        return votes.size();
    }

    public boolean likedBy(String player) {
        return player != null && votes.contains(player.toLowerCase(Locale.ROOT));
    }

    /**
     * Adds or takes back one vote.
     *
     * @return the listing as it should now stand, or this one when the vote was already recorded
     */
    public GalleryListing voted(String player, boolean like) {
        if (player == null || player.isEmpty()) {
            return this;
        }
        String who = player.toLowerCase(Locale.ROOT);
        Set<String> next = new LinkedHashSet<>(votes);
        boolean changed = like ? next.add(who) : next.remove(who);
        return changed ? new GalleryListing(id, photoId, author, listedAt, next) : this;
    }

    /** Who is allowed to take it down: the one who hung it, or whoever runs the gallery. */
    public boolean canRemove(String player, boolean admin) {
        return admin || (player != null && player.equalsIgnoreCase(author));
    }

    public void write(ConfigurationSection section) {
        section.set("photo", photoId);
        section.set("author", author);
        section.set("listed-at", listedAt);
        section.set("likes", votes.stream().sorted().toList());
    }

    public static GalleryListing read(int id, ConfigurationSection section) {
        Set<String> votes = new LinkedHashSet<>();
        List<String> stored = section.getStringList("likes");
        for (String name : stored) {
            votes.add(name.toLowerCase(Locale.ROOT));
        }
        return new GalleryListing(id, section.getInt("photo"), section.getString("author", "?"),
                section.getLong("listed-at"), votes);
    }
}
