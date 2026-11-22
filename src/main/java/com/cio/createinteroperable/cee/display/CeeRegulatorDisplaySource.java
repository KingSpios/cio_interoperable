package com.cio.createinteroperable.cee.display;

import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Display Link source for CEE's Voltage Regulator: input voltage, output voltage, both as
 * {@code "input / output"}, or the power, each raw or practical (the transformer source's modes,
 * labelled Input / Output). A link on any block of a regulator stack reads the stack's bottom
 * block, which is where CEE keeps the readings (as its own goggle tooltip does).
 */
public class CeeRegulatorDisplaySource extends CeeTransformerDisplaySource {
    /** A regulator stack is at most a few blocks; the cap only guards against a malformed world. */
    private static final int MAX_STACK = 64;

    @Override
    protected CeeTransformerVoltages readings(DisplayLinkContext context) {
        if (!(context.getSourceBlockEntity() instanceof CeeRegulatorReading regulator)) {
            return null;
        }
        Level level = context.level();
        BlockPos pos = context.getSourcePos();
        CeeRegulatorReading bottom = regulator;
        for (int i = 0; i < MAX_STACK; i++) {
            pos = pos.below();
            BlockEntity below = level.getBlockEntity(pos);
            if (!(below instanceof CeeRegulatorReading next)) {
                break;
            }
            bottom = next;
        }
        return bottom;
    }

    @Override
    protected String getTranslationKey() {
        return "cee_voltage_regulator";
    }
}
