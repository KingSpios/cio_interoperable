package com.cio.createinteroperable.mixin.fairylightscee;

import com.cio.createinteroperable.fairylights.cee.client.FairyLightsCeeNodeFilter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collection;
import java.util.Map;

/**
 * Fairy Lights string ends can be hovered and clicked as Electro Energetics nodes only while a
 * wire spool is in hand; otherwise any other tool passes through them to the string or the block.
 * Their pick box is 2 px instead of Electro Energetics' 4 px, so L and N, 2 px apart, never overlap.
 */
@Mixin(targets = "com.george_vi.electroenergetics.foundation.nodes.InWorldNode", remap = false)
abstract class FairyLightsCeeNodePickMixin {
    @Redirect(method = "getHitNode", remap = false,
            at = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;", remap = false))
    private static Collection<?> cio$onlyWithSpool(Map<?, ?> map) {
        return FairyLightsCeeNodeFilter.forPick(map);
    }

    @Redirect(method = "getHitNode", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/AABB;ofSize(Lnet/minecraft/world/phys/Vec3;DDD)Lnet/minecraft/world/phys/AABB;"))
    private static AABB cio$smallStringEnds(Vec3 pos, double x, double y, double z) {
        return AABB.ofSize(pos, FairyLightsCeeNodeFilter.pickSize(pos, x), FairyLightsCeeNodeFilter.pickSize(pos, y),
                FairyLightsCeeNodeFilter.pickSize(pos, z));
    }
}
