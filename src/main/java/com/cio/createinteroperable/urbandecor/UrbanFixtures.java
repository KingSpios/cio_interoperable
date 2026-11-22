package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.letsdo.AlpineFixture;
import com.cio.createinteroperable.letsdo.PipeFluidBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Dependency-free helpers for CIO's Urban Decor water fixtures (sink, faucet,
 * shower). CIO never compiles against Urban Decor: its blocks are recognised by
 * class name and read by property name, like the Let's Do sinks
 * ({@link com.cio.createinteroperable.letsdo.SinkStates}).
 */
public final class UrbanFixtures {
    private static final String PACKAGE = "net.yirmiri.urban_decor.common.block.appliances.";
    private static final String LANTERN_CLASS = "net.yirmiri.urban_decor.common.block.StainlessSteelLanternBlock";
    private static final String FLOOR_LAMP_CLASS = PACKAGE + "FloorLampBlock";
    /** Urban Decor's toolbox items, which its blocks use to change variants. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> TOOLBOXES = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, ResourceLocation.fromNamespaceAndPath("urban_decor", "toolboxes"));
    private static final ResourceLocation FAUCET_TURN = ResourceLocation.parse("urban_decor:block.faucet.turn");

    private static Set<Block> fixtureBlocks;
    private static Set<Block> toiletBlocks;
    private static Set<Block> bathtubBlocks;
    private static Set<Block> washerBlocks;
    private static Set<Block> radiatorBlocks;
    private static Set<Block> dryerBlocks;
    private static Set<Block> fanBlocks;
    private static Set<Block> ovenBlocks;
    private static Set<Block> dishwasherBlocks;
    private static Set<Block> stoveBlocks;
    private static Set<Block> lanternBlocks;
    private static Set<Block> floorLampBlocks;

    private UrbanFixtures() {
    }

    /** What a fixture is; decides which faces take a pipe and how much it drinks. */
    public enum Kind {
        SINK, FAUCET, SHOWER, TOILET, BATHTUB, WASHER, DRYER, DISHWASHER, RADIATOR, FAN, OVEN, MICROWAVE, STOVE, FRIDGE, FREEZER;

        /** Mb drawn per second while the tap runs. */
        public int mbPerSecond() {
            return this == SHOWER ? CIOConfig.UD_SHOWER_MB_PER_SECOND.get() : CIOConfig.UD_TAP_MB_PER_SECOND.get();
        }

        /** Faucets and showers also drink from a tank they touch; a sink only from its pipes. */
        public boolean drinksFromTanks() {
            return this != SINK;
        }
    }

    @Nullable
    public static Kind kindOf(Block block) {
        String name = block.getClass().getName();
        if (!name.startsWith(PACKAGE)) {
            return null;
        }
        return switch (name.substring(PACKAGE.length())) {
            case "SinkBlock" -> Kind.SINK;
            case "FaucetBlock" -> Kind.FAUCET;
            case "ShowerBlock" -> Kind.SHOWER;
            case "ToiletBlock" -> Kind.TOILET;
            case "BathtubBlock" -> Kind.BATHTUB;
            case "WashingMachineBlock" -> Kind.WASHER;
            case "RadiatorBlock" -> Kind.RADIATOR;
            case "DryerBlock" -> Kind.DRYER;
            case "DeskFanBlock" -> Kind.FAN;
            case "OvenBlock" -> Kind.OVEN;
            case "DishwasherBlock" -> Kind.DISHWASHER;
            case "MicrowaveBlock", "MicrowaveWallBlock" -> Kind.MICROWAVE;
            case "StoveBlock" -> Kind.STOVE;
            case "FridgeBlock" -> Kind.FRIDGE;
            case "FreezerBlock" -> Kind.FREEZER;
            default -> null;
        };
    }

    @Nullable
    public static Kind kindOf(BlockState state) {
        return kindOf(state.getBlock());
    }

    /** Every registered Urban Decor sink / faucet / shower block, scanned once. */
    public static Set<Block> fixtureBlocks() {
        Set<Block> cached = fixtureBlocks;
        return cached != null ? cached : (fixtureBlocks = scan(Kind.SINK, Kind.FAUCET, Kind.SHOWER));
    }

    /** Every registered Urban Decor toilet block, scanned once. */
    public static Set<Block> toiletBlocks() {
        Set<Block> cached = toiletBlocks;
        return cached != null ? cached : (toiletBlocks = scan(Kind.TOILET));
    }

