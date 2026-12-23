package dev.keri.shutterbug;

import dev.keri.shutterbug.camera.CameraSpec;
import dev.keri.shutterbug.crafting.CameraRecipes;
import dev.keri.shutterbug.gallery.GalleryViews;
import dev.keri.shutterbug.share.ShareViews;
import dev.keri.shutterbug.view.Viewfinders;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Event.Result;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.PrepareInventoryResultEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public final class ShutterbugListener implements Listener {

    private final ShutterbugPlugin plugin;

    public ShutterbugListener(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Action action = event.getAction();
        boolean right = action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK;
        boolean left = action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK;
        Viewfinders view = plugin.viewfinders();
        if (view.isActive(player.getUniqueId())) {
            if (right) {
                event.setUseItemInHand(Result.DENY);
                event.setUseInteractedBlock(Result.DENY);
                CameraSpec shot = view.commit(player);
                if (shot != null) {
                    plugin.service().shoot(player, shot);
                }
            } else if (left) {
                event.setUseItemInHand(Result.DENY);
                event.setUseInteractedBlock(Result.DENY);
                view.step(player, player.isSneaking());
            }
            return;
        }
        if (!right) {
            return;
        }
        ShutterbugConfig config = plugin.config();
        if (!player.hasPermission("shutterbug.shoot")) {
            return;
        }
        if (config.blacklistedWorlds.contains(player.getWorld().getName().toLowerCase(Locale.ROOT))) {
            return;
        }
        if (!config.allowOffhand && event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        CameraSpec spec = plugin.service().cameras().resolve(event.getItem(), plugin.cameraSection());
        if (spec == null) {
            // A photo map is not a camera, but looking at it is a good moment to re-attach its renderer.
            if (event.getItem() != null && event.getItem().getType() == Material.FILLED_MAP) {
                plugin.service().ensureRenderer(event.getItem());
            }
            return;
        }
        // Whatever the spyglass used to do on right-click, a camera does something else.
        event.setUseItemInHand(Result.DENY);
        event.setUseInteractedBlock(Result.DENY);
        if (config.viewEnabled) {
            view.enter(player, spec);
        } else if (!config.requireSneaking || player.isSneaking()) {
            plugin.service().shoot(player, spec);
        }
    }

    /** Pin the photographer to the spot they framed from; the mouse still looks around. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onMove(PlayerMoveEvent event) {
        if (!plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ())) {
            return;
        }
        event.setCancelled(true);
        event.setTo(from);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInput(PlayerInputEvent event) {
        if (plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            plugin.viewfinders().keys(event.getPlayer(), event.getPlayer().getCurrentInput());
        }
    }

    /**
     * There is no key press for R on the wire, so the two keys that are visible stand in for it:
     * the drop key and the offhand swap, both rebound to R in the controls if a server prefers that.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            plugin.viewfinders().exit(event.getPlayer(), t("view-exited"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent event) {
        if (plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            plugin.viewfinders().exit(event.getPlayer(), t("view-exited"));
            return;
        }
        plugin.service().ensureRenderer(event.getItemDrop().getItemStack());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSprint(PlayerToggleSprintEvent event) {
        if (plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFlight(PlayerToggleFlightEvent event) {
        if (plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /** A command or a chat message is a clear "I am done aiming". */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
            plugin.viewfinders().exit(event.getPlayer(), t("view-closed"));
        }
    }

    /**
     * A showcase hopper is for looking at, not for looting: the middle slot holds someone else's item,
     * so every way of moving it out - click, shift-click, number keys, drag - is refused.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onShowcaseClick(InventoryClickEvent event) {
        if (GalleryViews.owns(event.getView().getTopInventory().getHolder())) {
            plugin.galleryViews().onClick(event);
            return;
        }
        if (ShareViews.isLocked(event.getView().getTopInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShowcaseDrag(InventoryDragEvent event) {
        if (GalleryViews.owns(event.getView().getTopInventory().getHolder())
                || ShareViews.isLocked(event.getView().getTopInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    /**
     * Camera data cannot be taken apart or minted sideways. A stack that carries the declaration is
     * refused as an ingredient, and a camera-shaped result from somebody else's recipe is blanked; our
     * own {@code shutterbug:camera} recipe is the one place it may be produced. A raw spyglass passes both
     * halves untouched, so the vanilla amethyst-and-copper recipe crafts again.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onCraft(PrepareItemCraftEvent event) {
        if (!plugin.config().lockCameraRecipes) {
            return;
        }
        boolean ingredient = false;
        for (ItemStack slot : event.getInventory().getMatrix()) {
            ingredient |= plugin.service().cameras().carriesCameraData(slot);
        }
        ItemStack result = event.getInventory().getResult();
        boolean ours = plugin.recipes().isOurCamera(event.getRecipe(), result);
        boolean mints = plugin.service().cameras().carriesCameraData(result);
        if (!CameraRecipes.refuse(ingredient, mints, ours)) {
            return;
        }
        event.getInventory().setResult(null);
        if (result != null) {
            plugin.getLogger().info(t("log-craft-refused", ingredient, mints, ours));
        }
        if (ingredient) {
            if (event.getView().getPlayer() instanceof Player crafter) {
                crafter.sendActionBar(Component.text(t("guard-camera-ingredient"), NamedTextColor.RED));
            }
        }
    }

    /**
     * Anvils, grindstones and smithing tables rebuild their output out of the left input's data, so a
     * camera dropped on one of them could be renamed or merged without ever touching a recipe. Any table
     * that shows camera data in its top half produces nothing.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onTableResult(PrepareInventoryResultEvent event) {
        if (!plugin.config().lockCameraRecipes) {
            return;
        }
        for (ItemStack slot : event.getView().getTopInventory().getContents()) {
            if (plugin.service().cameras().carriesCameraData(slot)) {
                event.setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFramePlaced(EntityPlaceEvent event) {
        if (event.getEntity() instanceof ItemFrame && event.getPlayer() != null) {
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> plugin.service().ensureRenderer(event.getPlayer().getInventory().getItemInMainHand()), 1L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        ShutterbugConfig config = plugin.config();
        if (config.autoSendPack) {
            if (config.packHash.isEmpty()) {
                event.getPlayer().setResourcePack(config.packUrl);
            } else {
                event.getPlayer().setResourcePack(config.packUrl, config.packHash, true);
            }
        }
        revive(event.getPlayer().getInventory().getContents());
        plugin.service().upgradeAll(event.getPlayer());
        plugin.skins().load(event.getPlayer());
    }

    /**
     * Whether the client actually took the pack. Without this the only symptom is a camera in spyglass
     * clothing and no clue which end gave up - declined, unreachable URL, or a hash that no longer matches.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onResourcePackStatus(PlayerResourcePackStatusEvent event) {
        Player player = event.getPlayer();
        plugin.getLogger().info(t("log-pack-receipt", player.getName(), event.getStatus(), plugin.config().packUrl));
        switch (event.getStatus()) {
            case DECLINED -> player.sendMessage(Component.text(
                    t("pack-declined"), NamedTextColor.YELLOW));
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD -> player.sendMessage(Component.text(
                    t("pack-failed"), NamedTextColor.RED));
            case SUCCESSFULLY_LOADED -> player.sendActionBar(Component.text(
                    t("pack-loaded"), NamedTextColor.GREEN));
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHeld(PlayerItemHeldEvent event) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!plugin.viewfinders().isActive(event.getPlayer().getUniqueId())) {
                revive(event.getPlayer().getInventory().getContents());
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player) {
            revive(player.getInventory().getContents());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        plugin.viewfinders().exit(event.getPlayer().getUniqueId(), null);
        plugin.service().forget(event.getPlayer());
    }

    private void revive(ItemStack[] contents) {
        for (ItemStack item : contents) {
            if (item != null && item.getType() == Material.FILLED_MAP) {
                plugin.service().ensureRenderer(item);
            }
        }
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }
}
