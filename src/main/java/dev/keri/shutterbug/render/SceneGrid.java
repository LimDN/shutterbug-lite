package dev.keri.shutterbug.render;

/** Axis-aligned snapshot of the world the camera looks through: palette index plus light per block. */
public final class SceneGrid {

    public final int originX;
    public final int originY;
    public final int originZ;
    public final int sizeX;
    public final int sizeY;
    public final int sizeZ;

    private final short[] blocks;
    private final byte[] light;
    private final byte[] shape;

    public SceneGrid(int originX, int originY, int originZ, int sizeX, int sizeY, int sizeZ) {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.blocks = new short[sizeX * sizeY * sizeZ];
        this.light = new byte[sizeX * sizeY * sizeZ];
        this.shape = new byte[sizeX * sizeY * sizeZ];
    }

    public int cells() {
        return blocks.length;
    }

    private int slot(int localX, int localY, int localZ) {
        return (localY * sizeZ + localZ) * sizeX + localX;
    }

    /** Fills the whole cell, which is what most blocks do. */
    public void put(int worldX, int worldY, int worldZ, short block, int blockLight, int skyLight) {
        put(worldX, worldY, worldZ, block, blockLight, skyLight, SceneShapes.FULL);
    }

    public void put(int worldX, int worldY, int worldZ, short block, int blockLight, int skyLight,
            byte blockShape) {
        int localX = worldX - originX;
        int localY = worldY - originY;
        int localZ = worldZ - originZ;
        if (localX < 0 || localY < 0 || localZ < 0 || localX >= sizeX || localY >= sizeY || localZ >= sizeZ) {
            return;
        }
        int at = slot(localX, localY, localZ);
        blocks[at] = block;
        light[at] = (byte) ((blockLight & 0xF) | ((skyLight & 0xF) << 4));
        shape[at] = blockShape;
    }

    /** @return which part of the cell is filled, {@link SceneShapes#FULL} when nothing said otherwise */
    public byte shapeAt(int worldX, int worldY, int worldZ) {
        int localX = worldX - originX;
        int localY = worldY - originY;
        int localZ = worldZ - originZ;
        if (localX < 0 || localY < 0 || localZ < 0 || localX >= sizeX || localY >= sizeY || localZ >= sizeZ) {
            return SceneShapes.FULL;
        }
        return shape[slot(localX, localY, localZ)];
    }

    /** @return the palette index in that cell, or {@code -1} when the cell was never sampled */
    public short blockAt(int worldX, int worldY, int worldZ) {
        int localX = worldX - originX;
        int localY = worldY - originY;
        int localZ = worldZ - originZ;
        if (localX < 0 || localY < 0 || localZ < 0 || localX >= sizeX || localY >= sizeY || localZ >= sizeZ) {
            return -1;
        }
        return blocks[slot(localX, localY, localZ)];
    }

    public int blockLightAt(int worldX, int worldY, int worldZ) {
        int localX = worldX - originX;
        int localY = worldY - originY;
        int localZ = worldZ - originZ;
        if (localX < 0 || localY < 0 || localZ < 0 || localX >= sizeX || localY >= sizeY || localZ >= sizeZ) {
            return -1;
        }
        return light[slot(localX, localY, localZ)] & 0xF;
    }

    public int skyLightAt(int worldX, int worldY, int worldZ) {
        int localX = worldX - originX;
        int localY = worldY - originY;
        int localZ = worldZ - originZ;
        if (localX < 0 || localY < 0 || localZ < 0 || localX >= sizeX || localY >= sizeY || localZ >= sizeZ) {
            return -1;
        }
        return (light[slot(localX, localY, localZ)] >> 4) & 0xF;
    }
}
