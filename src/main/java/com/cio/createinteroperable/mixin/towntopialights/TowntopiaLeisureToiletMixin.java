package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.brain.Activity;
import com.cio.createinteroperable.towntopia.TowntopiaToilets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A 10 % chance per leisure slice of a toilet visit instead of the usual pick. */
@Mixin(targets = "com.alex.test.village.brain.LeisureActivity", remap = false)
public abstract class TowntopiaLeisureToiletMixin {

    @Inject(method = "pickSub(Lcom/alex/test/village/brain/Activity$Context;)Lcom/alex/test/village/brain/Activity;",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void cio$toiletVisit(Activity.Context ctx, CallbackInfoReturnable<Activity> cir) {
        Activity visit = TowntopiaToilets.maybe(ctx);
        if (visit != null) {
            cir.setReturnValue(visit);
        }
    }
}
