package dev.keri.shutterbug.gallery;

import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

/** `/gallery` to walk the wall, `/gallery push` to hang the photo in hand. */
public final class GalleryCommand implements CommandExecutor, TabCompleter {

    private static final String PUSH = "push";

    private final GalleryViews views;

    public GalleryCommand(GalleryViews views) {
        this.views = views;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            views.open(sender);
            return true;
        }
        if (args.length == 1 && args[0].toLowerCase(Locale.ROOT).equals(PUSH)) {
            views.push(sender);
            return true;
        }
        views.usage(sender);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 && PUSH.startsWith(args[0].toLowerCase(Locale.ROOT)) ? List.of(PUSH)
                : List.of();
    }
}
