package dev.keri.shutterbug.share;

import dev.keri.shutterbug.lang.Lang;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * What one shared line says, held as plain strings so the wording can be read and asserted without a
 * running server. The item itself lives in {@link ShareBoard}; this is only its public description.
 */
public record ShareCard(String author, Kind kind, String itemId, String translationKey, String displayName,
        int count, List<String> facts, Lang lang) {

    /**
     * What a share looks like in chat. The tag is what a reader sees before the name, so a new kind of
     * shareable item needs no new branch in the message builder.
     */
    public enum Kind {
        ITEM(null),
        PHOTO("share-tag-photo");

        private final String tag;

        Kind(String tag) {
            this.tag = tag;
        }

        /** @return the gold word in front of the name, or {@code null} for a plain item */
        public String tag() {
            return tag;
        }
    }

    public ShareCard {
        facts = List.copyOf(facts);
    }

    /** The item's own name: a custom name if it has one, otherwise the client-side translation. */
    public Component title() {
        if (displayName != null && !displayName.isEmpty()) {
            return Component.text(displayName);
        }
        return Component.translatable(translationKey);
    }

    public static String viewCommand(int shareId) {
        return "/photo view " + shareId;
    }

    /** `<author> shared [name]`, with a gold kind tag ahead of the name for photos. */
    public Component line(int shareId) {
        Component name = Component.text("[", NamedTextColor.DARK_GRAY)
                .append(title().color(NamedTextColor.WHITE))
                .append(Component.text("]", NamedTextColor.DARK_GRAY));
        Component target = kind.tag() == null
                ? name
                : Component.text(lang.t(kind.tag()), NamedTextColor.GOLD)
                        .append(Component.text(" ")).append(name);
        return Component.text(author, NamedTextColor.WHITE)
                .append(Component.text(lang.t("share-verb"), NamedTextColor.GRAY))
                .append(target.clickEvent(ClickEvent.runCommand(viewCommand(shareId)))
                        .hoverEvent(HoverEvent.showText(tooltip())));
    }

    /** The metadata a reader sees on hover: what the item is plus whatever the plugin knows about it. */
    public Component tooltip() {
        List<Component> lines = new ArrayList<>();
        lines.add(title().color(NamedTextColor.GOLD));
        lines.add(Component.text(itemId + (count == 1 ? "" : " x" + count), NamedTextColor.DARK_GRAY));
        for (String fact : facts) {
            lines.add(Component.text(fact, NamedTextColor.GRAY));
        }
        lines.add(Component.text(lang.t("share-click"), NamedTextColor.YELLOW));
        return Component.join(JoinConfiguration.separator(Component.newline()), lines);
    }
}
