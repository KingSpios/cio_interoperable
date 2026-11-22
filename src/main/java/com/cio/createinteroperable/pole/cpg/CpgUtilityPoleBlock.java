package com.cio.createinteroperable.pole.cpg;

import com.cio.createinteroperable.modules.PowerGridModule;
import com.cio.createinteroperable.pole.UtilityPoleArmBlock;
import com.cio.createinteroperable.pole.UtilityPoleBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Power Grid Utility Pole: Power Grid's Wire Connector is what fits the
 * pins, and every pin is a terminal of its own, isolated from the others (a
 * wire run between two pins is the only thing that joins them). The terminals
 * themselves live on the {@link CpgUtilityPoleBlockEntity}, where the layout is;
 * Power Grid finds them there, so this block needn't be an {@code IElectric}.
 * Breaking the pole drops its wires with it, as Power Grid does for its own blocks.
 */
public class CpgUtilityPoleBlock extends UtilityPoleBlock<CpgUtilityPoleBlockEntity> {
    /** Power Grid's Wire Connector; by id, as Power Grid's entries need Registrate on the compile classpath. */
    static final ResourceLocation CPG_CONNECTOR = ResourceLocation.fromNamespaceAndPath("powergrid", "wire_connector");

    public CpgUtilityPoleBlock(Properties properties) {
        super(properties);
    }

    static boolean isCpgConnector(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(CPG_CONNECTOR);
    }

    static ItemStack cpgConnector() {
        return new ItemStack(BuiltInRegistries.ITEM.get(CPG_CONNECTOR));
    }

    @Override
    protected boolean isConnector(ItemStack stack) {
        return isCpgConnector(stack);
    }

    @Override
    protected ItemStack connectorItem() {
        return cpgConnector();
    }

    /** Takes built-in wire risers: their pins are terminals, linked foot to head in {@link CpgUtilityPoleBlockEntity}. */
    @Override
    protected boolean takesRisers() {
        return true;
    }

    @Override
    protected UtilityPoleArmBlock extendedArm() {
        return PowerGridModule.CPG_UTILITY_POLE_ARM.get();
    }

    @Override
    protected void syncNodes(ServerLevel level, BlockPos pos, BlockState state) {
        CpgUtilityPoleBlockEntity pole = getBlockEntity(level, pos);
        if (pole != null) {
            pole.dropLooseWires(state);
        }
    }

    // --- Create IBE -------------------------------------------------

    @Override
    public Class<CpgUtilityPoleBlockEntity> getBlockEntityClass() {
        return CpgUtilityPoleBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CpgUtilityPoleBlockEntity> getBlockEntityType() {
        return PowerGridModule.CPG_UTILITY_POLE_BE.get();
    }
}
