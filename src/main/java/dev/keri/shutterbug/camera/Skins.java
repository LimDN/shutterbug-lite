package dev.keri.shutterbug.camera;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;

/**
 * The recorded skin of each player who has been online this session, so a photograph can tint a person with
 * their own clothes.
 *
 * <p>Two things decide whether anything is here. An offline-mode server has no Mojang profile to read, so
 * {@link PlayerTextures} is empty and the player keeps the colour their type was given. And the texture URL
 * points at a third party, so it is fetched off the main thread, once per player, and never retried after a
 * failure: a camera should not stall the tick loop or hammer an endpoint that is down.
 */
public final class Skins {

    private final Map<UUID, SkinColors.Tint> tints = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> asked = new ConcurrentHashMap<>();
    private final Path cache;
    private final java.util.logging.Logger log;

    public Skins(Path cache, java.util.logging.Logger log) {
        this.cache = cache;
        this.log = log;
    }

    /** @return the averaged skin colours, or {@code null} when nothing was recorded for that player */
    public SkinColors.Tint of(UUID who) {
        return who == null ? null : tints.get(who);
    }

    /** Reads from disk first, because a skin does not change often enough to refetch on every join. */
    public void load(Player player) {
        UUID who = player.getUniqueId();
        if (tints.containsKey(who) || asked.putIfAbsent(who, Boolean.TRUE) != null) {
            return;
        }
        boolean slim = slim(player);
        SkinColors.Tint stored = read(who, slim);
        if (stored != null) {
            tints.put(who, stored);
            return;
        }
        URI url = skinUrl(player);
        if (url == null) {
            return;
        }
        Thread.ofVirtual().name("shutterbug-skin").start(() -> fetch(who, url, slim));
    }

    public void forget(UUID who) {
        asked.remove(who);
    }

    private static URI skinUrl(Player player) {
        try {
            PlayerTextures textures = player.getPlayerProfile().getTextures();
            if (textures == null || textures.getSkin() == null) {
                return null;
            }
            return textures.getSkin().toURI();
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean slim(Player player) {
        try {
            return player.getPlayerProfile().getTextures().getSkinModel() == PlayerTextures.SkinModel.SLIM;
        } catch (Exception ex) {
            return false;
        }
    }

    private void fetch(UUID who, URI url, boolean slim) {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
            HttpRequest request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(10)).GET().build();
            byte[] body = client.send(request, HttpResponse.BodyHandlers.ofByteArray()).body();
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(body));
            SkinColors.Tint tint = SkinColors.of(image, slim);
            if (tint == null) {
                return;
            }
            tints.put(who, tint);
            write(who, body);
        } catch (IOException ex) {
            log.info("skin texture unreadable for " + who + ": " + ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.info("skin texture failed for " + who + ": " + ex);
        }
    }

    private SkinColors.Tint read(UUID who, boolean slim) {
        Path file = file(who);
        if (!Files.isReadable(file)) {
            return null;
        }
        try {
            return SkinColors.of(ImageIO.read(file.toFile()), slim);
        } catch (Exception ex) {
            return null;
        }
    }

    private void write(UUID who, byte[] png) {
        try {
            Files.createDirectories(cache);
            Files.write(file(who), png);
        } catch (IOException ex) {
            log.fine("skin cache write skipped: " + ex);
        }
    }

    private Path file(UUID who) {
        return cache.resolve(who.toString().toLowerCase(Locale.ROOT) + ".png");
    }
}
