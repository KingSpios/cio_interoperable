package com.cio.createinteroperable.mixin.towntopialights;

import com.cio.createinteroperable.towntopia.TowntopiaThirst;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a fifth gauge, thirst, to the villager screen (only while thirst is switched on; otherwise the screen is left as
 * it was). The five rows are 17 px apart instead of 20 (39 to 107, the last ends at 123 inside the 124 px panel); every
 * gauge keeps its size (16 px icon, 55 x 6 bar). The arrays are what the draw and the tooltip loops walk, so the new
 * row is drawn and hovered like the rest.
 */
@Mixin(targets = "com.alex.test.ui.screen.VillagerScreen", remap = false)
public abstract class TowntopiaVillagerScreenThirstMixin {

    @Shadow
    @Mutable
    private static int[] STAT_Y;
    @Shadow
    @Mutable
    private static Item[] STAT_ICONS;
    @Shadow
    @Mutable
    private static int[] STAT_COLORS;
    @Shadow
    @Mutable
    private static int[] STAT_INDICES;
    @Shadow
    @Mutable
    private static String[] STAT_LABELS;

    @Inject(method = "<clinit>", at = @At("TAIL"), require = 0)
    private static void cio$thirstGauge(CallbackInfo ci) {
        if (!TowntopiaThirst.enabled()) {
            return;
        }
        STAT_Y = new int[]{39, 56, 73, 90, 107};
        STAT_ICONS = new Item[]{STAT_ICONS[0], STAT_ICONS[1], STAT_ICONS[2], STAT_ICONS[3], Items.WATER_BUCKET};
        STAT_COLORS = new int[]{STAT_COLORS[0], STAT_COLORS[1], STAT_COLORS[2], STAT_COLORS[3], 0xFF5FAAD7};
        STAT_INDICES = new int[]{0, 1, 2, 3, 4};
        STAT_LABELS = new String[]{STAT_LABELS[0], STAT_LABELS[1], STAT_LABELS[2], STAT_LABELS[3],
            "createinteroperable.gauge.thirst"};
    }
}
