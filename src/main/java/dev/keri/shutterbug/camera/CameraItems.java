package dev.keri.shutterbug.camera;

import dev.keri.shutterbug.lang.Lang;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * Turns "what is in the hand" into "what this camera does".
 * A camera is declared by data: {@code /photo give} and the craft result stamp a {@code shutterbug:camera}
 * tag holding the parameters, while the config only supplies the per-material defaults a tag may override.
 * So a new camera never needs a code change, and a plain base item of a listed material never shoots.
 */
public final class CameraItems {

    private static final CameraSpec FALLBACK = new CameraSpec("SPYGLASS", 30.0, 1, 64, 4, 16, "white");
    private static final String[] DIALS = {"dial_focal", "dial_light", "dial_grain", "dial_frame", "dial_entities", "dial_colour"};
    /** The declaration keys {@link #tagCamera} writes, which is also what a namespace rename has to clear. */
    private static final String[] TAGS = {"camera", "fov", "pixel_size", "reach", "cooldown", "develop_ticks",
            "frame", "exposure", "entities", "colour"};

    private final Plugin plugin;
    /** Whether an untagged base item from the cameras section shoots, i.e. {@code mode: vanilla}. */
    private boolean vanilla;
    private CameraSpec defaults = FALLBACK;
    private Lang lang;
    private dev.keri.shutterbug.ShutterbugConfig styles;

    public CameraItems(Plugin plugin) {
        this.plugin = plugin;
        this.lang = Lang.of(Lang.DEFAULT);
    }

    /** The wording the small print is written in, refreshed with every reload. */
    public void setLang(Lang lang) {
        this.lang = lang;
    }

    public void setDefaults(CameraSpec spec) {
        this.defaults = spec;
    }

    /** The dial wording, so the small print names a frame style the way the framing strip does. */
    public void frameStyles(dev.keri.shutterbug.ShutterbugConfig styleLabels) {
        this.styles = styleLabels;
    }

    private String frameLabel(String style) {
        return style != null && styles != null ? styles.frameLabel(style) : style;
    }

    public CameraSpec defaults() {
        return defaults;
    }

