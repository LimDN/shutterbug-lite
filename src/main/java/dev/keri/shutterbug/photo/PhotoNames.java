package dev.keri.shutterbug.photo;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A photo's hand-typed handle. Kept to ASCII so it survives every client font, every chat click and a
 * plain-text index file, and short enough to type on a keyboard-less client.
 */
public final class PhotoNames {

    public static final int MAX_LENGTH = 16;
    private static final Pattern SHAPE = Pattern.compile("[A-Za-z0-9_]{1," + MAX_LENGTH + "}");

    private PhotoNames() {
    }

    public static boolean valid(String name) {
        return name != null && SHAPE.matcher(name).matches();
    }

    /** @return the lookup key a name is filed under, or {@code null} when it is unusable */
    public static String key(String name) {
        return valid(name) ? name.toLowerCase(Locale.ROOT) : null;
    }

    /** What to tell a player whose name the store will not take. */}
