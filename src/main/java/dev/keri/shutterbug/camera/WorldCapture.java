package dev.keri.shutterbug.camera;

import dev.keri.shutterbug.render.EntityBoxes;
import dev.keri.shutterbug.render.EntityShapes;
import dev.keri.shutterbug.render.SceneShapes;
import dev.keri.shutterbug.render.SceneGrid;
import dev.keri.shutterbug.render.Vec3;
import java.util.Locale;
import io.papermc.paper.entity.CollarColorable;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.ChunkSnapshot;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.material.Colorable;

/** Copies the frustum of a world into a {@link SceneGrid}. Must run on the main thread. */
public final class WorldCapture {

    /** What {@link BlockPalette#entityParts} is told when a creature carries no dye. */
    private static final int NO_DYE = -1;

    private WorldCapture() {
    }

    public record Captured(SceneGrid grid,
                           EntityBoxes boxes,
                           int creatures,
                           Vec3 eye,
                           Vec3 viewDirection,
                           double daylight,
                           boolean storm,
                           long dayTime,
                           int reach,
                           int chunks,
                           long millis) {

        public String describe() {
            return String.format(Locale.ROOT, "%d cells / %d chunks / %d creatures / %d ms", grid.cells(), chunks,
                    creatures, millis);
        }
    }

    public record Limits(int maxChunks, int maxCells) {
    }

    /**
     * Whether creatures belong in the frame.
     *
     * @param enabled {@code false} leaves the picture to the terrain, exactly as before
     * @param limit how many creatures a single shot may spend, nearest-first is not guaranteed
     * @param self the photographer, who is never in the picture: a first-person body fills the frame
     * @param exclude entity type names to leave out, in lower case
     */
    public record Actors(boolean enabled, int limit, java.util.UUID self, java.util.Set<String> exclude) {

        public static final Actors NONE = new Actors(false, 0, null, java.util.Set.of());
    }

    public static Captured capture(World world, Location eye, CameraSpec spec, Limits limits, BlockPalette palette) {
        return capture(world, eye, spec, limits, palette, Actors.NONE);
    }

    public static Captured capture(World world, Location eye, CameraSpec spec, Limits limits, BlockPalette palette,
                                   Actors actors) {
        Vec3 origin = new Vec3(eye.getX(), eye.getY(), eye.getZ());
        Vec3 forward = Vec3.fromYawPitch(eye.getYaw(), eye.getPitch()).normalize();
        long started = System.nanoTime();
        int reach = Math.max(8, spec.reach());

        for (int attempt = 0; attempt < 4; attempt++) {
            int[] box = frustumBox(world, origin, forward, spec.fov(), reach);
            int sizeX = box[3] - box[0] + 1;
            int sizeY = box[4] - box[1] + 1;
            int sizeZ = box[5] - box[2] + 1;
            long cells = (long) sizeX * sizeY * sizeZ;
            int minChunkX = box[0] >> 4;
            int maxChunkX = box[3] >> 4;
            int minChunkZ = box[2] >> 4;
            int maxChunkZ = box[5] >> 4;
            long chunks = (long) (maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1);
            if (cells <= limits.maxCells() && chunks <= limits.maxChunks()) {
                SceneGrid grid = fill(world, box, palette);
                EntityBoxes boxes = actors != null && actors.enabled()
                        ? creatures(world, box, palette, actors)
                        : EntityBoxes.NONE;
                long millis = (System.nanoTime() - started) / 1_000_000L;
                boolean storm = world.hasStorm() || !world.isClearWeather();
                return new Captured(grid, boxes, boxes.size(), origin, forward,
                        daylight(world.getTime(), storm), storm,
                        world.getTime() % 24000L, reach, (int) chunks, millis);
            }
            reach = Math.max(16, (int) (reach * 0.75));
        }
        return null;
    }

    /**
     * The creatures inside the sampled volume, folded into cuboids.
     *
     * Only things with a body and a face are drawn: {@code LivingEntity} covers players, mobs and animals,
     * while dropped items, experience orbs, arrows, boats and minecarts would add speckle that has nothing to
     * do with the scene. The photographer is skipped by identity, and anything the config excludes by name.
     */
    private static EntityBoxes creatures(World world, int[] box, BlockPalette palette, Actors actors) {
        double halfX = (box[3] - box[0]) * 0.5 + 1.0;
        double halfY = (box[4] - box[1]) * 0.5 + 1.0;
        double halfZ = (box[5] - box[2]) * 0.5 + 1.0;
        Location centre = new Location(world, box[0] + halfX - 1.0, box[1] + halfY - 1.0, box[2] + halfZ - 1.0);
        EntityBoxes.Builder builder = new EntityBoxes.Builder();
        int taken = 0;
        for (Entity entity : world.getNearbyEntities(centre, halfX, halfY, halfZ)) {
            if (taken >= actors.limit()) {
                break;
            }
            if (!(entity instanceof LivingEntity) || entity.isDead() || entity.isInvisible()
                    || !entity.isVisibleByDefault()) {
                continue;
            }
            if (entity.getUniqueId().equals(actors.self())) {
                continue;
            }
            String type = entity.getType().name().toLowerCase(Locale.ROOT);
            if (actors.exclude().contains(type)) {
                continue;
            }
            Location at = entity.getLocation();
            if (at.getX() < box[0] - 1.0 || at.getX() > box[3] + 1.0
                    || at.getY() < box[1] - 1.0 || at.getY() > box[4] + 1.0
                    || at.getZ() < box[2] - 1.0 || at.getZ() > box[5] + 1.0) {
                continue;
            }
            EntityShapes.add(builder, body(entity, type, palette), at.getX(), at.getY(), at.getZ(),
                    entity.getWidth(), entity.getHeight());
            taken++;
        }
        return builder.build();
    }