    /**
     * @return the camera this stack is, or {@code null} when it is not one. In realistic mode only a stack the
     *     plugin declared counts, so a raw spyglass keeps zooming however the config lists its material. In
     *     vanilla mode any material the {@code cameras:} section describes shoots without a declaration.
     */
    public CameraSpec resolve(ItemStack item, ConfigurationSection cameras) {
        if (!carriesCameraData(item)) {
            return untagged(item, cameras);
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        CameraSpec spec = fromConfig(item.getType(), cameras);
        if (spec == null) {
            spec = defaults;
        }
        spec = spec.with("fov", read(pdc, "fov"));
        spec = spec.with("pixel_size", read(pdc, "pixel_size"));
        spec = spec.with("reach", read(pdc, "reach"));
        spec = spec.with("cooldown", read(pdc, "cooldown"));
        spec = spec.with("develop_ticks", read(pdc, "develop_ticks"));
        spec = spec.with("frame", read(pdc, "frame"));
        spec = spec.with("exposure", read(pdc, "exposure"));
        spec = spec.with("entities", read(pdc, "entities"));
        spec = spec.with("colour", read(pdc, "colour"));
        return spec;
    }

    /**
     * The vanilla-mode half of {@link #resolve}: a base item the config describes is a camera on its own, which
     * is how a server can hand out ordinary spyglasses and still photograph with them.
     */
    private CameraSpec untagged(ItemStack item, ConfigurationSection cameras) {
        if (!vanilla || item == null || item.getType() == Material.AIR) {
            return null;
        }
        return fromConfig(item.getType(), cameras);
    }

    /** @param wanted whether untagged base items shoot, which is {@code mode: vanilla} */
    public void vanilla(boolean wanted) {
        this.vanilla = wanted;
    }

    public CameraSpec fromConfig(Material material, ConfigurationSection cameras) {
        if (cameras == null) {
            return null;
        }
        ConfigurationSection section = cameras.getConfigurationSection(material.name().toLowerCase(Locale.ROOT));
        if (section == null) {
            section = cameras.getConfigurationSection(material.name());
        }
        if (section == null) {
            return null;
        }
        return new CameraSpec(material.name(),
                section.getDouble("fov", defaults.fov()),
                Math.max(1, Math.min(4, section.getInt("pixel-size", defaults.pixelSize()))),
                section.getInt("reach", defaults.reach()),
                section.getInt("cooldown", defaults.cooldownSeconds()),
                section.getInt("develop-ticks", defaults.developTicks()),
                section.getString("frame", defaults.frame()),
                section.getDouble("exposure", defaults.exposure()),
                section.getBoolean("entities", defaults.entities()), section.getBoolean("colour", defaults.colour()));
    }

    /** Writes the declaration onto an item, which is how {@code /photo give} ships custom cameras. */
    public void tagCamera(ItemStack item, CameraSpec spec) {
        if (item == null || item.getItemMeta() == null) {
            return;
        }
        var meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(key("camera"), PersistentDataType.STRING, spec.id());
        pdc.set(key("fov"), PersistentDataType.DOUBLE, spec.fov());
        pdc.set(key("pixel_size"), PersistentDataType.INTEGER, spec.pixelSize());
        pdc.set(key("reach"), PersistentDataType.INTEGER, spec.reach());
        pdc.set(key("cooldown"), PersistentDataType.INTEGER, spec.cooldownSeconds());
        pdc.set(key("develop_ticks"), PersistentDataType.INTEGER, spec.developTicks());
        pdc.set(key("frame"), PersistentDataType.STRING, spec.frame());
        pdc.set(key("exposure"), PersistentDataType.DOUBLE, spec.exposure());
        pdc.set(key("entities"), PersistentDataType.BOOLEAN, spec.entities());
        pdc.set(key("colour"), PersistentDataType.BOOLEAN, spec.colour());
        item.setItemMeta(meta);
    }

    /**
     * Whether this stack carries the plugin's camera declaration, which is the whole gate: an untagged
     * stack of a material the config lists is still just a base item. {@link #resolve} refuses it, and the
     * crafting guards test the same thing without needing the config.
     */
    public boolean carriesCameraData(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || item.getItemMeta() == null) {
            return false;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(key("camera"), PersistentDataType.STRING)
                || pdc.has(legacy("camera"), PersistentDataType.STRING);
    }

    /**
     * Builds the item players hold: a spyglass body stripped of its vanilla identity, carrying the
     * {@code Shutterbug} name, the camera model from the resource pack and the declaration in its NBT.
     */
    public ItemStack build(Material material, CameraSpec spec, int amount) {
        ItemStack item = new ItemStack(material, Math.max(1, amount));
        var meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }
        meta.displayName(upright(Component.text(lang.t("item-name"), NamedTextColor.GOLD)));
        meta.lore(print(spec));
        meta.setUnbreakable(true);
        meta.setItemModel(key("camera"));
        item.setItemMeta(meta);
        hideUnbreakableLine(item);
        tagCamera(item, spec);
        return item;
    }

    /** The small print under the name, which is what the camera says about itself in the tooltip. */
    private List<Component> print(CameraSpec spec) {
        List<Component> lines = new ArrayList<>();
        lines.add(upright(Component.text(lang.t("item-lore-hint"), NamedTextColor.GRAY)));
        lines.add(upright(Component.text(lang.t("dial-focal") + " " + String.format(Locale.ROOT, "%.0f", spec.fov())
                + " / " + lang.t("item-reach") + " " + spec.reach() + " / " + lang.t("dial-frame") + " " + frameLabel(spec.frame()),
                NamedTextColor.DARK_GRAY)));
        return lines;
    }

    /**
     * Keeps the dials where the player left them: the settings go into the camera's own declaration, so
     * the next look through it opens on the same frame and the tooltip says so.
     */
    public void remember(ItemStack item, CameraSpec spec, int[] positions) {
        if (!carriesCameraData(item) || item.getItemMeta() == null) {
            return;
        }
        tagCamera(item, spec);
        var meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (int i = 0; positions != null && i < DIALS.length && i < positions.length; i++) {
            pdc.set(key(DIALS[i]), PersistentDataType.INTEGER, Math.max(0, positions[i]));
        }
        meta.setItemModel(key("camera"));
        meta.lore(print(spec));
        item.setItemMeta(meta);
        hideUnbreakableLine(item);
    }

