package dev.keri.shutterbug.camera;

import dev.keri.shutterbug.render.PaletteTable;
import dev.keri.shutterbug.render.SceneShapes;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Block colour table for the camera, three layers with first hit winning: {@code palette.yml}
 * overrides, the built-in table, then keyword heuristics. Only {@code Material.name()} is read,
 * so the whole layer is usable without a running server.
 */
public final class BlockPalette {

    public record Entry(int rgb, int sideRgb, byte kind, byte emit, byte shape) {

        /** An entry that says nothing about geometry, so the block state decides. */
        public Entry(int rgb, int sideRgb, byte kind, byte emit) {
            this(rgb, sideRgb, kind, emit, SceneShapes.FULL);
        }
    }

    /**
     * Geometry a material has but its block state does not carry. A flower is cross-shaped in every state,
     * so it belongs to the colour table; a stair turns with its facing, so it stays in {@code SceneShapes}.
     */
    private static final Map<String, Byte> SHAPES = Map.of(
            "cross", SceneShapes.CROSS,
            "post", SceneShapes.POST,
            "pane", SceneShapes.PANEL,
            "thin", SceneShapes.height(1 / 16.0));

    private static final Entry PASS_ENTRY = new Entry(0, 0, PaletteTable.PASS, (byte) 0);
    private static final Entry FALLBACK = new Entry(0x8A8A8A, 0x8A8A8A, PaletteTable.OPAQUE, (byte) 0);

    /**
     * Creature colours, same three-layer shape as the blocks: {@code palette.yml} overrides, this table,
     * then {@link #ENTITY_DEFAULT}. A server cannot read a client model, so the entry only decides what a
     * mob is tinted with once {@link dev.keri.shutterbug.render.EntityShapes} has given it a shape.
     */
    private static final String[] ENTITY_BUILTIN = {
            "player 4E7A9B", "zombie 46705A", "husk 8A7250", "drowned 3E6B6B",
            "skeleton C4C2BC", "stray 8FA9B8", "wither_skeleton 3C3C42", "bogged 6A7A5A",
            "creeper 55913F", "spider 4A3230", "cave_spider 37504A", "enderman 1E1E2A",
            "silverfish 6A6A7A", "endermite 3A2A3A", "witch 5A4A78", "vindicator 8A4A4A",
            "evoker 6A5A8A", "pillager 5A6A5A", "ravager 7A6A5A", "illusioner 4A5A7A",
            "piglin E0A060", "piglin_brute 8A4A3A", "zombified_piglin 55735E",
            "hoglin 9A5A6A", "zoglin 5E7A5A",
            "cow 4A3020", "mooshroom C24A42", "pig E39C9C", "sheep E8E4DC", "chicken EFEFE0",
            "goat C0B49A", "horse 8A6A4A", "donkey 7A7272", "mule 6A6A72",
            "llama C8A878", "trader_llama 9A6A5A", "wolf A8A8A8", "fox D8782A", "cat 3A3A3A",
            "ocelot D8A85A", "panda EFEFEF", "polar_bear E8E8E0", "bee F0C24A",
            "turtle 4E8A46", "dolphin 6AA0C0", "cod 3A6A8A", "salmon 8A5A4A",
            "pufferfish D8A85A", "tropical_fish D87A9A", "squid 3A4A6A", "glow_squid 2A6A8A",
            "axolotl E88FB0", "frog 5E9E4A", "tadpole 4A5A3A", "allay 8FE8E0",
            "bat 5A4436", "parrot 3AC85A", "sniffer 8A6A4A", "camel A8885A", "armadillo 8A6A52",
            "breeze 6A8AA8", "villager 8A6A42", "wandering_trader 4A6A8A",
            "iron_golem B9BDC1", "snowman EFEFEF", "magma_cube 8A3A2A", "slime 63A65A",
            "shulker 8A6A8A", "blaze F0C24A", "ghast EFEFEF", "happy_ghast E8C8A8",
            "phantom 2A2A3A", "warden 123A3E"
    };

