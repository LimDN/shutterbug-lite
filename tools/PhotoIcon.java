import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Writes the 16x16 inventory sprite for a developed photo, so a photo does not look like any other filled
 * map in the bar. Hand-placed pixels rather than a scaled-down render: the shape has to read at 16 pixels.
 *
 * Run: java tools/PhotoIcon.java <output.png>
 */
public final class PhotoIcon {

    private static final int TRANSPARENT = 0x00000000;
    private static final String[] GRID = {
            "................",
            "................",
            "..############..",
            ".#wwwwwwwwwwww#.",
            ".#wSSSSSSSSSSw#.",
            ".#wSSSSSSSSSSw#.",
            ".#wSSSSoSSSSSw#.",
            ".#wSSSSSSSSSSw#.",
            ".#wGGGGGGGGGGw#.",
            ".#wGGgGGGGgGGw#.",
            ".#wwwwwwwwwwww#.",
            ".#bbbbbbbbbbbb#.",
            ".#bbbbbbbbbbbb#.",
            ".#############..",
            "................",
            "................",
    };

    public static void main(String[] args) throws Exception {
        File target = new File(args.length > 0 ? args[0] : "photo.png");
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                image.setRGB(x, y, colour(GRID[y].charAt(x)));
            }
        }
        target.getParentFile().mkdirs();
        ImageIO.write(image, "png", target);
        System.out.println("wrote " + target.getAbsolutePath());
    }

    private static int colour(char at) {
        return switch (at) {
            case '#' -> 0xFF3A3733;   // the outline that separates the print from the bar behind it
            case 'w' -> 0xFFF1EDE3;   // photo paper
            case 'S' -> 0xFF6E9FD8;   // sky
            case 'o' -> 0xFFF0D24A;   // sun
            case 'G' -> 0xFF5D9E3C;   // ground
            case 'g' -> 0xFF3F7A2A;   // shade in the ground
            case 'b' -> 0xFFD8D2C4;   // the wide bottom band of a polaroid print
            default -> TRANSPARENT;
        };
    }
}
