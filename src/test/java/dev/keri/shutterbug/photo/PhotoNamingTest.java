package dev.keri.shutterbug.photo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.lang.Lang;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.Test;

/** The naming prompt the shutter sends off, and the shape of a name the archive will file. */
class PhotoNamingTest {

    private static String readable(Component component) {
        StringBuilder out = new StringBuilder();
        walk(component, out);
        return out.toString();
    }

    private static void walk(Component component, StringBuilder out) {
        if (component instanceof TextComponent text) {
            out.append(text.content());
        } else if (component instanceof TranslatableComponent translated) {
            out.append('<').append(translated.key()).append('>');
        }
        for (Component child : component.children()) {
            walk(child, out);
        }
    }

    /** The command a click would prefill, or {@code null} when the component is not clickable. */
    private static String suggestion(Component component) {
        ClickEvent<?> click = component.clickEvent();
        assertNotNull(click, "the naming line has to be clickable");
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, click.action(), "the name is the player's to type");
        return ((ClickEvent.Payload.Text) click.payload()).value();
    }

    @Test
    void thePromptAsksForANameAndPrefillsTheCommandForThisPhoto() {
        Component line = PhotoService.namingPrompt(Lang.of("zh"), 42);
        assertTrue(readable(line).startsWith("照片 #42 已就绪"), readable(line));
        assertTrue(readable(line).contains("点击此处命名"), readable(line));
        assertEquals("/photo name 42 ", suggestion(line.children().get(0)));
        assertNotNull(line.children().get(0).hoverEvent());
    }

    @Test
    void thePromptSpellsOutTheCharsetTheStoreAccepts() {
        Component tail = PhotoService.namingPrompt(Lang.of("zh"), 1).children().get(1);
        String text = ((TextComponent) tail).content();
        assertTrue(text.contains("16"), text);
        assertTrue(text.contains("下划线"), text);
    }

    @Test
    void onlyShortAsciiHandlesGetFiled() {
        assertTrue(PhotoNames.valid("sunset_1"));
        assertTrue(PhotoNames.valid("A"));
        assertTrue(PhotoNames.valid("abcdefghijklmnop"));
        assertFalse(PhotoNames.valid("abcdefghijklmnopq"));
        assertFalse(PhotoNames.valid(""));
        assertFalse(PhotoNames.valid(null));
        assertFalse(PhotoNames.valid("two words"));
        assertFalse(PhotoNames.valid("照片"));
        assertFalse(PhotoNames.valid("dash-name"));
        assertFalse(PhotoNames.valid("hash#1"));
    }

    @Test
    void theLookupKeyFoldsCaseAndRefusesGarbage() {
        assertEquals("sunset_1", PhotoNames.key("Sunset_1"));
        assertEquals("sunset_1", PhotoNames.key("sunset_1"));
        assertNull(PhotoNames.key("照片"));
    }
}
