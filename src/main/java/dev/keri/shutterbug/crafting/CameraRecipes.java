package dev.keri.shutterbug.crafting;

import dev.keri.shutterbug.ShutterbugConfig;
import dev.keri.shutterbug.ShutterbugPlugin;
import dev.keri.shutterbug.camera.CameraSpec;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;

/**
 * The camera's crafting order, declared in config instead of hardcoded: a pattern of letters plus a
 * letter-to-material table, so a server can retune the recipe without a rebuild.
 */
public final class CameraRecipes {

    private static final List<String> PATTERN = List.of("ISI", "IMI", "IOI");
    private static final Map<String, String> KEYS = Map.of("I", "IRON_INGOT", "S", "SPYGLASS", "M", "MAP",
            "O", "OBSERVER");

    private final ShutterbugPlugin plugin;
    private ItemStack produced;

    public CameraRecipes(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    /** @return the number of letters that resolved, or {@code -1} when crafting is switched off */
    public int register(CameraSpec spec) {
        produced = null;
        ShutterbugConfig cfg = plugin.config();
        if (!cfg.craftCamera || cfg.vanillaMode()) {
            Bukkit.removeRecipe(plugin.key("camera"));
            if (cfg.craftCamera && cfg.vanillaMode()) {
                plugin.getLogger().info(t("log-recipe-skipped"));
            }
            return -1;
        }
        List<String> pattern = cfg.craftPattern.isEmpty() ? PATTERN : cfg.craftPattern;
        Set<Character> letters = new LinkedHashSet<>();
        for (String row : pattern) {
            for (int i = 0; i < row.length(); i++) {
                char letter = row.charAt(i);
                if (letter != ' ') {
                    letters.add(letter);
                }
            }
        }
        Map<Character, Material> bound = new LinkedHashMap<>();
        for (char letter : letters) {
            Material material = materialFor(cfg.craftKeys, letter);
            if (material == null || material == Material.AIR) {
                plugin.getLogger().warning(t("log-recipe-key", letter));
                return 0;
            }
            bound.put(letter, material);
        }
        ShapedRecipe recipe = new ShapedRecipe(plugin.key("camera"),
                plugin.service().cameras().build(craftBase(), spec, 1));
        recipe.shape(pattern.toArray(new String[0]));
        for (Map.Entry<Character, Material> entry : bound.entrySet()) {
            recipe.setIngredient(entry.getKey(), entry.getValue());
        }
        // addRecipe refuses a key that is already registered, and /photo reload lands here a second time.
        Bukkit.removeRecipe(plugin.key("camera"));
        Bukkit.addRecipe(recipe, true);
        produced = recipe.getResult();
        String keys = bound.entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue().name())
                .collect(java.util.stream.Collectors.joining(" / "));
        plugin.getLogger().info(t("log-recipe-registered", String.join(" ", pattern), craftBase().name(), keys));
        return bound.size();
    }

    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }

    /** The item the recipe hands out. A camera is a spyglass body, so that stays the base material. */
    public Material craftBase() {
        Material material = Material.matchMaterial(plugin.config().craftBase);
        return material == null ? Material.SPYGLASS : material;
    }

    /**
     * One rule covers every way an item can be taken apart or pressed together: a stack that already
     * carries camera data never belongs in an input, and camera data never leaves a recipe that is not
     * ours. A plain spyglass fails both halves, so the vanilla recipe works the way players expect and
     * only the camera itself is locked down.
     *
     * @param inputsCarryCamera whether any input stack carries a camera declaration
     * @param resultCarriesCamera whether the offered result carries a camera declaration
     * @param ourRecipe whether the recipe being prepared is {@code shutterbug:camera}
     * @return true when the result should be blanked
     */
    public static boolean refuse(boolean inputsCarryCamera, boolean resultCarriesCamera, boolean ourRecipe) {
        return inputsCarryCamera || (resultCarriesCamera && !ourRecipe);
    }

    /**
     * Whether this result is the camera the plugin hands out itself.
     * {@code PrepareItemCraftEvent.getRecipe()} reads the crafting container's "current recipe", which
     * the server only fills in once the output has been assembled, so it is regularly still null at the
     * moment the event fires - the registered output has to identify the recipe as well as the key does.
     */
    public boolean isOurCamera(Recipe recipe, ItemStack result) {
        if (recipe instanceof Keyed keyed && keyed.getKey().equals(plugin.key("camera"))) {
            return true;
        }
        return produced != null && result != null && produced.isSimilar(result);
    }

    /** The stack our recipe is registered to hand out, or {@code null} while nothing is registered. */
    public ItemStack produced() {
        return produced == null ? null : produced.clone();
    }

    public void unregister() {
        produced = null;
        Bukkit.removeRecipe(plugin.key("camera"));
    }

    private static Material materialFor(ConfigurationSection keys, char letter) {
        String raw = keys == null ? KEYS.get(String.valueOf(letter)) : keys.getString(String.valueOf(letter),
                KEYS.get(String.valueOf(letter)));
        if (raw == null) {
            return null;
        }
        return Material.matchMaterial(raw.toUpperCase(Locale.ROOT));
    }
}