    /** What an unlisted creature prints as: a warm mid brown that reads as something alive. */
    private static final Entry ENTITY_DEFAULT = new Entry(0xB9906B, 0xB9906B, PaletteTable.OPAQUE, (byte) 0);

    /** Vanilla dye colours, so palette.yml can say "lime" instead of "#5E7E10". */
    private static final Map<String, String> NAMED = Map.ofEntries(
            Map.entry("white", "FFFFFF"), Map.entry("orange", "F9801D"), Map.entry("magenta", "C354CD"),
            Map.entry("light_blue", "368CDC"), Map.entry("yellow", "FED83D"), Map.entry("lime", "65A834"),
            Map.entry("pink", "F38EAA"), Map.entry("gray", "36393D"), Map.entry("light_gray", "A7A7A7"),
            Map.entry("cyan", "0E6363"), Map.entry("purple", "8932B8"), Map.entry("blue", "3C44AA"),
            Map.entry("brown", "835432"), Map.entry("green", "5E7E10"), Map.entry("red", "D32123"),
            Map.entry("black", "1E1B1B"));

    /** Same sixteen, indexed the way {@code dye:<n>} spells them out. */
    private static final String[] DYE_ORDER = {
            "FFFFFF", "F9801D", "C354CD", "368CDC", "FED83D", "65A834", "F38EAA", "36393D",
            "A7A7A7", "0E6363", "8932B8", "3C44AA", "835432", "5E7E10", "D32123", "1E1B1B"};