    /** @return the pointers saved on a camera, or {@code null} when it has never been framed with them */
    public int[] dials(ItemStack item) {
        if (item == null || item.getItemMeta() == null) {
            return null;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        int[] out = new int[DIALS.length];
        for (int i = 0; i < DIALS.length; i++) {
            Integer at = dialAt(pdc, key(DIALS[i]));
            if (at == null) {
                at = dialAt(pdc, legacy(DIALS[i]));
            }
            if (at == null) {
                return null;
            }
            out[i] = at.intValue();
        }
        return out;
    }

    private static Integer dialAt(PersistentDataContainer pdc, NamespacedKey at) {
        return pdc.has(at, PersistentDataType.INTEGER) ? pdc.get(at, PersistentDataType.INTEGER) : null;
    }

    /** Item text comes out italic unless the plugin says otherwise. */
    public static Component upright(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    /** The vanilla "cannot be broken" line is blue and says nothing a camera needs to advertise. */
    private static void hideUnbreakableLine(ItemStack item) {
        item.setData(DataComponentTypes.TOOLTIP_DISPLAY, TooltipDisplay.tooltipDisplay()
                .addHiddenComponents(DataComponentTypes.UNBREAKABLE).build());
    }

    public NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    /**
     * The namespace the plugin wrote under before it was renamed. A key's namespace comes from the plugin name,
     * so the tags already sitting on players' cameras and photos did not follow the rename: reads accept both
     * and {@link #upgrade} moves a stack over to the new one.
     */
    private static NamespacedKey legacy(String name) {
        return new NamespacedKey(LEGACY_NAMESPACE, name);
    }

    private static final String LEGACY_NAMESPACE = "polaroid";

    /**
     * Rewrites a stack that still carries the old namespace: the declaration moves to the current keys and the
     * item model is pointed at the pack's current path, so a renamed plugin does not hand its players a missing
     * texture and a camera that no longer reads as one.
     *
     * @return whether the stack was changed, which is the caller's cue to write it back into its slot
     */
    public boolean upgrade(ItemStack item) {
        if (item == null || item.getItemMeta() == null) {
            return false;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        if (!pdc.has(legacy("camera"), PersistentDataType.STRING)) {
            return false;
        }
        CameraSpec spec = resolve(item, null);
        if (spec == null) {
            return false;
        }
        String id = pdc.get(legacy("camera"), PersistentDataType.STRING);
        CameraSpec carried = new CameraSpec(id, spec.fov(), spec.pixelSize(), spec.reach(), spec.cooldownSeconds(),
                spec.developTicks(), spec.frame()).with("exposure", spec.exposure())
                .with("entities", spec.entities()).with("colour", spec.colour());
        int[] positions = dials(item);
        for (String name : TAGS) {
            pdc.remove(legacy(name));
        }
        for (String name : DIALS) {
            pdc.remove(legacy(name));
        }
        remember(item, carried, positions);
        return true;
    }

    /**
     * Reads an override without assuming which NBT number type it was stored as. Asking the container
     * for a tag of the wrong type throws instead of returning null, so every probe is guarded by
     * {@code has}, which only compares tag classes.
     */
    private Object read(PersistentDataContainer pdc, String name) {
        Object current = readAt(pdc, key(name));
        return current != null ? current : readAt(pdc, legacy(name));
    }

    private static Object readAt(PersistentDataContainer pdc, NamespacedKey at) {
        if (pdc.has(at, PersistentDataType.DOUBLE)) {
            return pdc.get(at, PersistentDataType.DOUBLE);
        }
        if (pdc.has(at, PersistentDataType.FLOAT)) {
            return pdc.get(at, PersistentDataType.FLOAT);
        }
        if (pdc.has(at, PersistentDataType.INTEGER)) {
            return pdc.get(at, PersistentDataType.INTEGER);
        }
        if (pdc.has(at, PersistentDataType.LONG)) {
            return pdc.get(at, PersistentDataType.LONG);
        }
        if (pdc.has(at, PersistentDataType.STRING)) {
            return pdc.get(at, PersistentDataType.STRING);
        }
        if (pdc.has(at, PersistentDataType.BOOLEAN)) {
            return pdc.get(at, PersistentDataType.BOOLEAN);
        }
        return null;
    }
}
