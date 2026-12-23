package dev.keri.shutterbug.share;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.lang.Lang;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Who is still clickable on the board, and who is not. */
class ShareBoardTest {

    private static ShareCard card(String name) {
        return new ShareCard("Keri", ShareCard.Kind.ITEM, "minecraft:" + name, "item.minecraft." + name, name, 1,
                List.of(), Lang.of("zh"));
    }

    @Test
    void everyPublishGetsItsOwnNumber() {
        ShareBoard board = new ShareBoard();
        ShareBoard.Entry first = board.publish(card("stone"), null);
        ShareBoard.Entry second = board.publish(card("dirt"), null);
        assertTrue(second.id() > first.id(), "ids move forward");
        assertEquals(2, board.size());
        assertEquals(first.id(), board.find(first.id()).id());
        assertEquals("stone", board.find(first.id()).card().displayName());
    }

    @Test
    void theEntryCarriesItsOwnNumberIntoTheChatLine() {
        ShareBoard.Entry entry = new ShareBoard().publish(card("stone"), null);
        assertEquals(entry.card().line(entry.id()), entry.line(), "the line is built with this entry's id");
    }

    @Test
    void anUnknownShareIsSimplyNotThere() {
        assertNull(new ShareBoard().find(4711));
    }

    @Test
    void aShareStopsAnsweringOnceItsTimeIsUp() {
        ShareBoard.Entry entry = new ShareBoard().publish(card("stone"), null);
        long born = entry.publishedAt();
        assertFalse(entry.expired(born, 1_000L), "still fresh at its own timestamp");
        assertFalse(entry.expired(born + 999L, 1_000L));
        assertTrue(entry.expired(born + 1_001L, 1_000L), "a second late and it is gone");
    }

    @Test
    void findDropsWhatExpiredWhileNobodyWasLooking() throws InterruptedException {
        ShareBoard board = new ShareBoard(40L);
        int id = board.publish(card("stone"), null).id();
        assertNotNull(board.find(id), "alive right away");
        Thread.sleep(120L);
        assertNull(board.find(id), "gone once the ttl ran out");
        assertEquals(0, board.size(), "and it left the table on the way out");
    }

    @Test
    void theOldestSharesMakeRoomForTheNewest() {
        ShareBoard board = new ShareBoard();
        int first = board.publish(card("item0"), null).id();
        int last = first;
        for (int i = 1; i <= ShareBoard.CAP; i++) {
            last = board.publish(card("item" + i), null).id();
        }
        assertEquals(ShareBoard.CAP, board.size(), "the table never grows past its cap");
        assertNull(board.find(first), "the oldest share is the one that got dropped");
        assertNotNull(board.find(last), "the newest is still clickable");
    }
}
