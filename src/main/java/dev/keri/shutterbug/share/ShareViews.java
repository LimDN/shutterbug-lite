package dev.keri.shutterbug.share;

import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.photo.PhotoRecord;
import dev.keri.shutterbug.photo.PhotoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.map.MapView;

/**
 * The share flow on the Bukkit side: read what is in a hand, tell the server about it, and open the
 * locked hopper that shows the item to whoever clicks the line.
 */
public final class ShareViews {

    /** The middle slot of a hopper, which is where the shown item sits. */
    private static final int MIDDLE = 2;

    private final ShutterbugPlugin plugin;
    private final ShareBoard board = new ShareBoard();

    public ShareViews(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    /** How many shares are still clickable; the plugin keeps the copies in memory only. */
    public int published() {
        return board.size();
    }

    /** `/share` - publish the held item and put the line in everyone's chat. */
    public void broadcast(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            say(sender, NamedTextColor.RED, t("share-console-nothing"));
            return;
        }
        if (!player.hasPermission("shutterbug.share")) {
            say(sender, NamedTextColor.RED, t("err-share-permission"));
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (isEmpty(held)) {
            held = player.getInventory().getItemInOffHand();
        }
        if (isEmpty(held)) {
            say(sender, NamedTextColor.RED, t("share-nothing-held"));
            return;
        }
        ShareBoard.Entry entry = board.publish(describe(player.getName(), held), held);
        plugin.getServer().broadcast(entry.line());
        player.playSound(player.getEyeLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.7f);
        player.sendActionBar(Component.text(t("share-published"), NamedTextColor.GREEN));
    }

    /** The click target: a hopper with the shared piece locked in the middle, nothing to take. */
    public void view(CommandSender sender, int shareId) {
        if (!(sender instanceof Player player)) {
            say(sender, NamedTextColor.RED, t("share-console-no-screen"));
            return;
        }
        ShareBoard.Entry entry = board.find(shareId);
        if (entry == null || entry.item() == null) {
            say(sender, NamedTextColor.YELLOW, t("share-expired"));
            return;
        }
        Showcase showcase = new Showcase();
        Inventory panel = Bukkit.createInventory(showcase, InventoryType.HOPPER, heading(entry.card()));
        showcase.attach(panel);
        panel.setItem(MIDDLE, entry.item().clone());
        int map = PhotoService.mapId(entry.item());
        if (map > 0) {
            showMap(player, map);
        }
        player.openInventory(panel);
    }

    public static boolean isLocked(InventoryHolder holder) {
        return holder instanceof Showcase;
    }

    /** Map pictures come from cached map data, so the viewer needs the packet before a tooltip can paint. */
    private void showMap(Player viewer, int mapId) {
        plugin.service().ensureRenderer(mapId);
        MapView map = Bukkit.getMap(mapId);
        if (map == null) {
            return;
        }
        viewer.sendMap(map);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (viewer.isOnline()) {
                viewer.sendMap(map);
            }
        }, 5L);
    }

    private Component heading(ShareCard card) {
        return Component.text(t("share-heading"), NamedTextColor.GRAY)
                .append(Component.text(card.author(), NamedTextColor.WHITE))
                .append(Component.text(" - ", NamedTextColor.DARK_GRAY))
                .append(card.title().color(NamedTextColor.GOLD));
    }

    /** Turn an item into what chat should say about it, pulling in whatever the plugin knows. */
    private ShareCard describe(String author, ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        List<String> facts = new ArrayList<>();
        ShareCard.Kind kind = ShareCard.Kind.ITEM;
        int map = PhotoService.mapId(item);
        PhotoRecord record = map > 0 ? plugin.service().store().record(map) : null;
        if (record != null) {
            kind = ShareCard.Kind.PHOTO;
            facts.add(t("share-photo-line", record.id(), record.author(), record.date()));
            facts.add(t("share-coords-line", record.world(), (int) Math.round(record.x()),
                    (int) Math.round(record.y()), (int) Math.round(record.z())));
            facts.add(t("share-light-line", Math.round(record.fov()), record.reach(),
                    record.pixelSize(), plugin.config().frameLabel(record.frame())));
        }
        CameraSpec spec = plugin.service().cameras().resolve(item, plugin.cameraSection());
        if (spec != null) {
            facts.add(t("share-camera-line", spec.id(),
                    Math.round(spec.fov()), spec.reach(), spec.pixelSize(),
                    String.format(Locale.ROOT, "%.2f", spec.exposure()),
                    plugin.config().frameLabel(spec.frame())));
            facts.add(t("share-shutter-line", spec.cooldownSeconds(), spec.developTicks()));
        }
        if (meta != null) {
            for (NamespacedKey key : meta.getPersistentDataContainer().getKeys()) {
                facts.add(t("share-tag", key));
            }
        }
        return new ShareCard(author, kind, item.getType().getKey().toString(),
                item.getType().translationKey(), meta == null ? null : plain(meta.displayName()),
                item.getAmount(), facts, plugin.lang());
    }

    /** Our own items carry plain text names; anything fancier falls back to the client-side translation. */
    private static String plain(Component component) {
        return component instanceof TextComponent text ? text.content() : null;
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR;
    }

    private static void say(CommandSender sender, NamedTextColor colour, String message) {
        sender.sendMessage(Component.text(message, colour));
    }

    /** The holder that marks an inventory as a showcase, so clicks on it can be refused. */
    private static final class Showcase implements InventoryHolder {

        private Inventory panel;

        void attach(Inventory panel) {
            this.panel = panel;
        }

        @Override
        public Inventory getInventory() {
            return panel;
        }
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }
}
