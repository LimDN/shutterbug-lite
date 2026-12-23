package dev.keri.shutterbug.gallery;

import dev.keri.shutterbug.ShutterbugConfig;
import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.CameraItems;
import dev.keri.shutterbug.photo.PhotoRecord;
import dev.keri.shutterbug.photo.PhotoService;
import dev.keri.shutterbug.view.Viewfinders;
import java.util.ArrayList;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;

/**
 * The gallery as it is stood in front of: a chest wall of hung artworks, a control row along the bottom,
 * and a second panel per artwork for copying, liking and taking it down.
 *
 * <p>Nothing here owns the pictures. A wall entry only points at a photo in the archive, so a work can be
 * copied or taken down without ever touching what the photographer kept.
 */
public final class GalleryViews {

    private static final int WALL_SLOTS = 54;
    private static final int LAST_ART = 44;
    private static final int PREVIOUS = 45;
    private static final int SORT = 47;
    private static final int PAGES = 49;
    private static final int NEXT = 53;

    private static final int FRAME_SLOTS = 27;
    private static final int ART = 4;
    private static final int LIKE = 11;
    private static final int COPY = 13;
    private static final int REMOVE = 15;
    private static final int BACK = 22;

    private final ShutterbugPlugin plugin;
    private final GalleryBoard board;

    public GalleryViews(ShutterbugPlugin plugin, GalleryBoard board) {
        this.plugin = plugin;
        this.board = board;
    }

    /** The wall panel, which remembers where the player standing in front of it had got to. */
    private static final class Wall implements InventoryHolder {

        private Inventory panel;
        private int page;
        private GalleryBoard.Sort sort = GalleryBoard.Sort.RECENT;

        @Override
        public Inventory getInventory() {
            return panel;
        }
    }

    /** The panel in front of one artwork. */
    private static final class Frame implements InventoryHolder {

        private Inventory panel;
        private final int listing;
        private final int page;
        private final GalleryBoard.Sort sort;

        Frame(int listing, int page, GalleryBoard.Sort sort) {
            this.listing = listing;
            this.page = page;
            this.sort = sort;
        }

        @Override
        public Inventory getInventory() {
            return panel;
        }
    }

    /** Whether an open panel belongs to the gallery, which is what stops players pocketing the icons. */
    public static boolean owns(InventoryHolder holder) {
        return holder instanceof Wall || holder instanceof Frame;
    }

    public int hung() {
        return board.size();
    }

    /** What the command accepts, for a bare `/gallery push extra-argument`. */
    public void usage(CommandSender sender) {
        say(sender, NamedTextColor.RED, t("gallery-usage"));
    }

    /** `/gallery` - walk up to the wall. */
    public void open(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            say(sender, NamedTextColor.RED, t("cmd-in-game-only"));
            return;
        }
        if (!player.hasPermission("shutterbug.gallery")) {
            say(sender, NamedTextColor.RED, t("err-gallery-permission"));
            return;
        }
        Wall wall = new Wall();
        Inventory panel = Bukkit.createInventory(wall, WALL_SLOTS, Component.text(t("gallery-title"), NamedTextColor.GOLD));
        wall.panel = panel;
        render(wall, player);
        player.openInventory(panel);
        player.playSound(player.getEyeLocation(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.7f, 1.3f);
    }