    /** "name topHex [sideHex] [tint|pass] [e0..e15]" */
    private static final String[] BUILTIN = {
            "stone 7F7F7F", "cobblestone 757575", "mossy_cobblestone 63795C", "stone_bricks 7B7B7B",
            "mossy_stone_bricks 66795C", "andesite 878C89", "polished_andesite 898E8B", "diorite BEBAB7",
            "granite 9A6A58", "smooth_stone 9C9C9C", "gravel 837C79", "flint 4F4A48",
            "deepslate 35353B", "cobbled_deepslate 3C3C42", "deepslate_bricks 3A3A40",
            "deepslate_tiles 33333A", "polished_deepslate 3D3D44", "tuff 6D736A", "calcite D8DAD5",
            "dripstone_block 8A6D5B", "pointed_dripstone 9A7C69", "obsidian 1B1023",
            "crying_obsidian 2A1630 e15", "basalt 4F5259", "smooth_basalt 4A4D54", "blackstone 2E2C33",
            "gilded_blackstone 4A3320", "netherrack 703638", "nether_bricks 25151A",
            "red_nether_bricks 5C1F22", "soul_sand 4E371F", "soul_soil 49361D", "glowstone F3D07A e15",
            "nether_quartz_ore 8C7A72", "nether_gold_ore 9E8655", "nether_wart_block 7C1F2A",
            "warped_wart_block 1E6A64", "magma_block 8A4A1E e5", "end_stone DDE0A1",
            "end_stone_bricks D3D69A", "purpur_block B197B1", "end_portal_frame 1E1F2B",
            "sand DBD3A1", "red_sand B67141", "sandstone DAD2A0", "red_sandstone BB7648",
            "clay A4ACB4", "terracotta 985E44", "packed_mud 8A6D50", "mud_bricks 8A6A52", "mud 3C3A3E",
            "dirt 6B5031", "coarse_dirt 6E5135", "rooted_dirt 775A3E", "farmland 5B4126 4E3924",
            "grass_block 5D9E3C 6B5031", "mycelium 55483A 4C4034", "podzol 6E5B36 5C4626",
            "dirt_path A08256 8A6D46", "snow_block EAF0F2", "powder_snow F5FAFB",
            "ice 7DABF5 tint", "packed_ice AECEF8 tint", "blue_ice 74A8F0 tint",
            "water 3F76E4 tint", "lava D96A0C e15",
            "glass BBD4E4 tint", "tinted_glass 2E2E3E tint",
            "oak_leaves 4C8A2A", "spruce_leaves 3B6B44", "birch_leaves 5E9B3A",
            "jungle_leaves 4B8E22", "acacia_leaves 6A9E34", "dark_oak_leaves 2A5B1E",
            "mangrove_leaves 3D6B34", "cherry_leaves DEB0C8", "azalea_leaves 5B8E3C",
            "flowering_azalea_leaves A97FA0", "crimson_leaves 6A2D55", "warped_leaves 2A7A70",
            "oak_log 6E5530 9B7C4E", "oak_planks 9C7F4E", "spruce_planks 6D5233",
            "birch_planks C7B286", "jungle_planks 926D41", "acacia_planks B06E51",
            "dark_oak_planks 4A2F1B", "mangrove_planks 7A4F35", "cherry_planks E0B5B7",
            "bamboo_planks C2AF6F", "bamboo_block B49A5E", "crimson_planks 6A334F",
            "warped_planks 2A7169", "bookshelf 6F5533", "chiseled_bookshelf 7A5F39",
            "crafting_table 9C7F4E 6E5530", "furnace 6A6A6A", "blast_furnace 5C5C60",
            "smoker 6B5F52", "chest 8A6A3A", "barrel 7A5F3A", "ladder 8A6C3F", "scaffolding B08B4F",
            "brick_blocks 9C5E4E", "iron_block D8D8D8", "gold_block F7D93B",
            "copper_block C37B57", "exposed_copper B4795E", "weathered_copper 7FA384",
            "oxidized_copper 62987E", "diamond_block 6EE4DC", "emerald_block 2CD680",
            "lapis_block 1B4EA8", "redstone_block A32020", "quartz_block E7E2DA",
            "quartz_bricks E4DED4", "smooth_quartz DCDCD4", "netherite_block 443A3B",
            "raw_iron_block 9A8C7E", "raw_copper_block A5724F", "raw_gold_block C7A24A",
            "anvil 4C4C56", "cauldron 3A3A40", "hopper 5A5A60", "bell C9A22E",
            "lantern E4A94C e15", "soul_lantern 63C9B4 e10", "torch F2C14E e14",
            "soul_torch 66C7B6 e10", "redstone_torch E44444 e7",
            "end_rod E8E8E8 e14", "sea_lantern B9E8E8 e15", "shroomlight F0A15E e15",
            "campfire D07A2A e13", "soul_campfire 5FAFA0 e10", "candle D8C069 e3",
            "jack_o_lantern D88A28 e15", "beacon B8E8F0 e15", "conduit 8AC8D8 e15",
            "redstone_lamp C85A4A e15", "lit_redstone_lamp F0C24A e15", "copper_bulb D89A6A e15",
            "ochre_froglight EFD45E e15", "verdant_froglight 8FE8A6 e15", "pearlescent_froglight E88FB0 e15",
            "glow_lichen 5EC8A8 e5", "sculk 0F1C22", "sculk_sensor 1A3A3C e3", "sculk_catalyst 14303A e5",
            "amethyst_block 8B5FC0", "budding_amethyst 7A54B0", "amethyst_cluster A984D8 tint",
            "large_amethyst_bud 9A76CC tint", "slime_block 63A65A tint", "honey_block EFAE22 tint",
            "prismarine 5CA891", "prismarine_bricks 5FA88C", "dark_prismarine 36524A",
            "sea_pickle 4E8A46 e5", "moss_block 5A8C3A", "moss_carpet 5F9440",
            "pale_moss_block 8C9A8E", "pale_oak_log C4C8CB 9A9EA1", "pale_oak_planks C4C8CB",
            "pale_hanging_moss 9AA79A", "pitcher_plant 3F6E8A", "crafter 6A5F52",
            "trial_spawner 3A4A5C e8", "vault 4A3C2A e6", "heavy_core 1A1A20 e15",
            "cobweb D8D8D8 tint", "short_grass 5D9E3C cross", "fern 4E8A3A cross",
            "large_fern 4E8A3A cross", "dead_bush 8A6A32 cross", "seagrass 3F7A5A cross",
            "kelp_plant 3F7A4A cross", "tall_grass 5D9E3C cross",
            "sunflower D8B23A cross", "lilac B878C8 cross", "rose_bush 9E2A2A cross",
            "peony D8A0C0 cross", "poppy C63B2A cross", "dandelion F0D24A cross",
            "blue_orchid 4AD8E8 cross", "allium B06AD8 cross",
            "azure_bluet E8E8E8 cross", "red_tulip BE2A2A cross", "orange_tulip E8782A cross",
            "white_tulip E8E8E8 cross", "pink_tulip D878A8 cross", "oxeye_daisy E8E8D0 cross",
            "cornflower 5A7AD8 cross",
            "lily_of_the_valley E0E0E0 cross", "torchflower E85A3A cross",
            "pink_petals E49BA8 cross", "sapling 3F7A2A cross", "cactus 4E8A46", "sugar_cane 7AB85A",
            "brown_mushroom 8A6A4A cross", "red_mushroom C25A4A cross", "crimson_fungus 7A2A4A cross",
            "warped_fungus 2A7A70 cross", "crimson_roots 6A2D55 cross", "warped_roots 2A7A70 cross",
            "nether_sprouts 3A7A6A cross", "twisting_vines 3A8A70", "weeping_vines 6A2D55",
            "big_dripleaf 3F8A4A", "small_dripleaf 4E9E5A cross", "hanging_roots 6E5530",
            "spore_blossom A86AB0 cross e2", "wildflowers D8A24A cross", "bush 5A7A3A cross",
            "open_eyeblossom E8C24A cross", "closed_eyeblossom 6A7A8A cross",
            "tnt C23A2A", "redstone_wire A03030", "rail 8A6C3F",
            "gold_ore B0A063", "iron_ore 8F8679", "coal_ore 6E6E6E", "diamond_ore 74B3AE",
            "emerald_ore 5CA382", "lapis_ore 6F82A6", "copper_ore 9A7C67", "redstone_ore 8B4B4B",
            "deepslate_gold_ore 6A6470", "deepslate_iron_ore 6C6A72", "deepslate_coal_ore 4A4A50",
            "deepslate_diamond_ore 5F8A92", "deepslate_emerald_ore 4E7A6A",
            "deepslate_lapis_ore 56608C", "deepslate_copper_ore 6E6258", "deepslate_redstone_ore 6A3A3E"
    };

