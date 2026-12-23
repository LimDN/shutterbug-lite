package dev.keri.shutterbug.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

/**
 * Reading a player skin down to four colours. The camera cannot draw a face, but it can print a person in
 * something like their shirt and trousers, and that only works if the regions are the ones the 64 x 64 layout
 * actually puts there.
 */
class SkinColorsTest {

    private static BufferedImage blank() {
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        return skin;
    }

    private static void fill(BufferedImage skin, int x, int y, int width, int height, int argb) {
        for (int row = y; row < y + height; row++) {
            for (int column = x; column < x + width; column++) {
                skin.setRGB(column, row, argb);
            }
        }
    }

    /** Every base face painted a different colour, so a wrong region cannot pass as a right one. */
    private static BufferedImage marked() {
        BufferedImage skin = blank();
        fill(skin, 8, 0, 8, 16, 0xFF112233);    // head: top and front
        fill(skin, 20, 16, 8, 16, 0xFF445566);  // torso
        fill(skin, 44, 16, 8, 16, 0xFF778899);  // right arm
        fill(skin, 4, 16, 8, 16, 0xFFAABBCC);   // right leg
        return skin;
    }

    @Test
    void eachBodyBlockReadsItsOwnRegion() {
        SkinColors.Tint tint = SkinColors.of(marked(), false);
        assertEquals(0x112233, tint.head());
        assertEquals(0x445566, tint.body());
        assertEquals(0x778899, tint.arm());
        assertEquals(0xAABBCC, tint.legs());
    }

    /** Hair and most of a shirt live in the hat layer, so an opaque overlay replaces what is under it. */
    @Test
    void theHatLayerWinsWhereItIsOpaque() {
        BufferedImage skin = marked();
        fill(skin, 40, 0, 8, 16, 0xFF00FF00);
        SkinColors.Tint tint = SkinColors.of(skin, false);
        assertEquals(0x00FF00, tint.head(), "the head overlay sits half a texture to the right");
        assertEquals(0x445566, tint.body(), "and nothing was painted over the torso");
    }

    @Test
    void aTransparentOverlayLetsTheBaseThrough() {
        BufferedImage skin = marked();
        fill(skin, 20, 48, 8, 16, 0x00000000);
        assertEquals(0x445566, SkinColors.of(skin, false).body());
    }

    /** A half-transparent hat pulls the average towards itself by roughly its own weight. */
    @Test
    void aTranslucentOverlayBlends() {
        BufferedImage skin = marked();
        fill(skin, 4, 16, 8, 16, 0xFF000000);
        fill(skin, 4, 48, 8, 16, 0x80FFFFFF);
        int legs = SkinColors.of(skin, false).legs();
        assertTrue(legs > 0x606060 && legs < 0xC0C0C0, "half white over the trousers: " + Integer.toHexString(legs));
    }

    /** A slim model has four-pixel arms, so the classic eight-wide window would swallow the torso behind it. */
    @Test
    void aSlimSkinNarrowsTheArmWindow() {
        BufferedImage skin = marked();
        fill(skin, 48, 16, 4, 16, 0xFF0000FF);
        assertEquals(0x778899, SkinColors.of(skin, true).arm(), "slim reads only the four pixels it owns");
        assertTrue(SkinColors.of(skin, false).arm() != 0x778899, "classic reaches across into its neighbour");
    }

    @Test
    void anAllTransparentSkinIsNoTintAtAll() {
        assertNull(SkinColors.of(blank(), false));
    }

    /** The legacy 64 x 32 layout puts the hat where this code expects the second row of legs. */
    @Test
    void aLegacyTextureIsRefused() {
        BufferedImage tiny = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        fill(tiny, 8, 0, 8, 16, 0xFF112233);
        assertNull(SkinColors.of(tiny, false));
        assertNull(SkinColors.of(null, false));
    }
}