    /** `/gallery push` - hang the photo in hand on the wall. */
    public void push(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            say(sender, NamedTextColor.RED, t("cmd-in-game-only"));
            return;
        }
        if (!player.hasPermission("shutterbug.gallery")) {
            say(sender, NamedTextColor.RED, t("err-gallery-permission"));
            return;
        }
        ShutterbugConfig cfg = plugin.config();
        ItemStack held = player.getInventory().getItemInMainHand();
        int photoId = PhotoService.mapId(held);
        if (photoId <= 0) {
            held = player.getInventory().getItemInOffHand();
            photoId = PhotoService.mapId(held);
        }
        if (photoId <= 0) {
            say(player, NamedTextColor.RED, t("gallery-no-photo"));
            return;
        }
        if (plugin.service().store().record(photoId) == null) {
            say(player, NamedTextColor.RED, t("gallery-not-archived"));
            return;
        }
        if (board.holds(photoId)) {
            say(player, NamedTextColor.YELLOW, t("gallery-already-hung"));
            return;
        }
        long today = GalleryBoard.dayStart(System.currentTimeMillis());
        if (!board.mayHang(player.getName(), cfg.galleryLimit, today)) {
            say(player, NamedTextColor.RED, t("gallery-limit-day", cfg.galleryLimit));
            return;
        }
        GalleryListing listing = board.hang(photoId, player.getName());
        if (listing == null) {
            say(player, NamedTextColor.YELLOW, t("gallery-already-hung"));
            return;
        }
        say(player, NamedTextColor.GREEN,
                t("gallery-hung", listing.id(),
                        board.hungSince(player.getName(), today), cfg.galleryLimit));
        player.playSound(player.getEyeLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.5f);
    }

    /** Every click inside a gallery panel, including the ones that must simply do nothing. */
    public void onClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!owns(holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        int slot = event.getSlot();
        if (holder instanceof Wall wall) {
            wall(wall, player, slot);
        } else if (holder instanceof Frame frame) {
            frame(frame, player, slot);
        }
    }

    private void wall(Wall wall, Player player, int slot) {
        List<GalleryListing> shown = page(wall);
        if (slot <= LAST_ART) {
            int at = slot;
            if (at < shown.size()) {
                open(wall, player, shown.get(at).id());
            }
            return;
        }
        int pages = GalleryBoard.pages(board.size(), perPage());
        switch (slot) {
            case PREVIOUS -> {
                wall.page = Math.max(0, wall.page - 1);
                render(wall, player);
                click(player);
            }
            case NEXT -> {
                wall.page = Math.min(pages - 1, wall.page + 1);
                render(wall, player);
                click(player);
            }
            case SORT -> {
                wall.sort = wall.sort.next();
                wall.page = Math.min(wall.page, pages - 1);
                render(wall, player);
                click(player);
            }
            default -> {
            }
        }
    }

    private void frame(Frame frame, Player player, int slot) {
        GalleryListing listing = board.find(frame.listing);
        if (listing == null) {
            say(player, NamedTextColor.YELLOW, t("gallery-gone"));
            back(frame, player);
            return;
        }
        switch (slot) {
            case LIKE -> {
                boolean liked = !listing.likedBy(player.getName());
                board.vote(listing.id(), player.getName(), liked);
                render(frame, player, board.find(listing.id()));
                click(player);
            }
            case COPY -> copy(listing, player);
            case REMOVE -> {
                if (board.remove(listing.id(), player.getName(), player.hasPermission("shutterbug.gallery.admin"))) {
                    say(player, NamedTextColor.GREEN, t("gallery-removed", listing.id()));
                    back(frame, player);
                } else {
                    say(player, NamedTextColor.RED, t("gallery-remove-owner-only"));
                }
                click(player);
            }
            case BACK -> back(frame, player);
            default -> {
            }
        }
    }

    /** Hands out a marked copy of the hung original, for one blank map. */
    private void copy(GalleryListing listing, Player player) {
        if (Viewfinders.countMaps(player) <= 0) {
            say(player, NamedTextColor.RED, t("gallery-copy-needs-map"));
            return;
        }
        ItemStack copy = copyOf(listing);
        if (copy == null) {
            say(player, NamedTextColor.RED, t("gallery-copy-broken"));
            return;
        }
        if (!Viewfinders.spendMap(player)) {
            say(player, NamedTextColor.RED, t("gallery-copy-spent"));
            return;
        }
        int leftover = player.getInventory().addItem(copy).values().stream().mapToInt(ItemStack::getAmount).sum();
        if (leftover > 0) {
            player.getWorld().dropItem(player.getEyeLocation(), copy);
            say(player, NamedTextColor.YELLOW, t("gallery-copy-dropped"));
        } else {
            say(player, NamedTextColor.GREEN, t("gallery-copy-done", listing.photoId()));
        }
        player.playSound(player.getEyeLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.4f);
    }

    private void back(Frame frame, Player player) {
        GalleryListing listing = board.find(frame.listing);
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Wall wall = new Wall();
            Inventory panel =
                    Bukkit.createInventory(wall, WALL_SLOTS, Component.text(t("gallery-title"), NamedTextColor.GOLD));
            wall.panel = panel;
            wall.sort = frame.sort;
            wall.page = listing == null ? frame.page
                    : Math.max(0, board.indexOf(wall.sort, this::titleOf, frame.listing, perPage()));
            render(wall, player);
            player.openInventory(panel);
        });
    }

    private void open(Wall wall, Player player, int listingId) {
        int page = wall.page;
        GalleryBoard.Sort sort = wall.sort;
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Frame frame = new Frame(listingId, page, sort);
            Inventory panel =
                    Bukkit.createInventory(frame, FRAME_SLOTS, Component.text(t("gallery-artwork"), NamedTextColor.GOLD));
            frame.panel = panel;
            render(frame, player, board.find(listingId));
            player.openInventory(panel);
        });
    }

    private void render(Wall wall, Player player) {
        Inventory panel = wall.panel;
        panel.clear();
        List<GalleryListing> shown = page(wall);
        for (int i = 0; i < shown.size() && i <= LAST_ART; i++) {
            ItemStack artwork = artwork(shown.get(i));
            if (artwork != null) {
                panel.setItem(i, artwork);
            }
        }
        int pages = GalleryBoard.pages(board.size(), perPage());
        panel.setItem(PREVIOUS, icon(Material.AMETHYST_SHARD, t("gallery-previous"),
                List.of(t("gallery-page", wall.page + 1, pages))));
        panel.setItem(NEXT, icon(Material.AMETHYST_SHARD, t("gallery-next"),
                List.of(t("gallery-page", wall.page + 1, pages))));
        panel.setItem(PAGES, icon(Material.BOOK, t("gallery-page", wall.page + 1, pages),
                List.of(t("gallery-total", board.size()))));
        panel.setItem(SORT, icon(Material.HOPPER, t("gallery-sort") + " - " + label(wall.sort),
                List.of(t("gallery-sort-cycle"), t("gallery-sort-next") + " " + label(wall.sort.next()))));
        if (board.size() == 0) {
            panel.setItem(0, icon(Material.PAPER, t("gallery-empty"),
                    List.of(t("gallery-empty-hint"))));
        }
        show(player, shown);
    }

    private void render(Frame frame, Player player, GalleryListing listing) {
        Inventory panel = frame.panel;
        panel.clear();
        if (listing == null) {
            panel.setItem(BACK, icon(Material.BARRIER, t("gallery-back"), List.of()));
            return;
        }
        ItemStack artwork = artwork(listing);
        if (artwork != null) {
            panel.setItem(ART, artwork);
        }
        boolean liked = listing.likedBy(player.getName());
        panel.setItem(LIKE, icon(liked ? Material.WITHER_ROSE : Material.RED_TULIP,
                liked ? t("gallery-unlike") : t("gallery-like"),
                List.of(t("gallery-liked-count", listing.likes()),
                        liked ? t("gallery-liked-own") : t("gallery-like-hint"))));
        panel.setItem(COPY, icon(Material.CRAFTING_TABLE, t("gallery-copy"),
                List.of(t("gallery-copy-cost"),
                        t("gallery-copy-maps", Viewfinders.countMaps(player)))));
        boolean allowed = listing.canRemove(player.getName(), player.hasPermission("shutterbug.gallery.admin"));
        panel.setItem(REMOVE, icon(Material.GUNPOWDER, t("gallery-remove"),
                allowed ? List.of(t("gallery-remove-hint"))
                        : List.of(t("gallery-remove-owner-only"))));
        panel.setItem(BACK, icon(Material.BARRIER, t("gallery-back"), List.of()));
        show(player, List.of(listing));
    }

    /** The picture as an item, with nothing the wall knows about it written on. */
    private ItemStack print(GalleryListing listing) {
        PhotoRecord record = plugin.service().store().record(listing.photoId());
        MapView map = Bukkit.getMap(listing.photoId());
        if (record == null || map == null) {
            return null;
        }
        plugin.service().ensureRenderer(listing.photoId());
        return plugin.service().buildItem(map, record, plugin.config());
    }

    /** The artwork as a slot: the picture, with who hung it and how many liked it written underneath. */
    private ItemStack artwork(GalleryListing listing) {
        ItemStack item = print(listing);
        ItemMeta meta = item == null ? null : item.getItemMeta();
        if (meta == null) {
            return item;
        }
        List<Component> lines = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        lines.add(CameraItems.upright(Component.text(t("gallery-listed", listing.author(),
                day(listing.listedAt())), NamedTextColor.GRAY)));
        lines.add(CameraItems.upright(Component.text(t("gallery-likes", listing.likes()), NamedTextColor.GREEN)));
        meta.lore(lines);
        item.setItemMeta(meta);
        return item;
    }

    /**
     * A copy of a hung work: the same picture, marked as a copy in its name, lore and data tag.
     * The wall's own notes stay on the wall - a copy is not liked or listed by anyone.
     */
    private ItemStack copyOf(GalleryListing listing) {
        ItemStack item = print(listing);
        ItemMeta meta = item == null ? null : item.getItemMeta();
        if (meta == null) {
            return item;
        }
        Component name = meta.displayName();
        Component marked = (name == null ? Component.text(t("share-tag-photo"), NamedTextColor.WHITE) : name)
                .append(Component.text(" " + t("gallery-copy-mark"), NamedTextColor.GREEN));
        meta.displayName(marked);
        List<Component> lines = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        lines.add(CameraItems.upright(Component.text(t("gallery-copy-of", listing.author()),
                NamedTextColor.GREEN)));
        meta.lore(lines);
        meta.getPersistentDataContainer().set(plugin.key("copy"), PersistentDataType.INTEGER, listing.photoId());
        item.setItemMeta(meta);
        return item;
    }

    /** Pushes the map packets so a hovering client actually paints the picture in the slot. */
    private void show(Player player, List<GalleryListing> listings) {
        for (GalleryListing listing : listings) {
            MapView map = Bukkit.getMap(listing.photoId());
            if (map != null) {
                player.sendMap(map);
            }
        }
    }

    private List<GalleryListing> page(Wall wall) {
        return board.page(wall.sort, this::titleOf, wall.page, perPage());
    }

    /** The name the wall sorts by, which is the photographer's own handle when they set one. */
    private String titleOf(int photoId) {
        PhotoRecord record = plugin.service().store().record(photoId);
        return record == null || !record.named() ? null : record.name();
    }

    private int perPage() {
        return plugin.config().galleryPerPage;
    }

    private String label(GalleryBoard.Sort sort) {
        return switch (sort) {
            case NAME -> t("gallery-sort-name");
            case LIKES -> t("gallery-sort-likes");
            case AUTHOR -> t("gallery-sort-author");
            case RECENT -> t("gallery-sort-recent");
        };
    }

    /** The wall stamps a listing with the day it went up, not the day it was shot. */
    private static String day(long at) {
        return LocalDate.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()).toString();
    }

    private static ItemStack icon(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(CameraItems.upright(Component.text(name, NamedTextColor.GOLD)));
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(CameraItems.upright(Component.text(line, NamedTextColor.GRAY)));
            }
            meta.lore(lines);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }

    private static void click(Player player) {
        player.playSound(player.getEyeLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
    }

    private static void say(CommandSender sender, NamedTextColor colour, String message) {
        sender.sendMessage(Component.text(message, colour));
    }
}
