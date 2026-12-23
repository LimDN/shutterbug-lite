package dev.keri.shutterbug.film;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.util.TreeSet;
import org.bukkit.map.MapPalette;
import org.junit.jupiter.api.Test;

/**
 * Bright frames and dark frames go muddy for the same reason, and it is not the tracer: the map palette owns
 * about forty neutral steps for the whole 0..255 range and spends them unevenly. Measured against the live
 * table, a grey ramp shows twelve steps below luminance 64, sixteen from 64 to 127, ten from 128 to 191 and
 * five from 192 up. So the checks below count real palette indices rather than trusting a curve to look right.
 */
class FilmExposureTest {

    private static int[] greyRamp(int from, int to) {
        int[] rgb = new int[to - from + 1];
        for (int i = 0; i < rgb.length; i++) {
            int v = from + i;
            rgb[i] = v << 16 | v << 8 | v;
        }
        return rgb;
    }

    /** A ramp with a cool bias, the shape night actually arrives in: the palette has coloured steps there. */
    private static int[] coolRamp(int span) {
        int[] rgb = new int[span];
        for (int v = 0; v < span; v++) {
            rgb[v] = v << 16 | v << 8 | Math.min(255, v + 12);
        }
        return rgb;
    }

    private static int[] scaled(int[] rgb, double gain) {
        int[] out = new int[rgb.length];
        for (int i = 0; i < rgb.length; i++) {
            int v = Math.min(255, (int) Math.round(((rgb[i] >> 16) & 0xFF) * gain));
            out[i] = v << 16 | v << 8 | v;
        }
        return out;
    }

    private static int steps(int[] rgb, boolean dither) {
        TreeSet<Integer> seen = new TreeSet<>();
        for (byte index : ShutterbugFilm.quantizeGrid(rgb, rgb.length, 1, dither)) {
            seen.add((int) index);
        }
        return seen.size();
    }

    private static double meanLuma(int[] rgb) {
        double total = 0.0;
        for (int pixel : rgb) {
            total += 0.299 * ((pixel >> 16) & 0xFF) + 0.587 * ((pixel >> 8) & 0xFF) + 0.114 * (pixel & 0xFF);
        }
        return total / rgb.length;
    }

    private static double meanLumaOfIndices(byte[] indices) {
        double total = 0.0;
        for (byte index : indices) {
            Color colour = MapPalette.getColor(index);
            total += 0.299 * colour.getRed() + 0.587 * colour.getGreen() + 0.114 * colour.getBlue();
        }
        return total / indices.length;
    }

    @Test
    void aSunlitFrameBuysStepsByComingDownIntoTheDenseBand() {
        int[] sunlit = greyRamp(150, 255);
        double gain = ShutterbugFilm.autoExposure(sunlit, 150.0);
        assertTrue(gain < 0.8, "a median of 203 has to come down: " + gain);
        int before = steps(sunlit, false);
        int after = steps(scaled(sunlit, gain), true);
        assertEquals(10, before, "the top of the palette is where these ten live");
        assertTrue(after > before, "moved down and diffused it reads as " + after + " shades, not " + before);
    }

    @Test
    void aNightFrameBuysMoreStepsStillByGoingUp() {
        int[] night = greyRamp(20, 90);
        double gain = ShutterbugFilm.autoExposure(night, 150.0);
        assertEquals(1.6, gain, 1e-9, "the lift stops at the clamp, not at the arithmetic");
        int before = steps(night, false);
        int after = steps(scaled(night, gain), true);
        assertTrue(after > before * 1.4, "night should gain most of a band again: " + before + " -> " + after);
    }

    /**
     * Metering the whole frame, sky included, rather than only the surfaces it was aimed at. A noon capture
     * measured forty-six palette colours metered this way against twenty-seven with the sky left out: the sky
     * is the part that sits in the palette's thin top, so bringing it down is where the frame's steps come
     * from, and a photographer who wants it bright has the dial.
     */
    @Test
    void aFrameUnderABrightSkyComesDownAndTheSkyGainsColours() {
        int[] frame = new int[256];
        for (int i = 0; i < 160; i++) {
            frame[i] = 240 << 16 | 240 << 8 | 255;
        }
        for (int i = 160; i < 256; i++) {
            int v = 100 + (i - 160);
            frame[i] = v << 16 | v << 8 | v;
        }
        double gain = ShutterbugFilm.autoExposure(frame, 150.0);
        assertTrue(gain < 0.7, "the sky counts, so the frame comes down for it: " + gain);

        int[] sky = paleSkyRamp();
        int[] moved = new int[sky.length];
        for (int i = 0; i < sky.length; i++) {
            int v = (int) Math.round(((sky[i] >> 16) & 0xFF) * gain);
            moved[i] = v << 16 | v << 8 | (int) Math.round(255 * gain);
        }
        int before = steps(sky, false);
        int after = steps(moved, true);
        assertEquals(5, before, "the pale blue top of the palette is where these five live");
        assertTrue(after > before * 1.6, "the same ramp reads as " + after + " colours once it is moved down");
    }

