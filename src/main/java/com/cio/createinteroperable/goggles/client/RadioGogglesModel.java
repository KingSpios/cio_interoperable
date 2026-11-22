package com.cio.createinteroperable.goggles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

/** The flat Radio Goggles item turns into its 3D head model when worn, as Create's {@code GogglesModel} does. */
public class RadioGogglesModel extends BakedModelWrapper<BakedModel> {

    public RadioGogglesModel(BakedModel template) {
        super(template);
    }

    @Override
    public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack, boolean leftHanded) {
        if (context == ItemDisplayContext.HEAD) {
            return RadioRingRenderer.GOGGLES_HEAD.get().applyTransform(context, poseStack, leftHanded);
        }
        return super.applyTransform(context, poseStack, leftHanded);
    }
}
