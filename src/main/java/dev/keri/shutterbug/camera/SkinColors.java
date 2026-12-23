package dev.keri.shutterbug.camera;

import java.awt.image.BufferedImage;

/**
 * The average colour of the body blocks on a player skin, which is how a photographer ends up in their own
 * picture wearing something like their outfit instead of a stock blue.
 *
 * <p>Only the 64 x 64 layout is read: the legacy 64 x 32 skins are half the size and their second row is the
 * hat layer rather than an empty half, so they are rejected instead of averaged into nonsense. A region is
 * averaged with the matching hat-layer pixels composited over it, because hair and most of a shirt live in
 * that layer; fully transparent pixels are left out so a bare arm does not wash the average to black.
 */
public final class SkinColors {

    /** Skin or hair, shirt, sleeve, trousers - in that order. */
    public record Tint(int head, int body, int arm, int legs) {
    }

    private static final int HEAD_X = 8;
    private static final int HEAD_Y = 0;
    private static final int BODY_X = 20;
    private static final int BODY_Y = 16;
    private static final int ARM_X = 44;
    private static final int ARM_Y = 16;
    private static final int LEG_X = 4;
    private static final int LEG_Y = 16;
    /** The hat layer sits half a texture below the body row and half a texture to the right of the head row. */
    private static final int HAT_HEAD_X = 32;
    private static final int HAT_ROW_Y = 32;
    private static final int SIDE = 8;

    private SkinColors() {
    }

    /** @param slim the modern arm model, whose limbs are four pixels thinner than the classic one */
    public static Tint of(BufferedImage skin, boolean slim) {
        if (skin == null || skin.getWidth() < 64 || skin.getHeight() < 64) {
            return null;
        }
        int armWidth = slim ? SIDE - 4 : SIDE;
        Integer head = average(skin, HEAD_X, HEAD_Y, SIDE, SIDE, HAT_HEAD_X, 0);
        Integer body = average(skin, BODY_X, BODY_Y, SIDE, SIDE, 0, HAT_ROW_Y);
        Integer arm = average(skin, ARM_X, ARM_Y, armWidth, SIDE, 0, HAT_ROW_Y);
        Integer legs = average(skin, LEG_X, LEG_Y, SIDE, SIDE, 0, HAT_ROW_Y);
        if (head == null || body == null || arm == null || legs == null) {
            return null;
        }
        return new Tint(head.intValue(), body.intValue(), arm.intValue(), legs.intValue());
    }

    /**
     * The composited mean of one face pair, or {@code null} when every pixel there is transparent.
     *
     * @param hatX the x offset of the same face in the hat layer, added to the region
     * @param hatY ditto for y
     */
    public static Integer average(BufferedImage skin, int x, int y, int width, int height, int hatX, int hatY) {
        long red = 0;
        long green = 0;
        long blue = 0;
        int counted = 0;
        for (int row = y; row < y + height; row++) {
            for (int column = x; column < x + width; column++) {
                int pixel = skin.getRGB(column, row);
                int alpha = (pixel >>> 24) & 0xFF;
                int hat = skin.getRGB(column + hatX, row + hatY);
                int hatAlpha = (hat >>> 24) & 0xFF;
                if (alpha == 0 && hatAlpha == 0) {
                    continue;
                }
                int rgb = hatAlpha == 0 ? pixel & 0xFFFFFF
                        : alpha == 0 ? hat & 0xFFFFFF
                        : mix(pixel & 0xFFFFFF, hat & 0xFFFFFF, hatAlpha / 255.0);
                red += (rgb >> 16) & 0xFF;
                green += (rgb >> 8) & 0xFF;
                blue += rgb & 0xFF;
                counted++;
            }
        }
        return counted == 0 ? null : (int) (red / counted) << 16 | (int) (green / counted) << 8
                | (int) (blue / counted);
    }

    /** Alpha composite of a translucent layer over an opaque one. */
    private static int mix(int under, int over, double weight) {
        int r = (int) ((((over >> 16) & 0xFF) - ((under >> 16) & 0xFF)) * weight) + ((under >> 16) & 0xFF);
        int g = (int) ((((over >> 8) & 0xFF) - ((under >> 8) & 0xFF)) * weight) + ((under >> 8) & 0xFF);
        int b = (int) (((over & 0xFF) - (under & 0xFF)) * weight) + (under & 0xFF);
        return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