    private static final String[] DYES = {
            "white EFEFEF", "orange F06E18", "magenta B769BE", "light_blue 6888FA",
            "yellow F8CE3B", "lime 70B919", "pink D6658F", "gray 353535",
            "light_gray 7A7A79", "cyan 148B8A", "purple 792AAC", "blue 2749C6",
            "brown 4A2613", "green 5D7C24", "red A12725", "black 1E1B1D"
    };

    /** Last-resort colour families, matched by substring. */
    private static final String[] KEYWORDS = {
            "leaves 4C8A2A", "log 7A5F39", "planks 9C7F4E", "wood 8A6C3F", "bamboo B49A5E",
            "spruce 6D5233", "birch C7B286", "jungle 926D41", "acacia B06E51", "mangrove 7A4F35",
            "cherry DEB0C8", "crimson 6A334F", "warped 2A7169", "pale C4C8CB",
            "grass 5D9E3C cross", "fern 4E8A3A cross", "vine 3F8A5A", "moss 5A8C3A", "sapling 3F7A2A cross",
            "wheat D8C25A cross", "carrot D8842A cross", "potato C8A85A cross", "beetroot 8A2A5A cross",
            "melon 4E8A46",
            "pumpkin D88A2A", "cactus 4E8A46", "flower C86A8A cross", "lily 4AD8A0", "mushroom 8A6A4A cross",
            "fungus 6A3A5A", "roots 5A4A3A", "coral C86A8A", "anemone D87A9A",
            "cobble 757575", "bricks 8A7A72", "deepslate 35353B", "granite 9A6A58",
            "diorite BEBAB7", "tuff 6D736A", "calcite D8DAD5", "obsidian 1B1023", "basalt 4F5259",
            "netherrack 703638", "sand DBD3A1", "gravel 837C79", "soil 5C4626", "dirt 6B5031",
            "clay A4ACB4", "terracotta 985E44", "mud 3C3A3E", "snow EAF0F2", "ice 9CC4E8 tint",
            "glass C8DCE8 tint", "crystal 8B5FC0 tint", "amethyst 8B5FC0", "quartz E7E2DA",
            "prismarine 5CA891", "purpur B197B1", "wool D8D8D8", "carpet D0D0D0",
            "concrete D2D2D2", "shulker D0D0D0", "bed D0D0D0", "ore 8A8A8A", "iron D8D8D8",
            "gold F7D93B", "copper C37B57", "netherite 443A3B", "diamond 6EE4DC", "emerald 2CD680",
            "lapis 1B4EA8", "redstone A32020", "coal 4A4A4A", "glowstone F3D07A", "lantern E4A94C",
            "torch F2C14E", "lamp C8A85A", "candle D8C069", "bulb D89A6A", "scaffolding B08B4F",
            "ladder 8A6C3F", "fence 8A6C3F", "gate 8A6C3F", "door 7A5F39", "trapdoor 7A5F39",
            "sign C2A46A", "banner 7A5A6A", "spawner 2A2A3A", "chest 8A6A3A", "barrel 7A5F3A",
            "furnace 6A6A6A", "anvil 4C4C56", "cauldron 3A3A40", "hopper 5A5A60", "web D8D8D8 tint",
            "slime 63A65A tint", "honey EFAE22 tint", "sculk 0F1C22", "stone 7F7F7F"
    };

