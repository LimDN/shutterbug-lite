package dev.keri.shutterbug.share;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;

/**
 * Share ids handed out to chat. Clicking a line comes back here, so an item never travels through a
 * command string - only its number does. Entries expire, and the oldest go first when the table is full.
 */
public final class ShareBoard {

    public static final int CAP = 256;
    public static final long HOUR = 3_600_000L;

    /** One published item: the wording for chat plus a private copy of what was held. */
    public record Entry(int id, ShareCard card, ItemStack item, long publishedAt) {

        public Component line() {
            return card.line(id);
        }

        public boolean expired(long now, long ttlMillis) {
            return now - publishedAt > ttlMillis;
        }
    }

    private final Map<Integer, Entry> published = new LinkedHashMap<>();
    private final long ttlMillis;
    private int nextId = 1;

    public ShareBoard() {
        this(HOUR);
    }

    public ShareBoard(long ttlMillis) {
        this.ttlMillis = ttlMillis;
    }

    /** @return the entry chat should carry, holding a copy so later inventory edits cannot change it */
    public synchronized Entry publish(ShareCard card, ItemStack item) {
        Entry entry = new Entry(nextId++, card, item == null ? null : item.clone(), System.currentTimeMillis());
        published.put(entry.id(), entry);
        sweep(entry.publishedAt());
        return entry;
    }

    /** @return the shared item still on the board, or {@code null} once it has been forgotten */
    public synchronized Entry find(int id) {
        Entry entry = published.get(id);
        if (entry == null) {
            return null;
        }
        if (entry.expired(System.currentTimeMillis(), ttlMillis)) {
            published.remove(id);
            return null;
        }
        return entry;
    }

    public synchronized int size() {
        return published.size();
    }

    /** Called on every publish; keeps a chat spammer from growing the table past {@link #CAP}. */
    private void sweep(long now) {
        List<Integer> stale = new ArrayList<>();
        for (Entry entry : published.values()) {
            if (entry.expired(now, ttlMillis)) {
                stale.add(entry.id());
            }
        }
        for (Integer id : stale) {
            published.remove(id);
        }
        while (published.size() > CAP) {
            Iterator<Integer> oldest = published.keySet().iterator();
            if (!oldest.hasNext()) {
                return;
            }
            oldest.next();
            oldest.remove();
        }
    }
}
