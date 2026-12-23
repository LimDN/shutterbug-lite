package dev.keri.shutterbug.hd;

import org.bukkit.Art;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Finds a wall for an HD print and hangs it.
 *
 * A painting needs a solid block behind every cell and a passable block in front of every cell, which
 * a 16 x 16 print asks for far more often than a 4 x 4 one, so the rectangle is allowed to slide up and
 * down the wall until it fits.
 */
public final class HdWall {

    /** Where a painting would go. */
    public record Spot(Location anchor, BlockFace face, int bottomY, int width, int height) {
    }

    private HdWall() {
    }

    /**
     * @param reach how far the gaze is followed before giving up
     * @return the first rectangle of this size that fits, or {@code null} when nothing was in reach
     */
    public static Spot find(Player player, int width, int height, int reach) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        RayTraceResult hit = world.rayTraceBlocks(eye, eye.getDirection(), reach, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlock() == null || hit.getHitBlockFace() == null) {
            return null;
        }
        BlockFace face = hit.getHitBlockFace();
        if (face == BlockFace.UP || face == BlockFace.DOWN) {
            return null;
        }
        Block aimed = hit.getHitBlock();
        Vector normal = face.getDirection();
        Vector across = new Vector(-normal.getZ(), 0, normal.getX());
        int centreY = aimed.getY() + (height - 1) / 2;
        // A tall print rarely lines up with the block that was aimed at, so the rectangle is allowed to
        // slide both ways along the wall and up and down the face, nearest offset first.
        for (int step = 0; step <= Math.max(width, height); step++) {
            for (int side : new int[] {step == 0 ? 0 : 1, step == 0 ? 0 : -1}) {
                for (int rise = 0; rise <= height * 2; rise++) {
                    for (int up : new int[] {rise == 0 ? 0 : 1, rise == 0 ? 0 : -1}) {
                        int bottom = centreY - (height - 1) / 2 + up * rise;
                        int shift = side * step;
                        Spot spot = new Spot(new Location(world,
                                aimed.getX() + 0.5 + normal.getX() * 0.5 + across.getX() * shift,
                                bottom + height / 2.0,
                                aimed.getZ() + 0.5 + normal.getZ() * 0.5 + across.getZ() * shift),
                                face, bottom, width, height);
                        if (fits(spot, aimed, across, shift)) {
                            return spot;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** @return whether every cell has wall behind it and air in front of it */
    private static boolean fits(Spot spot, Block aimed, Vector across, int shift) {
        World world = spot.anchor().getWorld();
        int half = spot.width() / 2;
        for (int i = -half; i < spot.width() - half; i++) {
            for (int j = 0; j < spot.height(); j++) {
                int x = aimed.getX() + (int) Math.round(across.getX() * (i + shift));
                int z = aimed.getZ() + (int) Math.round(across.getZ() * (i + shift));
                int y = spot.bottomY() + j;
                Block wall = world.getBlockAt(x, y, z);
                if (!wall.isSolid()) {
                    return false;
                }
                if (!wall.getRelative(spot.face()).isPassable()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Places the painting. The entity is removed again when the client-side fit check rejects the art,
     * so a failed hang leaves nothing behind.
     *
     * @return the hung painting, or {@code null} when it would not fit
     */
    public static Painting hang(Spot spot, Art art) {
        Painting painting = spot.anchor().getWorld().spawn(spot.anchor(), Painting.class);
        if (painting == null) {
            return null;
        }
        painting.setFacingDirection(spot.face(), true);
        if (!painting.setArt(art, false)) {
            painting.remove();
            return null;
        }
        return painting;
    }
}
