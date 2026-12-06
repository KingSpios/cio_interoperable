package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.entity.NpcEntity;
import com.cio.createinteroperable.compat.TowntopiaDoors;
import com.cio.createinteroperable.towntopia.VillageLookData;
import com.cio.createinteroperable.towntopia.VillageLooksServer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A synced string on every villager: the id of the village it belongs to, so each client can draw it with that
 * village's look. The field is defined whenever TownTopia is present (client and server must agree on the entity data
 * list), but only filled while the special integration is on. The server refreshes it once a second.
 */
@Mixin(targets = "com.alex.test.entity.NpcEntity", remap = false)
public abstract class TowntopiaNpcLookDataMixin {

    @Inject(method = "<clinit>", at = @At("TAIL"), require = 0)
    private static void cio$defineVillageLook(CallbackInfo ci) {
        VillageLookData.VILLAGE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
        VillageLooksServer.install();
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"), require = 0)
    private void cio$defineVillageLookData(SynchedEntityData.Builder builder, CallbackInfo ci) {
        if (VillageLookData.VILLAGE != null) {
            builder.define(VillageLookData.VILLAGE, "");
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), require = 0)
    private void cio$syncVillageLook(CallbackInfo ci) {
        NpcEntity self = (NpcEntity) (Object) this;
        if (self.level().isClientSide || VillageLookData.VILLAGE == null || (self.tickCount + self.getId()) % 20 != 0
                || !TowntopiaDoors.active()) {
            return;
        }
        String id = VillageLooksServer.idText(self);
        if (!id.equals(self.getEntityData().get(VillageLookData.VILLAGE))) {
            self.getEntityData().set(VillageLookData.VILLAGE, id);
        }
    }
}
