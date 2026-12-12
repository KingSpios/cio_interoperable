package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.entity.NpcEntity;
import com.cio.createinteroperable.towntopia.client.VillageLookClient;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;

/** Everything drawn for one villager (skin, geometry, layers) sees that villager's village look. */
@Mixin(targets = "com.alex.test.client.NpcGeoRenderer", remap = false)
public abstract class TowntopiaLookRenderMixin {

    @WrapMethod(method = "render(Lcom/alex/test/entity/NpcEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", require = 0)
    private void cio$villageLook(NpcEntity entity, float yaw, float partialTick, PoseStack poseStack,
                                 MultiBufferSource buffer, int light, Operation<Void> original) {
        boolean entered = VillageLookClient.enter(entity);
        try {
            original.call(entity, yaw, partialTick, poseStack, buffer, light);
        } finally {
            if (entered) {
                VillageLookClient.exit();
            }
        }
    }
}
