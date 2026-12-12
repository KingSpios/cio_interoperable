package com.cio.createinteroperable.mixin.fairylights;

import com.cio.createinteroperable.fairylights.FairyLightsPower;
import com.cio.createinteroperable.fairylights.FairyLightsString;
import com.cio.createinteroperable.fairylights.FairyLightsStrings;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/**
 * Every Fairy Lights string (hanging lights, buntings, garlands, tinsel): CIO's handle on it
 * ({@link FairyLightsString}), and wire cutters.
 *
 * <p>Right-clicking a string with any item in {@link FairyLightsPower#CUTTERS} cuts it as Fairy
 * Lights' own left-click does ({@code disconnect}: the string item drops unless it was placed in
 * creative). Every string type reaches {@code Connection.interact}: buntings and hanging lights
 * call it after their own checks (a pennant or a lamp in hand), garlands don't override it.</p>
 *
 * <p>The two end points are taken each tick from {@code updateCatenary(from, destination, point)},
 * which {@code update} calls every tick while the destination exists. Checked against Fairy
 * Lights 1.2.3 (lucalabs) with javap.</p>
 */
@Mixin(targets = "de.lucalabs.fairylights.main.connection.Connection", remap = false)
public abstract class FairyLightsConnectionMixin implements FairyLightsString {
    @Shadow
    @Final
    private UUID uuid;

    @Shadow
    protected Level world;

    @Unique
    private Vec3 cio$from;
    @Unique
    private Vec3 cio$to;

    @Shadow
    public abstract void computeCatenary();

    @Shadow
    public abstract void disconnect(Player player, Vec3 hit);

    @Shadow
    public abstract boolean isDynamic();

    @Override
    public UUID cio$id() {
        return uuid;
    }

    @Override
    public Level cio$level() {
        return world;
    }

    @Override
    public void cio$relayLamps() {
        computeCatenary();
    }

    @Override
    @Nullable
    public Vec3 cio$from() {
        return cio$from;
    }

    @Override
    @Nullable
    public Vec3 cio$to() {
        return cio$to;
    }

    @Override
    public boolean cio$dynamic() {
        return isDynamic();
    }

    @Override
    public void cio$cut() {
        if (cio$from != null && cio$to != null) {
            disconnect(null, cio$from.add(cio$to).scale(0.5)); // the player is not used
        }
    }

    @Inject(method = "updateCatenary", at = @At("HEAD"), remap = false)
    private void cio$ends(Vec3 from, @Coerce Object destination, Vec3 point, CallbackInfoReturnable<Boolean> cir) {
        cio$from = from;
        cio$to = point;
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true, remap = false)
    private void cio$cutWithCutters(Player player, Vec3 hit, @Coerce Object featureType, int feature, ItemStack heldStack, InteractionHand hand,
                                    CallbackInfoReturnable<Boolean> cir) {
        if (heldStack.is(FairyLightsPower.CUTTERS)) {
            if (!world.isClientSide) {
                disconnect(player, hit);
            }
            cir.setReturnValue(true);
        }
    }

    /** A string that is gone stops being tracked ({@code remove()} runs once, however it went). */
    @Inject(method = "remove", at = @At("HEAD"), remap = false)
    private void cio$forget(CallbackInfo ci) {
        if (world != null) {
            FairyLightsPower.forget(world, uuid);
            FairyLightsStrings.removed(world, uuid);
        }
    }
}
