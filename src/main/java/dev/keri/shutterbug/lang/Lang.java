package dev.keri.shutterbug.lang;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Player-facing wording, looked up by a stable id such as {@code shoot-cooldown}. The id is never a
 * sentence, so rewording one language cannot break a lookup, and a phrase that no language has filled in
 * prints its own id rather than silently disappearing.
 *
 * <p>English is both the default and the fallback: a table for another language is laid on top of it.
 * Tables ship inside the jar under {@code lang/<code>.yml}, and a server can rewrite any entry, or add a
 * language, by dropping {@code plugins/Shutterbug/lang/<code>.yml} next to the config - no rebuild.
 */
public final class Lang {

    /** The language the server uses when nothing is configured. */
    public static final String DEFAULT = "en";

    private final String code;
    private final Map<String, String> table;
    private final Map<String, String> fallback;

    private Lang(String code, Map<String, String> table, Map<String, String> fallback) {
        this.code = code;
        this.table = table;
        this.fallback = fallback;
    }

    /** The tables that ship in the jar, with English underneath whatever else was asked for. */
    public static Lang of(String wanted) {
        String code = wanted == null || wanted.isBlank() ? DEFAULT : wanted.trim().toLowerCase(Locale.ROOT);
        Map<String, String> english = readBundled(DEFAULT);
        if (code.equals(DEFAULT)) {
            return new Lang(code, english, english);
        }
        return new Lang(code, readBundled(code), english);
    }

    /** The jar tables plus whatever the server has written over them in its own data folder. */
    public static Lang load(Plugin plugin, String wanted) {
        Lang base = of(wanted);
        Path override = Path.of(plugin.getDataFolder().getPath(), "lang", base.code + ".yml");
        if (!Files.isReadable(override)) {
            return base;
        }
        Map<String, String> merged = new HashMap<>(base.table);
        try (Reader in = Files.newBufferedReader(override, StandardCharsets.UTF_8)) {
            merged.putAll(read(in));
        } catch (IOException ex) {
            plugin.getLogger().warning("语言表 " + override + " 没能读进来：" + ex.getMessage());
        }
        return new Lang(base.code, Map.copyOf(merged), base.fallback);
    }

    /** Whether any table - shipped or written by the server - exists under this code. */
    public static boolean knows(Plugin plugin, String code) {
        String wanted = code == null ? "" : code.trim().toLowerCase(Locale.ROOT);
        return !wanted.isEmpty() && (bundled(wanted) != null
                || Files.isReadable(Path.of(plugin.getDataFolder().getPath(), "lang", wanted + ".yml")));
    }

    public String code() {
        return code;
    }

    /** @return how many ids this language actually fills in */
    public int size() {
        return table.size();
    }

    /** The wording for an id: this language, then English, then the id itself. */
    public String t(String id) {
        return table.getOrDefault(id, fallback.getOrDefault(id, id));
    }

    /** The same, with the numbers and names of the sentence filled in. */
    public String t(String id, Object... args) {
        return String.format(t(id), args);
    }

    /** Parse a phrase table; blank values are dropped so they cannot silence a phrase. */
    public static Map<String, String> read(Reader in) {
        return read(YamlConfiguration.loadConfiguration(in));
    }

    private static Map<String, String> readBundled(String code) {
        try (InputStream in = Lang.class.getResourceAsStream("/lang/" + code + ".yml")) {
            return in == null ? Map.of()
                    : read(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            return Map.of();
        }
    }

    private static java.net.URL bundled(String code) {
        return Lang.class.getResource("/lang/" + code + ".yml");
    }

    private static Map<String, String> read(YamlConfiguration table) {
        Map<String, String> out = new HashMap<>();
        merge(out, table);
        return Map.copyOf(out);
    }

    private static void merge(Map<String, String> into, YamlConfiguration table) {
        if (table == null) {
            return;
        }
        for (Map.Entry<String, Object> entry : table.getValues(false).entrySet()) {
            if (entry.getValue() instanceof String text && !text.isEmpty()) {
                into.put(entry.getKey(), text);
            }
        }
    }
}