    /** The sky the tracer paints at midday: a pale blue ramp, the worst case for a neutral palette. */
    private static int[] paleSkyRamp() {
        int[] sky = new int[106];
        for (int i = 0; i < sky.length; i++) {
            int v = 150 + i;
            sky[i] = v << 16 | v << 8 | 255;
        }
        return sky;
    }

    @Test
    void autoExposureLeavesAWellBehavedFrameAlone() {
        assertEquals(1.008, ShutterbugFilm.autoExposure(greyRamp(0, 255), 128.0), 0.02);
        assertEquals(1.6, ShutterbugFilm.autoExposure(new int[] {0x000000}, 150.0), 1e-9, "no black hole");
        assertEquals(0.62, ShutterbugFilm.autoExposure(new int[] {0xFFFFFF}, 150.0), 1e-9, "no blown-out sun");
    }

    /**
     * The reason a bright wall used to be a plate: multiplying past 255 is a hard stop, and the ordering the
     * palette needs is gone before quantization ever sees the pixels.
     */
    @Test
    void highlightsRollOntoWhiteInsteadOfStackingOnIt() {
        int[] full = greyRamp(0, 255);
        int[] graded = ShutterbugFilm.grade(full, full.length, 1, 1.5, 1.0, 0.0, 0.0);
        int stacked = 0;
        int reordered = 0;
        for (int i = 0; i < graded.length; i++) {
            if (((graded[i] >> 16) & 0xFF) == 255) {
                stacked++;
            }
            if (i > 0 && graded[i] < graded[i - 1]) {
                reordered++;
            }
        }
        assertEquals(0, reordered, "a shoulder may flatten, it may never invert");
        assertEquals(0, stacked, "nothing may pile up on white: " + stacked + " pixels reached 255");

        int straight = 0;
        for (int v = 0; v <= 255; v++) {
            if (Math.round(v * 1.5) > 255) {
                straight++;
            }
        }
        assertTrue(straight > 80, "the same exposure without the shoulder clips " + straight + " values");
    }

    /**
     * Error diffusion belongs to quantization because the palette is what is coarse, and it has to be both
     * deterministic and honest about the average: the archive stores whichever indices it picked.
     */
    @Test
    void ditheringSpreadsThinRampsOverMoreColoursWithoutBrighteningThem() {
        int[] dark = coolRamp(96);
        byte[] plain = ShutterbugFilm.quantizeGrid(dark, dark.length, 1, false);
        byte[] diffused = ShutterbugFilm.quantizeGrid(dark, dark.length, 1, true);
        assertArrayEquals(diffused, ShutterbugFilm.quantizeGrid(dark, dark.length, 1, true), "same pixels in");
        int plainSteps = steps(dark, false);
        int diffusedSteps = steps(dark, true);
        assertTrue(diffusedSteps > plainSteps + 5,
                "the dark range has coloured steps that nearest never reaches: " + plainSteps + " -> "
                        + diffusedSteps);
        double source = meanLuma(dark);
        assertTrue(Math.abs(meanLumaOfIndices(diffused) - source) < 3.0,
                "diffusion redistributes, it does not brighten: source " + source + " vs "
                        + meanLumaOfIndices(diffused));
        assertTrue(Math.abs(meanLumaOfIndices(plain) - meanLumaOfIndices(diffused)) < 3.0,
                "and it lands where the old path landed");
    }

    /** Black and white is a dial the player can turn, so the grade has to actually flatten the chroma. */
    @Test
    void zeroSaturationLeavesNoColourInAnyChannel() {
        int[] red = new int[] {0xFF4030, 0x40FF30, 0x3040FF, 0xF0F0F0};
        int[] flat = ShutterbugFilm.grade(red, red.length, 1, 1.0, 0.0, 0.0, 0.0);
        for (int px = 0; px < flat.length; px++) {
            int r = flat[px] >> 16 & 0xFF;
            int g = flat[px] >> 8 & 0xFF;
            int b = flat[px] & 0xFF;
            assertTrue(r == g && g == b, "pixel " + px + " still carries colour: " + Integer.toHexString(flat[px]));
        }
        int[] kept = ShutterbugFilm.grade(red, red.length, 1, 1.0, 1.04, 0.0, 0.0);
        assertTrue((kept[0] >> 16 & 0xFF) > (kept[0] & 0xFF), "colour mode has to keep the red strong");
    }
}
