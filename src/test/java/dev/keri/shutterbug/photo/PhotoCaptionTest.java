package dev.keri.shutterbug.photo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.film.CaptionBaker;
import dev.keri.shutterbug.film.ShutterbugFilm;
import dev.keri.shutterbug.film.ShutterbugFilm.Layout;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** The strip burned under a print: an ISO-style time, the zone it was read in, and room left on the map. */
class PhotoCaptionTest {

    /** Midnight UTC, so an offset of +08 lands on the next morning and -08 on the previous afternoon. */
    private static final long AT = Instant.parse("2026-12-23T00:00:00Z").toEpochMilli();

    private static PhotoRecord record() {
        return new PhotoRecord(1, "world", 12.4, -58.2, -3.6, 90.0f, 0.0f, "Keri", AT,
                45.0, 64, 1, "polaroid", null);
    }

    @Test
    void theStripCarriesTheZoneOffsetItWasReadAt() {
        assertEquals("20261223 08:00+08", record().caption(ZoneId.of("Asia/Shanghai")));
        assertEquals("20261222 16:00-08", record().caption(ZoneId.of("America/Los_Angeles")));
        assertEquals("20261223 00:00Z", record().caption(ZoneId.of("UTC")));
    }

    @Test
    void aHalfHourOffsetStillFitsInsideTheFrame() {
        Layout frame = Layout.of("polaroid");
        String widest = record().caption(ZoneId.of("Asia/Kathmandu"));
        int x = frame.margin() + 1;
        int used = bake(widest, x, frame);
        assertTrue(used > 0, "the caption has to paint something");
        assertTrue(x + used <= ShutterbugFilm.MAP_SIZE - frame.margin(),
                widest + " needs " + used + " px of the strip");
        assertTrue(frame.captionY() + PhotoService.captionHeight() <= ShutterbugFilm.MAP_SIZE,
                "the stretched caption has to stay inside the map");
    }

    /** Twelve map pixels of ink, floating inside the strip with air above and below. */
    @Test
    void theCaptionIsStretchedAndBreathesInsideTheStrip() {
        Layout frame = Layout.of("polaroid");
        String text = record().caption(ZoneId.of("Asia/Shanghai"));
        byte[] flat = new byte[ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE];
        byte[] tall = new byte[ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE];
        CaptionBaker.bake(flat, ShutterbugFilm.MAP_SIZE, frame.margin() + 1, frame.captionY(), text, INK, 1);
        CaptionBaker.bake(tall, ShutterbugFilm.MAP_SIZE, frame.margin() + 1, frame.captionY(), text, INK,
                PhotoService.captionHeight());
        int from = frame.captionY() * ShutterbugFilm.MAP_SIZE;
        int flatRows = inkHeight(flat, from);
        int tallRows = inkHeight(tall, from);
        assertEquals(5, flatRows, "the map font only carries ink in five rows");
        assertEquals(10, tallRows, "the caption should stand ten map pixels tall");
        assertEquals(ShutterbugFilm.CAPTION_INSET,
                frame.captionY() - (frame.margin() + frame.photoHeight()), "air above the caption");
        assertEquals(ShutterbugFilm.CAPTION_INSET, ShutterbugFilm.MAP_SIZE - (frame.captionY() + tallRows),
                "air below the caption");
    }

    /** @return how many map rows between {@code from} and the end of the canvas carry ink */
    private static int inkHeight(byte[] canvas, int from) {
        int lowest = -1;
        int highest = -1;
        for (int px = from; px < canvas.length; px++) {
            if (canvas[px] != INK) {
                continue;
            }
            int row = px / ShutterbugFilm.MAP_SIZE;
            if (highest < 0) {
                highest = row;
            }
            lowest = row;
        }
        return lowest < 0 ? 0 : lowest - highest + 1;
    }

    private static final byte INK = 42;

    private static int bake(String text, int x, Layout frame) {
        byte[] canvas = new byte[ShutterbugFilm.MAP_SIZE * ShutterbugFilm.MAP_SIZE];
        return CaptionBaker.bake(canvas, ShutterbugFilm.MAP_SIZE, x, frame.captionY(), text, INK,
                PhotoService.captionHeight());
    }
}
