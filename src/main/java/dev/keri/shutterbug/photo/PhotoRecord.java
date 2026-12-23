package dev.keri.shutterbug.photo;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.bukkit.configuration.ConfigurationSection;

/** Everything worth remembering about one exposure. */
public record PhotoRecord(int id,
                          String world,
                          double x,
                          double y,
                          double z,
                          float yaw,
                          float pitch,
                          String author,
                          long takenAt,
                          double fov,
                          int reach,
                          int pixelSize,
                          String frame,
                          String name) {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withLocale(Locale.ROOT);
    /**
     * ISO 8601 with an hour-resolution offset. The basic date is deliberate: at six pixels a character,
     * the dashed form runs past the 128 pixel map for half-hour zones such as +0545.
     */
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd HH:mmX")
            .withLocale(Locale.ROOT);

    public PhotoRecord withName(String value) {
        return new PhotoRecord(id, world, x, y, z, yaw, pitch, author, takenAt, fov, reach, pixelSize, frame, value);
    }

    public boolean named() {
        return name != null && !name.isEmpty();
    }

    public String date() {
        return DATE.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(takenAt), ZoneId.systemDefault()));
    }

    /** Map font has no CJK glyphs, so the burned-in caption stays ASCII. */
    public String caption() {
        return caption(ZoneId.systemDefault());
    }

    /**
     * The strip baked under the picture: when it was taken, and in which zone. A 128 px map only has room
     * for about twenty point-font characters, so the coordinates stay out and live in the item lore.
     *
     * @param zone which zone the wall clock should be shown in, since a server's own zone is rarely the
     *        one the photographer cares about
     */
    public String caption(ZoneId zone) {
        return STAMP.format(Instant.ofEpochMilli(takenAt)
                .atZone(zone == null ? ZoneId.systemDefault() : zone));
    }

    public void write(ConfigurationSection section) {
        section.set("world", world);
        section.set("x", x);
        section.set("y", y);
        section.set("z", z);
        section.set("yaw", yaw);
        section.set("pitch", pitch);
        section.set("author", author);
        section.set("taken-at", takenAt);
        section.set("fov", fov);
        section.set("reach", reach);
        section.set("pixel-size", pixelSize);
        section.set("frame", frame);
        section.set("name", name == null || name.isEmpty() ? null : name);
    }

    public static PhotoRecord read(int id, ConfigurationSection section) {
        return new PhotoRecord(id,
                section.getString("world", "?"),
                section.getDouble("x"),
                section.getDouble("y"),
                section.getDouble("z"),
                (float) section.getDouble("yaw"),
                (float) section.getDouble("pitch"),
                section.getString("author", "?"),
                section.getLong("taken-at"),
                section.getDouble("fov"),
                section.getInt("reach"),
                section.getInt("pixel-size", 1),
                section.getString("frame", "white"),
                section.getString("name", null));
    }
}