    private final PaletteTable table = PaletteTable.empty();
    private final Map<String, Entry> overrides = new LinkedHashMap<>();
    private final Map<String, Entry> entityOverrides = new LinkedHashMap<>();
    private final Map<String, Entry> entityBuiltin = new HashMap<>();
    private final Map<String, int[]> entityParts = new HashMap<>();
    private final Map<String, dev.keri.shutterbug.render.EntityShapes.Parts> partCache = new HashMap<>();
    private final Map<String, Short> entityCache = new HashMap<>();
    private dev.keri.shutterbug.camera.Skins skins;
    private Entry entityDefault = ENTITY_DEFAULT;
    private final short[] cache = new short[Material.values().length + 1];
    private final short[] shapes = new short[Material.values().length + 1];
    private final Set<Material> unresolved = new LinkedHashSet<>();
    private final Map<String, Entry> builtin = new HashMap<>();
    private final Map<String, Integer> dyes = new LinkedHashMap<>();

    private BlockPalette() {
        for (String line : BUILTIN) {
            String name = line.substring(0, line.indexOf(' '));
            Entry entry = parse(line);
            if (entry != null) {
                builtin.put(name, entry);
            }
        }
        for (String line : DYES) {
            String name = line.substring(0, line.indexOf(' '));
            Entry entry = parse(line);
            if (entry != null) {
                dyes.put(name, entry.rgb());
            }
        }
        for (String line : ENTITY_BUILTIN) {
            String name = line.substring(0, line.indexOf(' '));
            Entry entry = parse(line);
            if (entry != null) {
                entityBuiltin.put(name, entry);
            }
        }
    }

    public static BlockPalette load(ConfigurationSection overrides) {
        return load(overrides, null);
    }

