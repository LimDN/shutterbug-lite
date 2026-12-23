package dev.keri.shutterbug.hd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import org.junit.jupiter.api.Test;

class HdPrintsTest {

    @Test
    void packMetadataOpensEveryFormatTheOldAndNewSchemaWay() {
        String mcmeta = HdPrints.packMcmeta(129);
        assertTrue(mcmeta.contains("\"pack_format\": 129"));
        assertTrue(mcmeta.contains("\"min_format\": 0"));
        assertTrue(mcmeta.contains("\"max_format\": 9999"));
        assertTrue(mcmeta.contains("\"min_inclusive\": 0"));
        assertTrue(mcmeta.contains("\"max_inclusive\": 9999"));
    }

    @Test
    void variantPointsAtTheSlotTextureByAssetId() {
        String json = HdPrints.variantJson(16, 16, 7);
        assertTrue(json.contains("\"asset_id\": \"shutterbug:photo_7\""));
        assertTrue(json.contains("\"width\": 16"));
        assertTrue(json.contains("\"height\": 16"));
    }

    @Test
    void sizesOutsideThePaintableRangeGetClamped() {
        assertEquals(8, HdPrints.clampBlocks(1));
        assertEquals(8, HdPrints.clampBlocks(8));
        assertEquals(16, HdPrints.clampBlocks(16));
        assertEquals(128, HdPrints.clampBlocks(9999));
    }

    @Test
    void onlyWholeMapGridMultiplesArePaintable() {
        assertTrue(HdPrints.isPaintable(8));
        assertTrue(HdPrints.isPaintable(16));
        assertTrue(HdPrints.isPaintable(128));
        assertFalse(HdPrints.isPaintable(12));
        assertFalse(HdPrints.isPaintable(20));
        assertFalse(HdPrints.isPaintable(7));
        assertFalse(HdPrints.isPaintable(136));
    }

    @Test
    void everyPaintableEdgeTilesTheMapGridAndKeepsTheCaption() {
        for (int blocks = 8; blocks <= 128; blocks++) {
            if (!HdPrints.isPaintable(blocks)) {
                continue;
            }
            assertEquals(0, (blocks * 16) % HdFilm.MAP_GRID);
            assertTrue(HdFilm.frame(Layout.of("polaroid"), blocks).captioned());
        }
    }
}
