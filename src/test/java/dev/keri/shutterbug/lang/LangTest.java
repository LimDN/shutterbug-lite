package dev.keri.shutterbug.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How an id is looked up, and whether the two tables that ship in the jar are usable at all. */
class LangTest {

    @Test
    void anIdReadsInTheRequestedLanguage() {
        assertEquals("取景模式", Lang.of("zh").t("view-title"));
        assertEquals("Framing", Lang.of("en").t("view-title"));
    }

    /** A language with no table of its own still gets English, which is the point of the default. */
    @Test
    void aMissingLanguageFallsBackToEnglish() {
        assertEquals("Shot taken - developing", Lang.of("fr").t("shoot-snap"));
    }

    /** A typo has to show itself instead of printing nothing. */
    @Test
    void anUnknownIdPrintsItself() {
        assertEquals("no-such-phrase-anywhere", Lang.of("en").t("no-such-phrase-anywhere"));
    }

    @Test
    void theNumbersOfASentenceSurviveTheSwap() {
        assertEquals("The camera is still winding on - wait 3 more seconds",
                Lang.of("en").t("shoot-cooldown", 3));
        assertEquals("相机仍在回卷，请等待 3 秒", Lang.of("zh").t("shoot-cooldown", 3));
    }

    /**
     * Both shipped tables have to parse, agree on which ids exist, and keep the placeholders of a sentence
     * in step, or the wording quietly loses a number.
     */
    @Test
    void theShippedTablesMatchEachOther() throws IOException {
        Map<String, String> english = table("en");
        Map<String, String> chinese = table("zh");
        assertTrue(english.size() > 90, "the English table is filled in: " + english.size());
        assertEquals(chinese.keySet(), english.keySet(), "every id exists in both languages");
        for (String id : english.keySet()) {
            assertFalse(english.get(id).isBlank(), id + " has wording");
            assertFalse(english.get(id).contains("·"), id + " has no middle dot");
            assertEquals(count(chinese.get(id), '%'), count(english.get(id), '%'),
                    id + " keeps its placeholders");
        }
    }

    /**
     * The framing bar is a single centred line, and showing all five dials pushed it off both edges in
     * English. Only the lit dial is drawn now, so the budget that has to hold is the hint plus the widest
     * dial name and value the shipped tables can produce.
     */
    @Test
    void theFramingBarStaysOnScreen() throws IOException {
        for (String code : new String[] {"en", "zh"}) {
            Map<String, String> table = table(code);
            int dial = 0;
            int value = 0;
            for (Map.Entry<String, String> at : table.entrySet()) {
                int width = columns(at.getValue());
                if (at.getKey().startsWith("dial-")) {
                    dial = Math.max(dial, width);
                } else if (at.getKey().startsWith("tier-")) {
                    value = Math.max(value, width);
                }
            }
            int line = dial + 1 + value + 2 + columns(table.get("tips-view-hint"));
            assertTrue(line <= 96, code + " framing bar needs " + line + " columns");
        }
    }

    /** A CJK glyph takes two columns in the game font where a latin one takes one. */
    private static int columns(String text) {
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            total += text.charAt(i) > 0x1FFF ? 2 : 1;
        }
        return total;
    }

    private static Map<String, String> table(String code) throws IOException {
        try (InputStream in = LangTest.class.getResourceAsStream("/lang/" + code + ".yml")) {
            assertTrue(in != null, "lang/" + code + ".yml has to be inside the jar");
            return Lang.read(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static int count(String text, char needle) {
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == needle) {
                total++;
            }
        }
        return total;
    }
}