    /** @param entities the {@code entities:} section of palette.yml, read with the same syntax as blocks */
    public static BlockPalette load(ConfigurationSection overrides, ConfigurationSection entities) {
        BlockPalette palette = new BlockPalette();
        if (overrides != null) {
            for (String key : overrides.getKeys(false)) {
                Entry entry = readOverride(overrides, key);
                if (entry != null) {
                    palette.overrides.put(key.toLowerCase(Locale.ROOT), entry);
                }
            }
        }
        if (entities != null) {
            for (String key : entities.getKeys(false)) {
                Entry entry = readOverride(entities, key);
                if (entry == null) {
                    continue;
                }
                if (key.equalsIgnoreCase("default")) {
                    palette.entityDefault = entry;
                } else {
                    palette.entityOverrides.put(key.toLowerCase(Locale.ROOT), entry);
                    if (entities.get(key) instanceof ConfigurationSection body) {
                        int[] parts = {colour(body.getString("head", "")), colour(body.getString("body", "")),
                                colour(body.getString("legs", ""))};
                        if (parts[0] >= 0 || parts[1] >= 0 || parts[2] >= 0) {
                            palette.entityParts.put(key.toLowerCase(Locale.ROOT), parts);
                        }
                    }
                }
            }
        }
        return palette;
    }

    /**
     * @param typeName an {@code EntityType} name, lowercased, or a material-style alias from palette.yml
     * @return the {@link PaletteTable} entry a creature of that kind is drawn with
     */
    public short entityIndex(String typeName) {
        String name = typeName == null ? "" : typeName.toLowerCase(Locale.ROOT);
        Short known = entityCache.get(name);
        if (known != null) {
            return known.shortValue();
        }
        Entry entry = entityOverrides.get(name);
        if (entry == null) {
            entry = entityBuiltin.get(name);
        }
        if (entry == null) {
            entry = entityDefault;
        }
        short index = creature(entry);
        entityCache.put(name, index);
        return index;
    }

    /** A dye-tinted creature (a shorn sheep, a collared wolf, a shulker) prints in its own colour. */
    public short dyeIndex(String dyeName) {
        return creature(dyeRgb(dyeName));
    }

    /** @return the raw colour of a dye name, falling back to the colour unlisted creatures get */
    public int dyeRgb(String dyeName) {
        int rgb = colour(dyeName == null ? "white" : dyeName);
        return rgb < 0 ? entityDefault.rgb() : rgb;
    }

    /** Creatures keep the declared colour on their lit faces and lose a little on the sides. */
    private short creature(Entry entry) {
        int top = entry.rgb();
        int side = entry.sideRgb() == top ? shade(top, 0.92) : entry.sideRgb();
        return table.register(top, side, PaletteTable.OPAQUE, (byte) 0);
    }

    /** @param cache the recorded skins, or {@code null} while none has been read */
    public void skins(Skins cache) {
        this.skins = cache;
    }

    /**
     * The three colours a creature is drawn with, so a figure has a head, a coat and trousers rather than one
     * flat silhouette. A player whose skin was read prints in their own outfit; anything else uses the parts
     * declared in {@code palette.yml}, or the type colour shaded per block when nothing was declared.
     *
     * @param who the creature's id, which is what the skin cache is keyed by
     * @param forced the colour a dyeable creature prints in, or {@code -1} for the colour this type was given
     */
    public dev.keri.shutterbug.render.EntityShapes.Parts entityParts(String type, java.util.UUID who, int forced) {
        String name = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if ("player".equals(name) && skins != null) {
            SkinColors.Tint skin = skins.of(who);
            if (skin != null) {
                return new dev.keri.shutterbug.render.EntityShapes.Parts(creature(skin.head()),
                        creature(skin.body()), creature(skin.legs()));
            }
        }
        int base = forced >= 0 ? forced : entityLookup(name).rgb();
        String key = name + '#' + Integer.toHexString(base);
        dev.keri.shutterbug.render.EntityShapes.Parts known = partCache.get(key);
        if (known != null) {
            return known;
        }
        int[] declared = entityParts.get(name);
        int head = declared == null || declared[0] < 0 ? base : declared[0];
        int torso = declared == null || declared[1] < 0 ? shade(base, 0.94) : declared[1];
        int legs = declared == null || declared[2] < 0 ? shade(base, 0.82) : declared[2];
        dev.keri.shutterbug.render.EntityShapes.Parts parts = new dev.keri.shutterbug.render.EntityShapes.Parts(
                creature(head), creature(torso), creature(legs));
        partCache.put(key, parts);
        return parts;
    }

