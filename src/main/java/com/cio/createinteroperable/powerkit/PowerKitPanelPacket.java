package com.cio.createinteroperable.powerkit;

import com.cio.createinteroperable.CreateInteroperable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client &rarr; server: one change made on a {@link PowerKitPanelScreen}.
 * {@code control} is a {@link PowerKitControls.Lever} ordinal (value = its new
 * detent; the screen sends one packet per detent so each plays its own step
 * sound), {@link #INTAKE} (value = the intake tap, applied to the Create slider)
 * or {@link #LINE_VOLTS} (value = the Line Outlet's voltage index), {@link #SETTING} (value =
 * {@link IndustrialControls.Setting} ordinal &times; 2 + 1 for on), {@link #RESET} (the relay's reset
 * button) or {@link #METER_RESET} (zero the energy meter).
 */
public record PowerKitPanelPacket(BlockPos pos, int control, int value) implements CustomPacketPayload {

    public static final int INTAKE = PowerKitControls.Lever.values().length;
    public static final int LINE_VOLTS = INTAKE + 1;
    public static final int SETTING = INTAKE + 2;
    public static final int RESET = INTAKE + 3;
    public static final int METER_RESET = INTAKE + 4;

    public static final Type<PowerKitPanelPacket> TYPE = new Type<>(CreateInteroperable.rl("power_kit_panel"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PowerKitPanelPacket> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PowerKitPanelPacket::pos,
            ByteBufCodecs.VAR_INT, PowerKitPanelPacket::control,
            ByteBufCodecs.VAR_INT, PowerKitPanelPacket::value,
            PowerKitPanelPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PowerKitPanelPacket packet, IPayloadContext context) {
        var player = context.player();
        if (player == null || player.isSpectator()) {
            return;
        }
        if (!player.level().isLoaded(packet.pos()) || !player.canInteractWithBlock(packet.pos(), 20)) {
            return;
        }
        if (!(player.level().getBlockEntity(packet.pos()) instanceof PowerKitPanel panel)) {
            return;
        }
        if (packet.control() == INTAKE) {
            if (packet.value() >= 0 && packet.value() < panel.intakeModeCount()) {
                panel.setIntakeModeIndex(packet.value());
            }
            return;
        }
        if (packet.control() == LINE_VOLTS) {
            if (packet.value() >= 0 && packet.value() < panel.lineVoltsCount()) {
                panel.setLineVoltsIndex(packet.value());
            }
            return;
        }
        if (packet.control() == SETTING) {
            IndustrialControls.Setting[] all = IndustrialControls.Setting.values();
            int index = packet.value() >> 1;
            if (index >= 0 && index < all.length && panel.industrial().set(all[index], (packet.value() & 1) == 1)) {
                panel.panelChanged();
            }
            return;
        }
        if (packet.control() == RESET) {
            String blocked = panel.industrial().reset(panel.industrialHost(), player.level().getGameTime());
            if (blocked != null) {
                player.displayClientMessage(com.cio.createinteroperable.Lang.component("powerkit.relay." + blocked), true);
            } else {
                panel.playLeverSound(false);
            }
            panel.panelChanged();
            return;
        }
        if (packet.control() == METER_RESET) {
            panel.industrial().resetMeter(player.level().getGameTime());
            panel.panelChanged();
            return;
        }
        PowerKitControls.Lever[] levers = PowerKitControls.Lever.values();
        if (packet.control() < 0 || packet.control() >= levers.length) {
            return;
        }
        PowerKitControls.Lever lever = levers[packet.control()];
        int before = panel.controls().step(lever);
        if (panel.controls().set(lever, packet.value())) {
            panel.playLeverSound(panel.controls().step(lever) > before);
            panel.panelChanged();
        }
    }
}
