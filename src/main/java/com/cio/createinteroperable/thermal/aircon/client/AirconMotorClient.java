package com.cio.createinteroperable.thermal.aircon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import com.cio.createinteroperable.thermal.aircon.AirconIntakeBlockEntity;
import com.cio.createinteroperable.thermal.aircon.AirconMotorBottomInfo;

/** Client-only entry point for the Aircon Motor's settings screen, kept out of the block classes so a server never loads the screen. */
public final class AirconMotorClient {
    private AirconMotorClient() {
    }

    /** Opens the panel of the line {@code pos} belongs to: a follower motor or a Heating Inverter opens its lead's. */
    public static void openScreen(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        var be = mc.level.getBlockEntity(pos);
        BlockPos lead = null;
        if (be instanceof AirconMotorBottomInfo info) {
            lead = info.unit().isLinked() && info.unit().link().leadPos() != null ? info.unit().link().leadPos() : pos;
        } else if (be instanceof AirconIntakeBlockEntity inverter) {
            lead = inverter.link().leadPos();
        }
        if (lead != null && mc.level.getBlockEntity(lead) instanceof AirconMotorBottomInfo) {
            mc.setScreen(new AirconMotorScreen(lead));
        }
    }
}