    /** Every registered Urban Decor bathtub block, scanned once. */
    public static Set<Block> bathtubBlocks() {
        Set<Block> cached = bathtubBlocks;
        return cached != null ? cached : (bathtubBlocks = scan(Kind.BATHTUB));
    }

    /** Every registered Urban Decor washing machine block (it and its dark twin), scanned once. */
    public static Set<Block> washerBlocks() {
        Set<Block> cached = washerBlocks;
        return cached != null ? cached : (washerBlocks = scan(Kind.WASHER));
    }

    /** Every registered Urban Decor radiator block, scanned once. */
    public static Set<Block> radiatorBlocks() {
        Set<Block> cached = radiatorBlocks;
        return cached != null ? cached : (radiatorBlocks = scan(Kind.RADIATOR));
    }

    /** Every registered Urban Decor dryer block (it and its dark twin), scanned once. */
    public static Set<Block> dryerBlocks() {
        Set<Block> cached = dryerBlocks;
        return cached != null ? cached : (dryerBlocks = scan(Kind.DRYER));
    }

    /** Every registered Urban Decor desk fan block, scanned once. */
    public static Set<Block> fanBlocks() {
        Set<Block> cached = fanBlocks;
        return cached != null ? cached : (fanBlocks = scan(Kind.FAN));
    }

    /** Every registered Urban Decor stove block, scanned once. */
    public static Set<Block> stoveBlocks() {
        Set<Block> cached = stoveBlocks;
        return cached != null ? cached : (stoveBlocks = scan(Kind.STOVE));
    }

    /** Every registered Urban Decor dishwasher block (it and its dark twin), scanned once. */
    public static Set<Block> dishwasherBlocks() {
        Set<Block> cached = dishwasherBlocks;
        return cached != null ? cached : (dishwasherBlocks = scan(Kind.DISHWASHER));
    }

    /** Every registered Urban Decor oven block (it and its dark twin), scanned once. */
    public static Set<Block> ovenBlocks() {
        Set<Block> cached = ovenBlocks;
        return cached != null ? cached : (ovenBlocks = scan(Kind.OVEN));
    }

