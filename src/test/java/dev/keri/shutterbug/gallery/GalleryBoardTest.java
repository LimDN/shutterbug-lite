package dev.keri.shutterbug.gallery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.gallery.GalleryBoard.Sort;
import java.io.File;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The wall's bookkeeping: who may hang and remove what, how the order is chosen, and how pages fall. */
class GalleryBoardTest {

    private static GalleryListing listing(int id, int photoId, String author, long at, List<String> likes) {
        return new GalleryListing(id, photoId, author, at, new LinkedHashSet<>(likes));
    }

    private static GalleryBoard board(File folder) {
        GalleryBoard board = new GalleryBoard(folder, Logger.getLogger("polaroid-test"));
        board.load();
        return board;
    }

    /** Four works whose names, authors, votes and timestamps all disagree about the order. */
    private static GalleryBoard four(File folder) {
        GalleryBoard board = board(folder);
        board.hang(11, "Zoe");
        board.hang(12, "adam");
        board.hang(13, "Zoe");
        board.hang(14, "bea");
        board.vote(1, "Keri", true);
        board.vote(1, "Sam", true);
        board.vote(2, "Keri", true);
        return board;
    }

    private static String title(int photoId) {
        return switch (photoId) {
            case 11 -> "delta";
            case 12 -> "Alpha";
            case 13 -> "charlie";
            default -> null;
        };
    }

    private static List<Integer> photos(List<GalleryListing> listings) {
        return listings.stream().map(GalleryListing::photoId).toList();
    }

    @Test
    void idsMoveForwardAndAPictureHangsOnlyOnce(@TempDir File folder) {
        GalleryBoard board = board(folder);
        GalleryListing first = board.hang(7, "Keri");
        assertNotNull(first);
        assertEquals(1, first.id());
        assertEquals(7, first.photoId());
        assertNull(board.hang(7, "Keri"), "the same photo cannot be hung twice");
        assertEquals(1, board.size());
        assertTrue(board.holds(7));
        assertEquals(7, board.find(first.id()).photoId());
    }

    @Test
    void onlyTheOwnerOrAnAdminTakesAWorkDown(@TempDir File folder) {
        GalleryBoard board = board(folder);
        GalleryListing listing = board.hang(21, "Keri");
        assertFalse(board.remove(listing.id(), "someone-else", false), "a stranger cannot unhang");
        assertEquals(1, board.size());
        assertTrue(board.remove(listing.id(), "KERI", false), "the owner may, whatever the case");
        assertEquals(0, board.size());

        GalleryListing other = board.hang(22, "Keri");
        assertTrue(board.remove(other.id(), "admin", true), "an admin may take anything down");
        assertEquals(0, board.size());
    }

    @Test
    void aVoteIsCountedOncePerPlayerAndCanBeWithdrawn(@TempDir File folder) {
        GalleryBoard board = board(folder);
        int id = board.hang(31, "Keri").id();

        board.vote(id, "Sam", true);
        board.vote(id, "sam", true);
        assertEquals(1, board.find(id).likes(), "the same name in another case is the same voter");
        assertTrue(board.find(id).likedBy("SAM"));

        board.vote(id, "sam", false);
        assertEquals(0, board.find(id).likes());
        assertFalse(board.find(id).likedBy("Sam"));
    }

    @Test
    void eachOrderReadsTheWallDifferently(@TempDir File folder) {
        GalleryBoard board = four(folder);
        assertEquals(List.of(12, 13, 11, 14), photos(board.ordered(Sort.NAME, GalleryBoardTest::title)),
                "Alpha, charlie, delta - and the never-named work last");
        assertEquals(List.of(11, 12, 13, 14), photos(board.ordered(Sort.LIKES, GalleryBoardTest::title)),
                "two likes first, then one, then the rest in hanging order");
        assertEquals(List.of(12, 14, 11, 13), photos(board.ordered(Sort.AUTHOR, GalleryBoardTest::title)),
                "adam, bea, then Zoe's two in hanging order");
        assertEquals(14, photos(board.ordered(Sort.RECENT, GalleryBoardTest::title)).get(0),
                "the newest hang leads when the wall is sorted by time");
    }

    @Test
    void pagesSplitTheWallAndClampAStaleNumber(@TempDir File folder) {
        GalleryBoard board = four(folder);
        assertEquals(2, GalleryBoard.pages(4, 3));
        assertEquals(1, GalleryBoard.pages(0, 27), "an empty wall is still one page");

        assertEquals(3, board.page(Sort.LIKES, GalleryBoardTest::title, 0, 3).size());
        assertEquals(1, board.page(Sort.LIKES, GalleryBoardTest::title, 1, 3).size());
        assertEquals(1, board.page(Sort.LIKES, GalleryBoardTest::title, 99, 3).size(),
                "a stale page lands on the last one instead of an empty wall");
        assertEquals(3, board.page(Sort.LIKES, GalleryBoardTest::title, -4, 3).size(), "and a negative one too");

        assertEquals(0, board.indexOf(Sort.LIKES, GalleryBoardTest::title, 1, 3), "the most liked leads page one");
        assertEquals(1, board.indexOf(Sort.LIKES, GalleryBoardTest::title, 4, 3));
        assertEquals(-1, board.indexOf(Sort.LIKES, GalleryBoardTest::title, 99, 3), "a gone listing has no page");
    }

    @Test
    void theDailyLimitCountsOnlyTodayAndTurnsOffAtZero(@TempDir File folder) {
        GalleryBoard board = board(folder);
        long now = System.currentTimeMillis();
        long today = GalleryBoard.dayStart(now);
        assertTrue(today <= now && now - today < 86_400_000L, "the day starts somewhere behind us");

        board.hang(41, "Keri");
        board.hang(42, "Keri");
        assertEquals(2, board.hungSince("KERI", today), "the count folds the name's case");
        assertEquals(0, board.hungSince("someone-else", today));
        assertFalse(board.mayHang("Keri", 2, today), "two of two is spent");
        assertTrue(board.mayHang("Keri", 3, today));
        assertTrue(board.mayHang("Keri", 0, today), "a limit of zero means no limit");
    }

    @Test
    void theWallSurvivesARestart(@TempDir File folder) {
        GalleryBoard board = board(folder);
        GalleryListing listing = board.hang(51, "Keri");
        board.vote(listing.id(), "Sam", true);
        board.vote(listing.id(), "Zoe", true);
        board.remove(board.hang(52, "bea").id(), "bea", false);

        GalleryBoard reopened = board(folder);
        assertEquals(1, reopened.size());
        GalleryListing back = reopened.find(listing.id());
        assertNotNull(back);
        assertEquals(51, back.photoId());
        assertEquals("Keri", back.author());
        assertEquals(2, back.likes());
        assertTrue(back.likedBy("sam"));
        assertTrue(reopened.holds(51), "the photo is still on the wall after a reload");
        assertTrue(reopened.hang(53, "Keri").id() > listing.id(), "ids do not restart at one");
    }

    @Test
    void aListingCarriesItsOwnVotesAround() {
        GalleryListing plain = listing(1, 5, "Keri", 1_700_000_000_000L, List.of());
        GalleryListing liked = plain.voted("Sam", true);
        assertEquals(0, plain.likes(), "the original is untouched");
        assertEquals(1, liked.likes());
        assertTrue(liked.voted("sam", true) == liked, "a second vote from the same name changes nothing");
        assertEquals(0, liked.voted("Sam", false).likes());
        assertTrue(plain.canRemove("keri", false));
        assertFalse(plain.canRemove("other", false));
        assertTrue(plain.canRemove("other", true));
    }
}
