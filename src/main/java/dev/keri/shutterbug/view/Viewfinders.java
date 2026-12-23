package dev.keri.shutterbug.view;

import dev.keri.shutterbug.ShutterbugConfig;
import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.CameraItems;
import dev.keri.shutterbug.camera.CameraSpec;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Input;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * The viewfinder: a player standing still, aiming, with the dials in hand.
 * Movement is pinned so the print matches what was framed, and the picture only develops on commit.
 */
public final class Viewfinders {

    /** One live aiming session. */
    static final class Session {

        final UUID who;
        final Location anchor;
        final CameraSpec base;
        final Framing framing;
        final long enteredAt;
        long lastBar;
        /** W/A/S/D as the client last reported them, so a press is only a press after a release. */
        final boolean[] down = new boolean[4];

        Session(UUID who, Location anchor, CameraSpec base, Framing framing) {
            this.who = who;
            this.anchor = anchor;
            this.base = base;
            this.framing = framing;
            this.enteredAt = System.currentTimeMillis();
        }
    }

    private final ShutterbugPlugin plugin;
    private final Map<UUID, Session> active = new HashMap<>();

    public Viewfinders(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isActive(UUID who) {
        return active.containsKey(who);
    }

    public int count() {
        return active.size();
    }

    public Framing framing(UUID who) {
        Session session = active.get(who);
        return session == null ? null : session.framing;
    }

    /** @return false when the player cannot start framing (already framing, or out of blank maps) */
    public boolean enter(Player player, CameraSpec base) {
        ShutterbugConfig cfg = plugin.config();
        if (active.containsKey(player.getUniqueId())) {
            return false;
        }
        if (cfg.viewRequireMap && countMaps(player, cfg.vanillaMode()) == 0) {
            tell(player, NamedTextColor.RED, t(cfg.vanillaMode() ? "view-map-in-offhand" : "view-no-map"));
            return false;
        }
        ItemStack camera = held(player);
        Session session = new Session(player.getUniqueId(), player.getLocation().clone(), base,
                cfg.framing(plugin.service().cameras().dials(camera)));
        active.put(player.getUniqueId(), session);
        unscope(player);
        if (cfg.playSounds) {
            player.playSound(session.anchor, Sound.ITEM_SPYGLASS_USE, 0.9f, 1.1f);
        }
        player.showTitle(Title.title(Component.text(t("view-title"), NamedTextColor.GOLD),
                dialLine(session.framing),
                Title.Times.times(Duration.ofMillis(120), Duration.ofMillis(1400), Duration.ofMillis(320))));
        bar(player, session);
        focalEffect(player, session);
        return true;
    }

    public void exit(Player player, String reason) {
        Session session = active.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        keep(player, session.framing.apply(session.base), session.framing.positions());
        player.removePotionEffect(PotionEffectType.SPEED);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.resetTitle();
        if (plugin.config().playSounds) {
            player.playSound(player.getLocation(), Sound.ITEM_SPYGLASS_STOP_USING, 0.7f, 1.0f);
        }
        if (reason != null) {
            tell(player, NamedTextColor.YELLOW, reason);
        }
    }

    public void exit(UUID who, String reason) {
        Player player = plugin.getServer().getPlayer(who);
        if (player != null) {
            exit(player, reason);
        } else {
            active.remove(who);
        }
    }

    public void clearAll() {
        for (UUID who : new java.util.ArrayList<>(active.keySet())) {
            exit(who, null);
        }
    }

    /**
     * Movement keys as dial navigation. Every one of W/A/S/D rotates to the next setting, and only a
     * fresh press counts: a key held down to lean into the view must not scroll the panel.
     */
    public void keys(Player player, Input input) {
        Session session = active.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        boolean[] pressed = {input.isForward(), input.isBackward(), input.isLeft(), input.isRight()};
        boolean fresh = false;
        for (int i = 0; i < pressed.length; i++) {
            fresh |= pressed[i] && !session.down[i];
            session.down[i] = pressed[i];
        }
        if (fresh) {
            session.framing.nextDial();
            blip(player, session);
            bar(player, session);
        }
    }

    /** Left mouse button: cycle the value under the lit dial, backwards while sneaking. */
    public void step(Player player, boolean back) {
        Session session = active.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        if (back) {
            session.framing.stepBack();
        } else {
            session.framing.step();
        }
        blipValue(player, session);
        focalEffect(player, session);
        bar(player, session);
    }

    /**
     * Commit the frame: hand back the camera settings the player dialled in and spend one blank map.
     *
     * @return the shot spec, or {@code null} when nothing was framed or no map was left
     */
    public CameraSpec commit(Player player) {
        Session session = active.get(player.getUniqueId());
        if (session == null) {
            return null;
        }
        CameraSpec spec = session.framing.apply(session.base);
        ShutterbugConfig cfg = plugin.config();
        boolean consumed = !cfg.viewRequireMap || spendMap(player, cfg.vanillaMode());
        active.remove(player.getUniqueId());
        keep(player, spec, session.framing.positions());
        player.removePotionEffect(PotionEffectType.SPEED);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        player.resetTitle();
        if (!consumed) {
            tell(player, NamedTextColor.RED, t("view-maps-out"));
            return null;
        }
        return spec;
    }

    /** Keeps every framer rooted in place and refreshes their on-screen dial strip. */
    public void tick() {
        if (active.isEmpty()) {
            return;
        }
        ShutterbugConfig cfg = plugin.config();
        long now = System.currentTimeMillis();
        for (Session session : new java.util.ArrayList<>(active.values())) {
            Player player = plugin.getServer().getPlayer(session.who);
            if (player == null || !player.isOnline()) {
                active.remove(session.who);
                continue;
            }
            if (now - session.enteredAt > cfg.viewMaxSeconds * 1000L) {
                exit(player, t("view-timeout"));
                continue;
            }
            if (plugin.service().cameras().resolve(player.getInventory().getItemInMainHand(),
                    plugin.cameraSection()) == null) {
                exit(player, t("view-camera-lowered"));
                continue;
            }
            if (cfg.viewFreeze) {
                Location here = player.getLocation();
                if (moved(session.anchor, here)) {
                    player.teleport(session.anchor);
                    player.setVelocity(new Vector(0, 0, 0));
                }
            }
            if (now - session.lastBar > 450L) {
                bar(player, session);
                session.lastBar = now;
            }
            // Second pair of ears for the same keys: the event fires on change, this catches whatever
            // the event stream skipped while the player was pinned in place.
            keys(player, player.getCurrentInput());
        }
    }

    private static boolean moved(Location a, Location b) {
        return a.getBlockX() != b.getBlockX() || a.getBlockY() != b.getBlockY() || a.getBlockZ() != b.getBlockZ();
    }

    /**
     * Focal length is sold to the client through the field of view: a hidden speed or slowness effect
     * widens or narrows the screen without a single HUD icon, which is the closest a server can get
     * to a zoom ring.
     */
    private void focalEffect(Player player, Session session) {
        ShutterbugConfig cfg = plugin.config();
        player.removePotionEffect(PotionEffectType.SPEED);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        if (!cfg.viewFocalEffect || cfg.viewFov.length < 2) {
            return;
        }
        double middle = cfg.viewFov[cfg.viewFov.length / 2];
        double fov = session.framing.fov();
        if (Math.abs(fov - middle) < 0.01) {
            return;
        }
        int span = Math.max(1, cfg.viewFov.length / 2);
        int rank = 0;
        for (int i = 0; i < cfg.viewFov.length; i++) {
            if (Math.abs(cfg.viewFov[i] - fov) < 0.01) {
                rank = i;
                break;
            }
        }
        PotionEffectType type = fov > middle ? PotionEffectType.SPEED : PotionEffectType.SLOWNESS;
        int amplifier = Math.max(0, Math.min(2, Math.abs(rank - span)));
        player.addPotionEffect(new PotionEffect(type, 40, amplifier, true, false, false));
    }

    private void blip(Player player, Session session) {
        if (!plugin.config().playSounds) {
            return;
        }
        float pitch = 1.0f + session.framing.dial().ordinal() * 0.16f;
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.9f, Math.min(2.0f, pitch));
    }

