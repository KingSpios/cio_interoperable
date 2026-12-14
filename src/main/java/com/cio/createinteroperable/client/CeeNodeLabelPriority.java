package com.cio.createinteroperable.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.compat.Mods;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;

import java.lang.reflect.Field;

/**
 * Electro Energetics writes its node label (and its ammeter, fuse and lever readouts)
 * just under the crosshair, which is where Create's goggle tooltip box opens. While
 * that text is up, the tooltip boxes are not drawn, so a player wiring a connector can
 * read which node they are on.
 *
 * <p>CEE's overlay state is a private field of a package-private enum type, so it is
 * read by reflection. That also keeps this class free of CEE types. Field names checked
 * against CEE 1.1.1, 1.1.3 and 1.2.0-132. If a later CEE renames them, the tooltips
 * simply show as before.</p>
 */
@EventBusSubscriber(modid = CreateInteroperable.ID, value = Dist.CLIENT)
public final class CeeNodeLabelPriority {
    private static final ResourceLocation GOGGLE_TOOLTIP =
            ResourceLocation.fromNamespaceAndPath("create", "goggle_info");
    private static final ResourceLocation APPLIANCE_TOOLTIP = CreateInteroperable.rl("appliance_tooltip");

    private static boolean resolved;
    private static Object overlay;
    private static Field modeField;

    private CeeNodeLabelPriority() {
    }

    @SubscribeEvent
    static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        ResourceLocation layer = event.getName();
        if ((GOGGLE_TOOLTIP.equals(layer) || APPLIANCE_TOOLTIP.equals(layer)) && ceeTextShowing()) {
            event.setCanceled(true);
        }
    }

    private static boolean ceeTextShowing() {
        if (!resolved) {
            resolve();
        }
        if (modeField == null) {
            return false;
        }
        try {
            return modeField.get(overlay) instanceof Enum<?> mode && !"NONE".equals(mode.name());
        } catch (IllegalAccessException e) {
            modeField = null;
            return false;
        }
    }

    private static void resolve() {
        resolved = true;
        if (!Mods.ELECTRO_ENERGETICS.present()) {
            return;
        }
        try {
            Class<?> type = Class.forName("com.george_vi.electroenergetics.client.ElectricPropertiesOverlay");
            overlay = type.getField("INSTANCE").get(null);
            Field field = type.getDeclaredField("mode");
            field.setAccessible(true);
            modeField = field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            CreateInteroperable.LOGGER.warn("Could not read Electro Energetics' node label state; "
                    + "tooltips may cover node labels", e);
        }
    }
}
