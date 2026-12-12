package com.cio.createinteroperable.thermal.thermostat;

import com.cio.createinteroperable.CIOBlockEntities;
import com.cio.createinteroperable.ShapeRotation;
import com.cio.createinteroperable.cee.CeeWireTools;
import com.cio.createinteroperable.compat.Mods;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import com.cio.createinteroperable.thermal.thermostat.client.ThermostatClient;

/**
 * The Thermostat: a small wall box with an actual-temperature gauge, a target gauge, a visor, a knob and a data pin
 * ({@link ThermostatDial} has the dial and geometry). It controls every heater and air conditioner of the flood-filled
 * room it hangs in ({@link ThermostatBlockEntity}).
 *
 * <p>Clicks: hold right-click on the knob and scroll to turn the target ({@link ThermostatClient}); right-click the
 * body (the lid) for the panel ({@link ThermostatScreen}); a click on the data pin, or with an Electro Energetics
 * wire tool, is left to the wiring (with the ComputerCraft CEE Addon a Peripheral Cable from the pin makes it a
 * computer peripheral). Sneak-wrench picks it up.</p>
 */
public class ThermostatBlock extends Block implements IBE<ThermostatBlockEntity>, IWrenchable {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final Map<Direction, VoxelShape> SHAPES = ShapeRotation.forHorizontalFacing(Direction.SOUTH,
            box(ThermostatDial.BODY), box(ThermostatDial.KNOB), box(ThermostatDial.PIN));

    public enum Zone { NONE, BODY, KNOB }

    public ThermostatBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH));
    }

    private static ShapeRotation.Box box(double[] b) {
        return new ShapeRotation.Box(b[0], b[1], b[2], b[3], b[4], b[5]);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
    }

    /** On the wall that was clicked, its front facing away from it; clicked on a floor or ceiling, facing the player. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction facing = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    /** Wall-mounted, fixed: the wrench only picks it up (sneaking). */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        // The wrench turns a thermostat into an auxiliary thermometer and back.
        Level level = context.getLevel();
        if (level.getBlockEntity(context.getClickedPos()) instanceof ThermostatBlockEntity thermostat) {
            if (!level.isClientSide) {
                boolean toThermometer = !thermostat.isThermometer();
                thermostat.applyIdentity(thermostat.getLabel(), toThermometer);
                if (context.getPlayer() != null) {
                    context.getPlayer().displayClientMessage(com.cio.createinteroperable.Lang.component(
                            toThermometer ? "thermostat.now_thermometer" : "thermostat.now_thermostat"), true);
                }
            }
            IWrenchable.playRotateSound(level, context.getClickedPos());
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    /** Where a click lands: the knob, the body, or {@link Zone#NONE} for wiring (the pin, or a wire tool in hand). */
    public static Zone zoneAt(BlockState state, BlockPos pos, BlockHitResult hit, ItemStack held) {
        if (!(state.getBlock() instanceof ThermostatBlock)) {
            return Zone.NONE;
        }
        if (Mods.ELECTRO_ENERGETICS.present() && CeeWireTools.isWireTool(held)) {
            return Zone.NONE;
        }
        Direction facing = state.getValue(FACING);
        Vec3 local = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        if (ThermostatDial.hits(ThermostatDial.KNOB, facing, local)) {
            return Zone.KNOB;
        }
        if (ThermostatDial.hits(ThermostatDial.PIN, facing, local)) {
            return Zone.NONE;
        }
        return Zone.BODY;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return switch (zoneAt(state, pos, hit, player.getMainHandItem())) {
            case BODY -> {
                if (level.isClientSide) {
                    ThermostatClient.openScreen(pos);
                }
                yield InteractionResult.SUCCESS;
            }
            // Turned while held, by ThermostatClient; the click itself does nothing.
            case KNOB -> InteractionResult.CONSUME;
            default -> InteractionResult.PASS;
        };
    }

    @Override
    public Class<ThermostatBlockEntity> getBlockEntityClass() {
        return ThermostatBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends ThermostatBlockEntity> getBlockEntityType() {
        return CIOBlockEntities.THERMOSTAT.get();
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext context,
                                java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        com.cio.createinteroperable.CIOTooltips.summary(tooltip, com.cio.createinteroperable.Lang.component("thermostat.item.short"));
        com.cio.createinteroperable.CIOTooltips.details(tooltip, com.cio.createinteroperable.Lang.component("thermostat.item.details"),
                com.cio.createinteroperable.Lang.component("thermostat.item.thermometer"),
                com.cio.createinteroperable.Lang.component("thermostat.tip.ceiling_venters"));
    }
}
