package dev.keri.shutterbug.pack;

import dev.keri.shutterbug.ShutterbugPlugin;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.bukkit.entity.Player;

/**
 * Lays the bundled camera texture on disk and packs it, because a resource pack has to be served over
 * HTTP before a vanilla client will take it. The zip lands next to the loose files, and its sha1 is
 * logged so it can be pasted straight into {@code resources.pack-hash}.
 */
public final class PackBuilder {

    private static final String ROOT = "camera-pack/";
    /** Entry timestamps are pinned to 1980 so the zip hashes the same on every restart. */
    private static final long DOS_EPOCH = 315_532_800_000L;
    private static final String PAINTING_DIR = "assets/shutterbug/textures/painting/";
    private static final List<String> FILES = List.of(
            ROOT + "pack.mcmeta",
            ROOT + "assets/shutterbug/items/camera.json",
            ROOT + "assets/shutterbug/models/item/camera.json",
            ROOT + "assets/shutterbug/models/item/camera_3d.json",
            ROOT + "assets/shutterbug/textures/item/camera.png",
            ROOT + "assets/shutterbug/textures/item/camera_3d.png",
            ROOT + "assets/shutterbug/items/photo.json",
            ROOT + "assets/shutterbug/models/item/photo.json",
            ROOT + "assets/shutterbug/textures/item/photo.png");

    private final ShutterbugPlugin plugin;

    public PackBuilder(ShutterbugPlugin plugin) {
        this.plugin = plugin;
    }

    /** @return the sha1 of the generated zip, or {@code null} when nothing could be written */
    private String t(String phrase, Object... args) {
        return plugin.lang().t(phrase, args);
    }

    public String build() {
        File zip = new File(plugin.getDataFolder(), "camera-pack.zip");
        if (zip.getParentFile() != null) {
            zip.getParentFile().mkdirs();
        }
        int written = 0;
        try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))) {
            for (String path : FILES) {
                byte[] bytes = read(path);
                if (bytes == null) {
                    plugin.getLogger().warning(t("log-pack-missing", path));
                    continue;
                }
                unzipTo(path, bytes);
                write(out, path.substring(ROOT.length()), bytes);
                written++;
            }
            written += paintings(out);
        } catch (IOException ex) {
            plugin.getLogger().warning(t("log-pack-failed", ex.getMessage()));
            return null;
        }
        return written == 0 ? null : sha1(zip);
    }

    /**
     * The painting artwork a slot reads its texture from. A datapack's {@code resources} folder stays on the
     * server - Java Edition only ships textures inside a resource pack - so a variant whose pixels live in
     * the level's datapack arrives at the client as a missing texture, which renders as purple and black.
     * The same PNGs therefore join the pack, and {@link #refresh()} reissues it after a reprint.
     */
    private int paintings(ZipOutputStream out) throws IOException {
        File[] found = plugin.hd().textureDir().listFiles((at, name) -> name.toLowerCase(Locale.ROOT).endsWith(".png"));
        if (found == null) {
            return 0;
        }
        int copied = 0;
        java.util.Arrays.sort(found);
        for (File png : found) {
            try {
                write(out, PAINTING_DIR + png.getName(), java.nio.file.Files.readAllBytes(png.toPath()));
                copied++;
            } catch (IOException ex) {
                plugin.getLogger().warning(t("log-pack-file", png.getName(), ex.getMessage()));
            }
        }
        return copied;
    }

    private void write(ZipOutputStream out, String entry, byte[] bytes) throws IOException {
        ZipEntry at = new ZipEntry(entry);
        at.setTime(DOS_EPOCH);
        out.putNextEntry(at);
        out.write(bytes);
        out.closeEntry();
    }

    /**
     * Rebuilds the zip and hands it to everyone online, which is the only way a reprinted painting reaches a
     * client. The configured {@code pack-hash} now describes the old file, so it is sent without one.
     */
    public String refresh() {
        String hash = build();
        if (hash == null || !plugin.config().autoSendPack) {
            return hash;
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            player.setResourcePack(plugin.config().packUrl);
        }
        plugin.getLogger().info(t("log-pack-refresh", hash));
        return hash;
    }

    private byte[] read(String path) {
        try (InputStream in = plugin.getResource(path)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException ex) {
            return null;
        }
    }

    private void unzipTo(String path, byte[] bytes) {
        File target = new File(plugin.getDataFolder(), path);
        if (target.getParentFile() != null) {
            target.getParentFile().mkdirs();
        }
        try (OutputStream out = new FileOutputStream(target)) {
            out.write(bytes);
        } catch (IOException ex) {
            plugin.getLogger().warning(t("log-pack-file", path, ex.getMessage()));
        }
    }

    private static String sha1(File file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            try (InputStream in = new FileInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    digest.update(buffer, 0, read);
                }
            }
            StringBuilder out = new StringBuilder();
            for (byte b : digest.digest()) {
                out.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return out.toString();
        } catch (IOException | NoSuchAlgorithmException ex) {
            return null;
        }
    }
}