    private short creature(int rgb) {
        return creature(new Entry(rgb, rgb, PaletteTable.OPAQUE, (byte) 0));
    }

    public Entry entityLookup(String typeName) {
        String name = typeName == null ? "" : typeName.toLowerCase(Locale.ROOT);
        Entry entry = entityOverrides.get(name);
        return entry != null ? entry : entityBuiltin.getOrDefault(name, entityDefault);
    }

    private static Entry readOverride(ConfigurationSection section, String key) {
        Object raw = section.get(key);
        if (raw instanceof String text) {
            return parse(key + " " + text);
        }
        if (raw instanceof ConfigurationSection part) {
            StringBuilder line = new StringBuilder(key);
            String colour = part.getString("color", part.getString("rgb"));
            if (colour != null) {
                line.append(' ').append(colour);
            }
            String side = part.getString("side", part.getString("side_color"));
            if (side != null && colour != null) {
                line.append(' ').append(side);
            }
            String kind = part.getString("kind");
            if ("tint".equalsIgnoreCase(kind) || "pass".equalsIgnoreCase(kind)) {
                line.append(' ').append(kind.toLowerCase(Locale.ROOT));
            }
            int emit = part.getInt("emit", 0);
            if (emit > 0) {
                line.append(" e").append(Math.min(15, emit));
            }
            String shape = part.getString("shape");
            if (shape != null) {
                line.append(' ').append(shape.toLowerCase(Locale.ROOT));
            }
            return parse(line.toString());
        }
        return null;
    }

    private static Entry parse(String line) {
        String[] parts = line.trim().split("\\s+");
        if (parts.length < 2) {
            return null;
        }
        int rgb = colour(parts[1]);
        if (rgb < 0) {
            return null;
        }
        int side = rgb;
        int flagsFrom = 2;
        if (parts.length > 2 && colour(parts[2]) >= 0) {
            side = colour(parts[2]);
            flagsFrom = 3;
        }
        byte kind = PaletteTable.OPAQUE;
        byte emit = 0;
        byte shape = SceneShapes.FULL;
        for (int i = flagsFrom; i < parts.length; i++) {
            String flag = parts[i].toLowerCase(Locale.ROOT);
            if (flag.equals("tint")) {
                kind = PaletteTable.TINT;
            } else if (flag.equals("pass")) {
                kind = PaletteTable.PASS;
            } else if (SHAPES.containsKey(flag)) {
                shape = SHAPES.get(flag);
            } else if (flag.matches("e\\d{1,2}")) {
                emit = (byte) Math.min(15, Integer.parseInt(flag.substring(1)));
            }
        }
        return new Entry(rgb, side, kind, emit, shape);
    }

    private static int colour(String text) {
        String key = text.toLowerCase(Locale.ROOT).replace(" ", "_");
        if (key.startsWith("dye:")) {
            String digits = key.substring(4);
            if (!digits.matches("\\d{1,2}")) {
                return -1;
            }
            int index = Integer.parseInt(digits);
            return index < DYE_ORDER.length ? Integer.parseInt(DYE_ORDER[index], 16) : -1;
        }
        String named = NAMED.get(key);
        if (named != null) {
            return Integer.parseInt(named, 16);
        }
        String hex = text.startsWith("#") ? text.substring(1) : text;
        if (!hex.matches("(?i)[0-9a-f]{6}")) {
            return -1;
        }
        return (int) (Long.parseLong(hex, 16) & 0xFFFFFFL);
    }

    /** Registers the material if needed and returns the value stored in a {@code SceneGrid} cell. */
    public short indexFor(Material material) {
        int at = material.ordinal() + 1;
        if (at < cache.length && cache[at] != 0) {
            return (short) (cache[at] - 1);
        }
        Entry entry = resolve(material);
        if (entry == null) {
            if (!material.name().startsWith("LEGACY_")) {
                unresolved.add(material);
            }
            entry = FALLBACK;
        }
        short index = table.register(entry.rgb(), entry.sideRgb(), entry.kind(), entry.emit());
        if (at < cache.length) {
            cache[at] = (short) (index + 1);
        }
        return index;
    }

