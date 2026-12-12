package com.cio.createinteroperable.mixin.pnpgoggles;

import com.cio.createinteroperable.compat.PnpGoggleFilter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.equipment.goggles.GoggleOverlayRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Create's goggle overlay checks {@code tooltip.isEmpty()} before it draws (and twice on the way). Each check first
 * strips Pipes n Physics' density / viscosity / fluid weight lines ({@link PnpGoggleFilter}); the last check runs after
 * every mod has added its lines, whichever order the mixins apply in, so none of them reach the screen. Client only,
 * applied only with Pipes n Physics installed ({@link PnpGogglesMixinPlugin}).
 */
@Mixin(GoggleOverlayRenderer.class)
public abstract class GoggleOverlayHidePnpPhysicsMixin {
    @WrapOperation(method = "renderOverlay", at = @At(value = "INVOKE", target = "Ljava/util/List;isEmpty()Z"), require = 0)
    private static boolean createinteroperable$hidePnpPhysics(List<?> tooltip, Operation<Boolean> original) {
        PnpGoggleFilter.strip(tooltip);
        return original.call(tooltip);
    }
}
