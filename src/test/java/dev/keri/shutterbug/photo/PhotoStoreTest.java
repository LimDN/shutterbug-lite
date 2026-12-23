package dev.keri.shutterbug.photo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import dev.keri.shutterbug.lang.Lang;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The archive: grid-sized files, a batched index, and names as the lookup key. */
class PhotoStoreTest {

    private static final int ID = 7;

    private static PhotoRecord record(int id, int grain) {
        return new PhotoRecord(id, "world", 1.5, 64.0, -2.5, 90.0f, 0.0f, "Keri", 1_700_000_000_000L,
                45.0, 64, grain, "polaroid", null);
    }

    private static PhotoStore open(File folder) {
        PhotoStore store = new PhotoStore(folder, Logger.getLogger("polaroid-test"), Lang.of("zh"));
        store.load();
        return store;
    }

    private static byte[] grid(int width, int height) {
        byte[] grid = new byte[width * height];
        for (int i = 0; i < grid.length; i++) {
            grid[i] = (byte) (i % 128);
        }
        return grid;
    }

    @Test
    void anExposureCostsItsGridRatherThanAFixedCanvas(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        Layout layout = Layout.of("polaroid");
        int width = layout.photoWidth() / 2;
        int height = layout.photoHeight() / 2;
        store.savePhoto(record(ID, 2), grid(width, height), width, height);
        store.flush();
        File file = new File(folder, "photos" + File.separator + ID + ".grid");
        assertTrue(file.exists());
        assertEquals(4 + width * height, file.length());
        assertTrue(file.length() < ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE / 5);
        assertTrue(store.holds(ID));
    }

    @Test
    void readingAGridBackGivesTheCanvasTheMapWants(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        Layout layout = Layout.of("polaroid");
        int width = layout.photoWidth() / 2;
        int height = layout.photoHeight() / 2;
        byte[] source = grid(width, height);
        store.savePhoto(record(ID, 2), source, width, height);
        byte[] canvas = store.pixels(ID);
        assertNotNull(canvas);
        assertArrayEquals(ShutterbugFilm.rebuild(source, width, height, layout), canvas);
        assertEquals(ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE, canvas.length);
    }

    @Test
    void theIndexIsWrittenInBatchesNotPerExposure(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        File index = new File(folder, "photos.yml");
        store.savePhoto(record(ID, 1), grid(112, 104), 112, 104);
        assertFalse(index.exists(), "a shutter should not rewrite the whole index");
        store.flush();
        assertTrue(index.exists());
        PhotoStore reopened = open(folder);
        assertTrue(reopened.knows(ID));
        assertNotNull(reopened.record(ID));
    }

    @Test
    void aNameBecomesTheWayToFindThePhotoAgain(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        store.savePhoto(record(ID, 1), grid(112, 104), 112, 104);
        assertEquals(PhotoStore.NameStatus.SET, store.rename(ID, "Sunset_2"));
        assertEquals(ID, store.byName("sunset_2"));
        assertEquals(ID, store.byName("SUNSET_2"));
        assertEquals(java.util.List.of("sunset_2"), store.names());
        store.savePhoto(record(8, 1), grid(112, 104), 112, 104);
        assertEquals(PhotoStore.NameStatus.SET, store.rename(8, "sunset"));
        assertEquals(PhotoStore.NameStatus.TAKEN, store.rename(8, "SUNSET_2"));
        assertEquals(PhotoStore.NameStatus.TAKEN, store.rename(7, "Sunset"));
        assertEquals(8, store.byName("sunset"));
        assertEquals(ID, store.byName("sunset_2"));
        assertTrue(store.namesStartingWith("sun").contains("sunset_2"));
    }

    @Test
    void renamingTwiceRetiresTheOldHandle(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        store.savePhoto(record(ID, 1), grid(112, 104), 112, 104);
        store.rename(ID, "first");
        assertEquals(PhotoStore.NameStatus.SET, store.rename(ID, "second"));
        assertEquals(-1, store.byName("first"));
        assertEquals(ID, store.byName("second"));
        assertEquals(java.util.List.of("second"), store.names());
        store.flush();
        assertEquals(-1, open(folder).byName("first"));
    }

    @Test
    void namesThatWouldBreakTheIndexOrTheChatLineAreRefused(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        store.savePhoto(record(ID, 1), grid(112, 104), 112, 104);
        assertEquals(PhotoStore.NameStatus.INVALID, store.rename(ID, "照片"));
        assertEquals(PhotoStore.NameStatus.INVALID, store.rename(ID, "two words"));
        assertEquals(PhotoStore.NameStatus.INVALID, store.rename(ID, "abcdefghijklmnopq"));
        assertEquals(PhotoStore.NameStatus.INVALID, store.rename(ID, ""));
        assertEquals(PhotoStore.NameStatus.UNKNOWN, store.rename(404, "missing"));
        assertEquals(-1, store.byName("照片"));
    }

    @Test
    void namingWritesTheIndexStraightAwaySoItSurvivesACrash(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        store.savePhoto(record(ID, 1), grid(112, 104), 112, 104);
        store.rename(ID, "keepsake");
        PhotoStore reopened = open(folder);
        assertEquals(ID, reopened.byName("keepsake"));
        assertEquals("keepsake", reopened.record(ID).name());
    }

    @Test
    void oldSixteenKibibyteFilesFoldIntoGridsOnFirstRead(@TempDir File folder) throws IOException {
        PhotoStore store = open(folder);
        Layout layout = Layout.of("polaroid");
        int width = layout.photoWidth() / 2;
        int height = layout.photoHeight() / 2;
        byte[] source = grid(width, height);
        store.savePhoto(record(ID, 2), source, width, height);
        byte[] canvas = store.pixels(ID);
        File photos = new File(folder, "photos");
        Files.delete(new File(photos, ID + ".grid").toPath());
        File legacy = new File(photos, ID + ".map");
        Files.write(legacy.toPath(), canvas);

        assertArrayEquals(canvas, store.pixels(ID));
        assertFalse(legacy.exists(), "the legacy file should be retired once it is folded");
        assertTrue(new File(photos, ID + ".grid").exists());
        assertEquals(4 + width * height, new File(photos, ID + ".grid").length());
        assertArrayEquals(canvas, store.pixels(ID));
    }

    @Test
    void filesWithoutAnIndexEntryAreStillKnownToExist(@TempDir File folder) throws IOException {
        File photos = new File(folder, "photos");
        assertTrue(photos.mkdirs());
        Files.write(new File(photos, "999.grid").toPath(), grid(8, 8));
        Files.write(new File(photos, "888.map").toPath(), new byte[ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE]);
        PhotoStore store = open(folder);
        assertTrue(store.knows(999));
        assertTrue(store.knows(888));
        assertEquals(2, store.count());
    }
}