    /** Every registered Urban Decor stainless steel lantern (plain and soul), scanned once. */
    public static Set<Block> lanternBlocks() {
        Set<Block> cached = lanternBlocks;
        if (cached != null) {
            return cached;
        }
        Set<Block> found = new HashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block.getClass().getName().equals(LANTERN_CLASS)) {
                found.add(block);
            }
        }
        return lanternBlocks = Set.copyOf(found);
    }

    /** Every registered Urban Decor floor lamp, scanned once. */
    public static Set<Block> floorLampBlocks() {
        Set<Block> cached = floorLampBlocks;
        if (cached != null) {
            return cached;
        }
        Set<Block> found = new HashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block.getClass().getName().equals(FLOOR_LAMP_CLASS)) {
                found.add(block);
            }
        }
        return floorLampBlocks = Set.copyOf(found);
    }

    private static Set<Block> scan(Kind... kinds) {
        Set<Kind> wanted = java.util.EnumSet.copyOf(java.util.List.of(kinds));
        Set<Block> found = new HashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            Kind kind = kindOf(block);
            if (kind != null && wanted.contains(kind)) {
                found.add(block);
            }
        }
        return Set.copyOf(found);
    }

    public static boolean supplyRequired() {
        return CIOConfig.UD_REQUIRE_SUPPLY.get();
    }

    @Nullable
    public static BooleanProperty onProperty(BlockState state) {
        Property<?> prop = state.getBlock().getStateDefinition().getProperty("on");
        return prop instanceof BooleanProperty on ? on : null;
    }

    /** The wall side: the fixture is drawn against it and its pipe leaves through it. */
    @Nullable
    public static Direction back(BlockState state) {
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite() : null;
    }

    /** Faces a pipe may feed the fixture from: its back, plus the floor under a sink / faucet or the ceiling over a shower. */
    public static boolean acceptsPipe(BlockState state, @Nullable Direction side) {
        if (side == null) {
            return true;
        }
        Kind kind = kindOf(state);
        if (kind == null) {
            return false;
        }
        return side == back(state) || side == (kind == Kind.SHOWER ? Direction.UP : Direction.DOWN);
    }

    /**
     * An empty-handed click on the tap. Turning it on needs water; with none, the
     * same "no supply" / "dry" action-bar line the other plumbed fixtures show.
     * Server side only.
     */
    public static void toggle(Level level, BlockPos pos, BlockState state, BooleanProperty on, Player player) {
        boolean turnOn = !state.getValue(on);
        if (turnOn && supplyRequired() && level.getBlockEntity(pos) instanceof UrbanFixtureBlockEntity fixture
                && !fixture.hasWaterFor(fixture.costPerSecond() / 2)) {
            AlpineFixture.refuse(level, player, fixture.supply(), pos);
            return;
        }
        level.setBlock(pos, state.setValue(on, turnOn), Block.UPDATE_ALL);
        level.playSound(null, pos,
                BuiltInRegistries.SOUND_EVENT.getOptional(FAUCET_TURN).orElse(SoundEvents.LEVER_CLICK),
                SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    /**
     * A glass bottle on a running tap. True if it may go on to Urban Decor's own
     * fill (the water was paid for); false if the fixture refused it. Server side only.
     */
    public static boolean payForBottle(Level level, BlockPos pos, Player player) {
        if (!supplyRequired() || !(level.getBlockEntity(pos) instanceof UrbanFixtureBlockEntity fixture)) {
            return true;
        }
        if (fixture.draw(CIOConfig.UD_BOTTLE_COST_MB.get())) {
            return true;
        }
        AlpineFixture.refuse(level, player, fixture.supply(), pos);
        return false;
    }

    private static final int BOTTLE_MB = 250;
    private static final int BUCKET_MB = 1000;

    /** Whether the item is a water bucket / bottle that {@link #useWaterContainer} may act on (client prediction). */
    public static boolean isWaterContainer(ItemStack held) {
        return held.is(Items.WATER_BUCKET) || held.is(Items.BUCKET) || held.is(Items.GLASS_BOTTLE)
                || held.is(Items.POTION) && isPlainWater(held);
    }

    private static boolean isPlainWater(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.is(Potions.WATER);
    }

    /**
     * Water bucket / empty bucket / glass bottle / water bottle used on a fixture
     * that holds {@code tank}: pours it in or takes it out. Null = the item is
     * not one of those, or nothing fits (the click carries on). Server side only.
     */
    public static InteractionResult useWaterContainer(Level level, BlockPos pos, PipeFluidBuffer tank,
                                                      Player player, InteractionHand hand) {
        return useWaterContainer(level, pos, tank, player, hand, false);
    }

    /** As above; with {@code foul} (a toilet) an empty bottle comes back as a random foul potion, not water. */
    public static InteractionResult useWaterContainer(Level level, BlockPos pos, PipeFluidBuffer tank,
                                                      Player player, InteractionHand hand, boolean foul) {
        ItemStack held = player.getItemInHand(hand);
        boolean creative = player.getAbilities().instabuild;
        if (held.is(Items.WATER_BUCKET) && tank.add(BUCKET_MB) > 0) {
            splash(level, pos, SoundEvents.BUCKET_EMPTY);
            if (!creative) {
                player.setItemInHand(hand, new ItemStack(Items.BUCKET));
            }
            return InteractionResult.SUCCESS;
        }
        if (held.is(Items.BUCKET) && tank.amount() >= BUCKET_MB) {
            tank.take(BUCKET_MB);
            splash(level, pos, SoundEvents.BUCKET_FILL);
            if (!creative) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.WATER_BUCKET)));
            }
            return InteractionResult.SUCCESS;
        }
        if (held.is(Items.GLASS_BOTTLE) && tank.amount() >= BOTTLE_MB) {
            tank.take(BOTTLE_MB);
            splash(level, pos, SoundEvents.BOTTLE_FILL);
            if (foul) {
                com.cio.createinteroperable.appliance.ToiletPotions.give(player, hand);
                return InteractionResult.SUCCESS;
            }
            ItemStack water = new ItemStack(Items.POTION);
            water.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER));
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, water));
            return InteractionResult.SUCCESS;
        }
        if (held.is(Items.POTION) && isPlainWater(held) && tank.add(BOTTLE_MB) > 0) {
            splash(level, pos, SoundEvents.BOTTLE_EMPTY);
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.GLASS_BOTTLE)));
            return InteractionResult.SUCCESS;
        }
        return null;
    }

    private static void splash(Level level, BlockPos pos, net.minecraft.sounds.SoundEvent sound) {
        level.playSound(null, pos, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
    }
}
