package com.cio.createinteroperable.copycat;

import com.cio.createinteroperable.CIOBlocks;
import com.cio.createinteroperable.pipe.PipeKind;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.EncasedPipeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Encases a fluid pipe in a copycat casing, the way Copper Casing makes
 * Create's copper-encased pipe: any {@link PipeKind} (Create's own pipe, or
 * Create: Encased's andesite, brass and zinc ones), plain or glass. Done here
 * rather than through Create's {@code EncasingRegistry}: the glass pipe only
 * takes Copper Casing by name, while every one of these pipes hands any other
 * item on to the item's own {@code useOn}, so this one path serves them all
 * with no mixin.
 */
public class CopycatPipeCasingItem extends Item {
    public CopycatPipeCasingItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState pipe = PipeKind.asRegularPipe(level, pos, level.getBlockState(pos));
        if (pipe == null) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        BlockState encased = EncasedPipeBlock.transferSixWayProperties(pipe, CIOBlocks.COPYCAT_ENCASED_PIPE.get().defaultBlockState());
        FluidTransportBehaviour.cacheFlows(level, pos);
        level.setBlockAndUpdate(pos, encased);
        FluidTransportBehaviour.loadFlows(level, pos);
        if (level.getBlockEntity(pos) instanceof CopycatEncasedPipeBlockEntity casing) {
            casing.setPipe(PipeKind.ofPipe(pipe));
        }
        SoundType sound = encased.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * .8f);
        Player player = context.getPlayer();
        if (player == null || !player.isCreative()) {
            context.getItemInHand().shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