    public Entry lookup(Material material) {
        return resolve(material);
    }

    /**
     * The geometry the colour table declares for a material, which covers the shapes a block state cannot
     * show: a poppy is cross-shaped whatever its age, and no state says so.
     *
     * @return {@link SceneShapes#FULL} when nothing is declared, meaning the block state decides
     */
    public byte shapeFor(Material material) {
        int at = material.ordinal() + 1;
        if (at >= shapes.length) {
            return SceneShapes.FULL;
        }
        if (shapes[at] != 0) {
            return (byte) (shapes[at] - 1);
        }
        Entry entry = resolve(material);
        byte shape = entry == null ? SceneShapes.FULL : entry.shape();
        shapes[at] = (byte) (shape + 1);
        return shape;
    }

    public int colourOf(Material material) {
        Entry entry = resolve(material);
        return entry == null ? FALLBACK.rgb() : entry.rgb();
    }

    public PaletteTable table() {
        return table;
    }

    public Set<Material> unresolved() {
        return Collections.unmodifiableSet(unresolved);
    }

    private Entry resolve(Material material) {
        String name = material.name().toLowerCase(Locale.ROOT);
        Entry override = overrides.get(name);
        if (override != null) {
            return override;
        }
        if (isTransparent(name)) {
            return PASS_ENTRY;
        }
        Entry base = builtin.get(name);
        if (base == null) {
            base = dyeTinted(name);
        }
        if (base == null) {
            base = keyword(name);
        }
        if (base == null) {
            return null;
        }
        int emission = emission(name);
        if (emission > base.emit()) {
            return new Entry(base.rgb(), base.sideRgb(), base.kind(), (byte) emission, base.shape());
        }
        return base;
    }

    private static boolean isTransparent(String name) {
        return name.equals("air") || name.equals("cave_air") || name.equals("void_air")
                || name.equals("structure_void") || name.equals("light") || name.equals("fire")
                || name.equals("moving_piston");
    }

    private Entry dyeTinted(String name) {
        for (Map.Entry<String, Integer> dye : dyes.entrySet()) {
            String prefix = dye.getKey() + "_";
            if (!name.startsWith(prefix)) {
                continue;
            }
            int rgb = dye.getValue();
            if (name.contains("glass") || name.contains("pane")) {
                return new Entry(rgb, rgb, PaletteTable.TINT, (byte) 0);
            }
            byte kind = PaletteTable.OPAQUE;
            return new Entry(shade(rgb, name.contains("powder") ? 0.92 : 1.0), rgb, kind, (byte) 0);
        }
        return null;
    }

    private Entry keyword(String name) {
        for (String line : KEYWORDS) {
            if (name.contains(line.substring(0, line.indexOf(' ')))) {
                Entry entry = parse(line);
                if (entry != null) {
                    return entry;
                }
            }
        }
        return null;
    }

    private static int emission(String name) {
        if (name.contains("glowstone") || name.contains("froglight") || name.contains("sea_lantern")
                || name.contains("shroomlight") || name.contains("beacon") || name.contains("copper_bulb")
                || name.contains("end_rod") || name.contains("jack_o_lantern") || name.contains("lit_")) {
            return 15;
        }
        if (name.contains("lantern") || name.contains("campfire")) {
            return name.contains("soul_") ? 10 : 13;
        }
        if (name.contains("torch")) {
            return name.contains("soul") ? 10 : (name.contains("redstone") ? 7 : 14);
        }
        if (name.contains("candle")) {
            return 3;
        }
        return 0;
    }

    private static int shade(int rgb, double factor) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * factor);
        int g = (int) Math.min(255, ((rgb >> 8) & 0xFF) * factor);
        int b = (int) Math.min(255, (rgb & 0xFF) * factor);
        return r << 16 | g << 8 | b;
    }
}