    private void blipValue(Player player, Session session) {
        if (!plugin.config().playSounds) {
            return;
        }
        float pitch = 1.15f + session.framing.lit().index() * 0.2f;
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.6f, Math.min(2.0f, pitch));
    }

    private void bar(Player player, Session session) {
        player.sendActionBar(dialLine(session.framing)
                .append(Component.text("  " + plugin.config().viewHint, NamedTextColor.YELLOW)));
    }

    /** The dial the movement keys are on: its name in green, its value in white bold. */
    private static Component dialLine(Framing framing) {
        Framing.Track at = framing.lit();
        return Component.text(at.title(), NamedTextColor.GREEN)
                .append(Component.text(" " + at.describe(), NamedTextColor.WHITE, TextDecoration.BOLD));
    }

    public static int countMaps(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.MAP) {
                total += item.getAmount();
            }
        }
        return total;
    }

    /** @param offhand vanilla mode pays with the map in the off hand, realistic mode with any blank map */
    public static int countMaps(Player player, boolean offhand) {
        if (!offhand) {
            return countMaps(player);
        }
        ItemStack held = player.getInventory().getItemInOffHand();
        return held != null && held.getType() == Material.MAP ? held.getAmount() : 0;
    }

    /** Takes one blank map out of the inventory, which is what a shot and a copy both cost. */
    public static boolean spendMap(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int slot = 0; slot < contents.length; slot++) {
            ItemStack item = contents[slot];
            if (item == null || item.getType() != Material.MAP) {
                continue;
            }
            if (item.getAmount() > 1) {
                item.setAmount(item.getAmount() - 1);
                player.getInventory().setItem(slot, item);
            } else {
                player.getInventory().setItem(slot, null);
            }
            return true;
        }
        return false;
    }

    /**
     * Pays for a shot, honouring the mode: vanilla mode may only spend the blank map in the off hand, which is
     * what keeps a plain spyglass and a map in the other hand from eating some unrelated map in the bag.
     */
    public static boolean spendMap(Player player, boolean offhand) {
        if (!offhand) {
            return spendMap(player);
        }
        ItemStack held = player.getInventory().getItemInOffHand();
        if (held == null || held.getType() != Material.MAP) {
            return false;
        }
        if (held.getAmount() > 1) {
            held.setAmount(held.getAmount() - 1);
            player.getInventory().setItemInOffHand(held);
        } else {
            player.getInventory().setItemInOffHand(null);
        }
        return true;
    }

    private static void tell(Player player, NamedTextColor colour, String message) {
        player.sendMessage(Component.text(message, colour));
    }

    private String t(String phrase) {
        return plugin.lang().t(phrase);
    }

    /** The camera the player is framing with, in whichever hand it was raised. */
    private ItemStack held(Player player) {
        CameraItems cameras = plugin.service().cameras();
        ItemStack main = player.getInventory().getItemInMainHand();
        return cameras.carriesCameraData(main) ? main : player.getInventory().getItemInOffHand();
    }

    /**
     * Brings the hotbar back. The client starts its own spyglass animation the moment the right button goes
     * down, and that animation is what hides the item strip and draws the scope mask - refusing the item use
     * on the server does not cancel what was already predicted. Writing the stack it is holding back into the
     * same slot is the packet that ends the state, so aiming keeps the ordinary HUD.
     */
    private void unscope(Player player) {
        if (player.getInventory().getItemInMainHand().getType() != Material.SPYGLASS) {
            return;
        }
        resync(player);
        // The click that raised the camera and this packet race each other, so the strip is asked twice more
        // before the animation would have settled.
        for (int delay : new int[] {2, 6}) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && isActive(player.getUniqueId())) {
                    resync(player);
                }
            }, delay);
        }
    }

    private void resync(Player player) {
        ItemStack camera = player.getInventory().getItemInMainHand().clone();
        player.getInventory().setItemInMainHand(null);
        player.getInventory().setItemInMainHand(camera);
        player.updateInventory();
    }

    /**
     * Leaves the dials on the camera when the look ends, shot or not, so the settings the player picked
     * are still there the next time it comes up - and still readable in the tooltip.
     */
    private void keep(Player player, CameraSpec spec, int[] positions) {
        CameraItems cameras = plugin.service().cameras();
        ItemStack main = player.getInventory().getItemInMainHand();
        if (cameras.carriesCameraData(main)) {
            cameras.remember(main, spec, positions);
            player.getInventory().setItemInMainHand(main);
            return;
        }
        ItemStack off = player.getInventory().getItemInOffHand();
        if (cameras.carriesCameraData(off)) {
            cameras.remember(off, spec, positions);
            player.getInventory().setItemInOffHand(off);
        }
    }
}
