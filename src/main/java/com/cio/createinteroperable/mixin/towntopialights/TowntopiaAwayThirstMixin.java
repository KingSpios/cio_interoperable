package com.cio.createinteroperable.mixin.towntopialights;

import com.alex.test.village.VillageManager;
import com.alex.test.village.economy.away.AwayBook;
import com.alex.test.village.economy.away.AwayDays;
import com.alex.test.village.economy.away.AwayEater;
import com.alex.test.village.economy.away.AwayHealth;
import com.cio.createinteroperable.towntopia.AwayThirst;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Thirst for the catch-up of an unloaded village ({@link AwayThirst}). {@code AwayHealth} and the types in these
 * signatures are package-private in TownTopia; the handlers are merged into {@code AwayHealth}, so they may touch the
 * eaters' package-private fields and hand only public values on.
 */
@Mixin(targets = "com.alex.test.village.economy.away.AwayHealth", remap = false)
public abstract class TowntopiaAwayThirstMixin {

    @Inject(method = "live(Lnet/minecraft/server/level/ServerLevel;Lcom/alex/test/village/VillageManager;Lcom/alex/test/village/economy/away/AwayBook;Lcom/alex/test/village/economy/away/AwayDays$Day;Ljava/util/List;)Lcom/alex/test/village/economy/away/AwayHealth$DayResult;",
        at = @At("HEAD"), require = 0)
    private static void cio$thirstBegin(ServerLevel level, VillageManager mgr, AwayBook book, AwayDays.Day day,
                                        List<AwayEater> eaters, CallbackInfoReturnable<AwayHealth.DayResult> cir) {
        AwayThirst.begin(level, mgr);
    }

    @Inject(method = "live(Lnet/minecraft/server/level/ServerLevel;Lcom/alex/test/village/VillageManager;Lcom/alex/test/village/economy/away/AwayBook;Lcom/alex/test/village/economy/away/AwayDays$Day;Ljava/util/List;)Lcom/alex/test/village/economy/away/AwayHealth$DayResult;",
        at = @At("RETURN"), require = 0)
    private static void cio$thirstEnd(ServerLevel level, VillageManager mgr, AwayBook book, AwayDays.Day day,
                                      List<AwayEater> eaters, CallbackInfoReturnable<AwayHealth.DayResult> cir) {
        AwayThirst.end();
    }

    @Inject(method = "pass(Ljava/util/List;Lcom/alex/test/village/economy/away/AwayHealth$Phase;JFJLcom/alex/test/village/economy/away/AwayHealth$DayResult;)V",
        at = @At("TAIL"), require = 0)
    private static void cio$thirstPass(List<AwayEater> alive, AwayHealth.Phase phase, long ticks, float walk,
                                       long calendarDay, AwayHealth.DayResult result, CallbackInfo ci) {
        boolean night = phase == AwayHealth.Phase.NIGHT;
        boolean work = phase == AwayHealth.Phase.WORK;
        for (AwayEater eater : alive) {
            AwayThirst.pass(eater.needs, night, work ? eater.exertion * 0.6F : 0.0F, ticks);
        }
    }
}
