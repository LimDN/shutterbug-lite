package dev.keri.shutterbug.render;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Compact table of "how a block looks to the camera". Indexed by the value stored in a
 * {@link SceneGrid} cell, so the tracer never touches Bukkit types.
 */
public final class PaletteTable {

    public static final byte PASS = 0;
    public static final byte TINT = 1;
    public static final byte OPAQUE = 2;

    /** Cell value meaning "nothing recorded here". */
    public static final short EMPTY = 0;

    private int[] rgbTop = new int[64];
    private int[] rgbSide = new int[64];
    private byte[] kind = new byte[64];
    private byte[] emit = new byte[64];
    private final Map<Long, Short> dedup = new HashMap<>();
    private int size = 1;

    private PaletteTable() {
    }

    public static PaletteTable empty() {
        return new PaletteTable();
    }

    public short register(int rgb, byte entryKind, byte emission) {
        return register(rgb, rgb, entryKind, emission);
    }

    public short register(int topRgb, int sideRgb, byte entryKind, byte emission) {
        long key = (((long) topRgb & 0xFFFFFFL) << 40)
                | (((long) sideRgb & 0xFFFFFFL) << 16)
                | (((long) entryKind & 0xFFL) << 8)
                | ((long) emission & 0xFFL);
        Short known = dedup.get(key);
        if (known != null) {
            return known;
        }
        if (size == rgbTop.length) {
            int grown = size * 2;
            rgbTop = Arrays.copyOf(rgbTop, grown);
            rgbSide = Arrays.copyOf(rgbSide, grown);
            kind = Arrays.copyOf(kind, grown);
            emit = Arrays.copyOf(emit, grown);
        }
        short at = (short) size;
        rgbTop[size] = topRgb;
        rgbSide[size] = sideRgb;
        kind[size] = entryKind;
        emit[size] = emission;
        size++;
        dedup.put(key, at);
        return at;
    }

    /** Frozen read-only copy for the render thread; nothing registers colours while it renders. */
    public PaletteTable snapshot() {
        PaletteTable copy = new PaletteTable();
        copy.rgbTop = Arrays.copyOf(rgbTop, size);
        copy.rgbSide = Arrays.copyOf(rgbSide, size);
        copy.kind = Arrays.copyOf(kind, size);
        copy.emit = Arrays.copyOf(emit, size);
        copy.size = size;
        return copy;
    }

    /** Colour of the face the ray hit; {@code topFace} is true for an upward-facing surface. */
    public int rgb(short index, boolean topFace) {
        return topFace ? rgbTop[index] : rgbSide[index];
    }

    public int rgb(short index) {
        return rgbTop[index];
    }

    public byte kind(short index) {
        return kind[index];
    }

    public byte emit(short index) {
        return emit[index];
    }

    public int size() {
        return size;
    }
}