    /** A dyed creature prints in its dye, everything else in the colour its type was given. */
    private static EntityShapes.Parts body(Entity entity, String type, BlockPalette palette) {
        DyeColor dye = dyeOf(entity);
        int forced = dye == null ? NO_DYE : palette.dyeRgb(dye.name());
        return palette.entityParts(type, entity.getUniqueId(), forced);
    }

    /** Sheep wool, shulker panels and wolf collars all carry a dye the client actually renders. */
    private static DyeColor dyeOf(Entity entity) {
        if (entity instanceof Colorable colorable) {
            return colorable.getColor();
        }
        if (entity instanceof CollarColorable collar) {
            return collar.getCollarColor();
        }
        return null;
    }

    /** @return {minX, minY, minZ, maxX, maxY, maxZ} of the frustum, clamped to the build height */
    private static int[] frustumBox(World world, Vec3 eye, Vec3 forward, double fov, double reach) {
        Vec3 right = new Vec3(-forward.z(), 0.0, forward.x()).normalize();
        Vec3 up = right.cross(forward);
        double tan = Math.tan(Math.toRadians(fov) * 0.5);
        double minX = eye.x(), minY = eye.y(), minZ = eye.z();
        double maxX = eye.x(), maxY = eye.y(), maxZ = eye.z();
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                Vec3 corner = forward.add(right.scale(sx * tan)).add(up.scale(sy * tan)).normalize().scale(reach);
                double px = eye.x() + corner.x();
                double py = eye.y() + corner.y();
                double pz = eye.z() + corner.z();
                minX = Math.min(minX, px);
                minY = Math.min(minY, py);
                minZ = Math.min(minZ, pz);
                maxX = Math.max(maxX, px);
                maxY = Math.max(maxY, py);
                maxZ = Math.max(maxZ, pz);
            }
        }
        int floor = world.getMinHeight();
        int ceiling = world.getMaxHeight() - 1;
        return new int[]{(int) Math.floor(minX), (int) Math.max(floor, Math.min(ceiling, Math.floor(minY) - 1)),
                (int) Math.floor(minZ), (int) Math.ceil(maxX), (int) Math.min(ceiling, (int) Math.ceil(maxY) + 1),
                (int) Math.ceil(maxZ)};
    }

    private static SceneGrid fill(World world, int[] box, BlockPalette palette) {
        int minX = box[0];
        int minY = box[1];
        int minZ = box[2];
        int maxX = box[3];
        int maxY = box[4];
        int maxZ = box[5];
        SceneGrid grid = new SceneGrid(minX, minY, minZ, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);

        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                if (!world.isChunkLoaded(chunkX, chunkZ)) {
                    world.loadChunk(chunkX, chunkZ, false);
                }
                ChunkSnapshot snapshot = world.getChunkAt(chunkX, chunkZ).getChunkSnapshot();
                int xFrom = Math.max(minX, chunkX << 4);
                int xTo = Math.min(maxX, (chunkX << 4) + 15);
                int zFrom = Math.max(minZ, chunkZ << 4);
                int zTo = Math.min(maxZ, (chunkZ << 4) + 15);
                for (int x = xFrom; x <= xTo; x++) {
                    int localX = x & 15;
                    for (int z = zFrom; z <= zTo; z++) {
                        int localZ = z & 15;
                        for (int y = minY; y <= maxY; y++) {
                            Material material = snapshot.getBlockType(localX, y, localZ);
                            grid.put(x, y, z,
                                    palette.indexFor(material),
                                    snapshot.getBlockEmittedLight(localX, y, localZ),
                                    snapshot.getBlockSkyLight(localX, y, localZ),
                                    material == Material.AIR ? SceneShapes.FULL
                                            : shapeOf(palette, material,
                                                    snapshot.getBlockData(localX, y, localZ)));
                        }
                    }
                }
            }
        }
        return grid;
    }

    /** 1.0 at noon, 0 deep at night; storms flatten it. */
    public static double daylight(long timeOfDay, boolean storm) {
        double phase = Math.floorMod(timeOfDay, 24000L) / 24000.0;
        double raw = Math.sin(phase * 2.0 * Math.PI);
        double day = Math.max(0.0, Math.min(1.0, raw * 2.2 + 0.35));
        return storm ? day * 0.62 : day;
    }

    /**
     * The shape of one cell: what the material's own state says, unless the colour table declared a geometry
     * the state cannot carry. AIR keeps FULL because the tracer never tests an empty cell.
     */
    private static byte shapeOf(BlockPalette palette, Material material, BlockData state) {
        if (material == Material.AIR) {
            return SceneShapes.FULL;
        }
        byte declared = palette.shapeFor(material);
        return declared != SceneShapes.FULL ? declared : SceneShapes.idFor(state);
    }
}
