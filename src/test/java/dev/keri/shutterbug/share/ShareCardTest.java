package dev.keri.shutterbug.share;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.keri.shutterbug.lang.Lang;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

/** The wording of a shared chat line, checked without a server. */
class ShareCardTest {

    private static final List<String> NO_FACTS = List.of();

    private static ShareCard camera(String name, int count, List<String> facts) {
        return new ShareCard("Keri", ShareCard.Kind.ITEM, "minecraft:spyglass", "item.minecraft.spyglass", name,
                count, facts, Lang.of("zh"));
    }

    /** Everything a reader sees, in order, with translated names marked so they are not silently dropped. */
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

    /** The bracketed item name - the second child, since the author is the line itself. */
    private static Component target(Component line) {
        return line.children().get(1);
    }

    @Test
    void aShareSaysWhoSharedWhat() {
        Component line = camera("Camera", 1, NO_FACTS).line(7);
        assertEquals("Keri 分享了 [Camera]", readable(line));
        assertEquals("Keri", ((TextComponent) line).content());
        assertEquals(NamedTextColor.GRAY, line.children().get(0).color());
    }

    /** The command a click would run, or {@code null} when the component is not clickable. */
    private static String command(Component component) {
        ClickEvent<?> click = component.clickEvent();
        assertNotNull(click, "the item part has to be clickable");
        assertEquals(ClickEvent.Action.RUN_COMMAND, click.action());
        return ((ClickEvent.Payload.Text) click.payload()).value();
    }

    @Test
    void clickingRunsTheShowcaseCommandForThisShare() {
        assertEquals(ShareCard.viewCommand(7), command(target(camera("Camera", 1, NO_FACTS).line(7))));
        assertEquals("/photo view 7", command(target(camera("Camera", 1, NO_FACTS).line(7))));
    }

    @Test
    void aPhotoCarriesAGoldTagBeforeItsName() {
        ShareCard photo = new ShareCard("Keri", ShareCard.Kind.PHOTO, "minecraft:filled_map",
                "item.minecraft.filled_map", "Shutterbug #12", 1, NO_FACTS, Lang.of("zh"));
        Component line = photo.line(3);
        assertEquals("Keri 分享了 照片 [Shutterbug #12]", readable(line));
        Component part = target(line);
        assertEquals("照片", ((TextComponent) part).content());
        assertEquals(NamedTextColor.GOLD, part.color());
    }

    @Test
    void aPlainItemOpensWithTheBracketsNotATag() {
        Component line = camera("Camera", 1, NO_FACTS).line(1);
        assertFalse(readable(line).contains("photo"), "the card prints the source wording");
        Component part = target(line);
        assertEquals("[", ((TextComponent) part).content());
        assertEquals(2, part.children().size(), "the name and a closing bracket");
        assertEquals("]", ((TextComponent) part.children().get(1)).content());
    }

    @Test
    void anUnnamedItemFallsBackToTheClientTranslation() {
        String text = readable(camera(null, 1, NO_FACTS).line(1));
        assertEquals("Keri 分享了 [<item.minecraft.spyglass>]", text);
    }

    @Test
    void theHoverCarriesTheMetadataAndTheHint() {
        ShareCard photo = new ShareCard("Keri", ShareCard.Kind.PHOTO, "minecraft:filled_map",
                "item.minecraft.filled_map", "Shutterbug #12", 3,
                List.of("照片 #12 - 拍摄 Keri", "坐标 world 12 63 -48"), Lang.of("zh"));
        Component hover = photo.tooltip();
        assertNotNull(hover, "hovering has to show something");
        String text = readable(hover);
        assertTrue(text.contains("Shutterbug #12"), text);
        assertTrue(text.contains("minecraft:filled_map x3"), text);
        assertTrue(text.contains("照片 #12 - 拍摄 Keri"), text);
        assertTrue(text.contains("坐标 world 12 63 -48"), text);
        assertTrue(text.endsWith("点击查看展示"), text);
        assertFalse(text.contains("·"), "facts are joined with a dash, never a middle dot");
        assertEquals(5, text.split("\n").length, "name, id, two facts, hint");
    }

    @Test
    void aSingleItemDoesNotShoutItsCount() {
        assertFalse(readable(camera("Camera", 1, NO_FACTS).tooltip()).contains(" x"));
        assertTrue(readable(camera("Camera", 2, NO_FACTS).tooltip()).contains("minecraft:spyglass x2"));
    }

    @Test
    void theLineHoversWithExactlyWhatTheCardBuilds() {
        ShareCard card = camera("Camera", 1, List.of("相机 SPYGLASS"));
        Component hover = (Component) target(card.line(9)).hoverEvent().value();
        assertEquals(readable(card.tooltip()), readable(hover));
    }

    @Test
    void factsAreCopiedSoACallerCannotGrowThemAfterwards() {
        List<String> facts = new ArrayList<>(List.of("照片 #1"));
        ShareCard card = new ShareCard("Keri", ShareCard.Kind.PHOTO, "minecraft:filled_map",
                "item.minecraft.filled_map", null, 1, facts, Lang.of("zh"));
        facts.add("sneaked in");
        assertEquals(1, card.facts().size());
    }
}
