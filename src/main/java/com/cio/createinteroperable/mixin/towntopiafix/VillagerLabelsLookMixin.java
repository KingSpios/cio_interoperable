package com.cio.createinteroperable.mixin.towntopiafix;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

/**
 * TownTopia 0.1.3 {@code VillagerLabels.findLookedAt} (client, every tick) casts the entity from
 * {@link ProjectileUtil#getEntityHitResult} to its {@code NpcEntity}, trusting its own filter. Power Grid's
 * {@code ComplexEntityRaycastMixin} adds its cord entities to that result without consulting the filter, so
 * looking at a power cord threw a ClassCastException. The result is re-checked against the filter here; a hit
 * that fails it counts as no hit.
 */
@Mixin(targets = "com.alex.test.client.VillagerLabels", remap = false)
public abstract class VillagerLabelsLookMixin {

    @WrapOperation(
            method = "findLookedAt",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"),
            require = 0)
    private static EntityHitResult cio$filterHit(Entity shooter, Vec3 from, Vec3 to, AABB box,
                                                 Predicate<Entity> filter, double maxDistSqr,
                                                 Operation<EntityHitResult> original) {
        EntityHitResult hit = original.call(shooter, from, to, box, filter, maxDistSqr);
        if (hit == null || filter.test(hit.getEntity())) return hit;
        return null;
    }
}
