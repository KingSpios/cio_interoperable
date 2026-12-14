package com.cio.createinteroperable;

import com.cio.createinteroperable.thermal.aircon.AirconMotorSettingsPacket;
import com.cio.createinteroperable.appliance.ApplianceHumPacket;
import com.cio.createinteroperable.grid.MsgApplianceLinkState;
import com.cio.createinteroperable.pole.StreetSignPacket;
import com.cio.createinteroperable.powerkit.PowerKitPanelPacket;
import com.cio.createinteroperable.telephone.TelephoneDialPacket;
import com.cio.createinteroperable.telephone.TelephoneLabelPacket;
import com.cio.createinteroperable.telephone.TelephoneSettingsPacket;
import com.cio.createinteroperable.telephone.RadioKeepLoadedPacket;
import com.cio.createinteroperable.telephone.RadioRoutePacket;
import com.cio.createinteroperable.telephone.RadioTuningPacket;
import com.cio.createinteroperable.telephone.TelephoneSoundPacket;
import com.cio.createinteroperable.telephone.TelephoneSoundReportPacket;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = CreateInteroperable.ID)
public class CIONetworking {
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        // Handlers run on the main thread (PayloadRegistrar's default), so they
        // touch the world directly; no enqueueWork needed.
        PayloadRegistrar registrar = event.registrar(CreateInteroperable.ID);
        registrar.playToClient(com.cio.createinteroperable.fairylights.FairyLightsReadoutPacket.TYPE, com.cio.createinteroperable.fairylights.FairyLightsReadoutPacket.STREAM_CODEC, com.cio.createinteroperable.fairylights.FairyLightsReadoutPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.fairylights.FairyLightsNodesPacket.TYPE, com.cio.createinteroperable.fairylights.FairyLightsNodesPacket.STREAM_CODEC, com.cio.createinteroperable.fairylights.FairyLightsNodesPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.fairylights.FairyLightsPowerPacket.TYPE, com.cio.createinteroperable.fairylights.FairyLightsPowerPacket.STREAM_CODEC, com.cio.createinteroperable.fairylights.FairyLightsPowerPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.grid.GridStandardCheckPacket.TYPE, com.cio.createinteroperable.grid.GridStandardCheckPacket.STREAM_CODEC, com.cio.createinteroperable.grid.GridStandardCheckPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.pole.PoleFedPacket.TYPE, com.cio.createinteroperable.pole.PoleFedPacket.STREAM_CODEC, com.cio.createinteroperable.pole.PoleFedPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.generation.GeneratorBalanceSetPacket.TYPE, com.cio.createinteroperable.generation.GeneratorBalanceSetPacket.STREAM_CODEC, com.cio.createinteroperable.generation.GeneratorBalanceSetPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.generation.GeneratorBalanceSyncPacket.TYPE, com.cio.createinteroperable.generation.GeneratorBalanceSyncPacket.STREAM_CODEC, com.cio.createinteroperable.generation.GeneratorBalanceSyncPacket::handle);
        registrar.playToServer(TelephoneDialPacket.TYPE, TelephoneDialPacket.STREAM_CODEC, TelephoneDialPacket::handle);
        registrar.playToServer(TelephoneLabelPacket.TYPE, TelephoneLabelPacket.STREAM_CODEC, TelephoneLabelPacket::handle);
        registrar.playToServer(TelephoneSettingsPacket.TYPE, TelephoneSettingsPacket.STREAM_CODEC, TelephoneSettingsPacket::handle);
        registrar.playToServer(RadioTuningPacket.TYPE, RadioTuningPacket.STREAM_CODEC, RadioTuningPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.letterino.LetterinoEditPacket.TYPE, com.cio.createinteroperable.letterino.LetterinoEditPacket.STREAM_CODEC, com.cio.createinteroperable.letterino.LetterinoEditPacket::handle);
        registrar.playToServer(RadioKeepLoadedPacket.TYPE, RadioKeepLoadedPacket.STREAM_CODEC, RadioKeepLoadedPacket::handle);
        registrar.playToServer(RadioRoutePacket.TYPE, RadioRoutePacket.STREAM_CODEC, RadioRoutePacket::handle);
        // Tier-4 Power Kit control panel (levers + intake tap).
        registrar.playToServer(PowerKitPanelPacket.TYPE, PowerKitPanelPacket.STREAM_CODEC, PowerKitPanelPacket::handle);
        // Aircon Motor settings screen (cooling mode).
        registrar.playToServer(AirconMotorSettingsPacket.TYPE, AirconMotorSettingsPacket.STREAM_CODEC, AirconMotorSettingsPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatIdentityPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatIdentityPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatIdentityPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatSettingsPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatSettingsPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatSettingsPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatMapRequestPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatMapRequestPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatMapRequestPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatAutoDoorsPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatAutoDoorsPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatAutoDoorsPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatParticlesPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatParticlesPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatParticlesPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatTurboPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatTurboPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatTurboPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.thermal.thermostat.ThermostatZonePacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatZonePacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatZonePacket::handle);
        registrar.playToClient(com.cio.createinteroperable.thermal.thermostat.ThermostatMapPacket.TYPE,
                com.cio.createinteroperable.thermal.thermostat.ThermostatMapPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.thermostat.ThermostatMapPacket::handle);
        // Utility Pole street sign text.
        registrar.playToServer(StreetSignPacket.TYPE, StreetSignPacket.STREAM_CODEC, StreetSignPacket::handle);
        // Sounds heard down a telephone line: client-only sounds near a phone (C2S), played at the far phone (S2C).
        registrar.playToServer(TelephoneSoundReportPacket.TYPE, TelephoneSoundReportPacket.STREAM_CODEC, TelephoneSoundReportPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.towntopia.ThirstGaugePacket.TYPE, com.cio.createinteroperable.towntopia.ThirstGaugePacket.STREAM_CODEC, com.cio.createinteroperable.towntopia.ThirstGaugePacket::handle);
        registrar.playToClient(com.cio.createinteroperable.towntopia.VillageLooksPacket.TYPE, com.cio.createinteroperable.towntopia.VillageLooksPacket.STREAM_CODEC, com.cio.createinteroperable.towntopia.VillageLooksPacket::handle);
        registrar.playToServer(com.cio.createinteroperable.towntopia.SetVillageLookPacket.TYPE, com.cio.createinteroperable.towntopia.SetVillageLookPacket.STREAM_CODEC, com.cio.createinteroperable.towntopia.SetVillageLookPacket::handle);
        registrar.playToClient(TelephoneSoundPacket.TYPE, TelephoneSoundPacket.STREAM_CODEC, TelephoneSoundPacket::handle);
        // The flip switch in an Urban Decor oven / microwave / stove GUI.
        // Native appliance grid linking (S2C link-arm state; a no-op with Refurbished Furniture installed).
        registrar.playToClient(MsgApplianceLinkState.TYPE, MsgApplianceLinkState.STREAM_CODEC, MsgApplianceLinkState::handle);
        registrar.playToClient(ApplianceHumPacket.TYPE, ApplianceHumPacket.STREAM_CODEC, ApplianceHumPacket::handle);
        // Steam piped into an Advanced Chimneys chimney: where its stack smokes white (no-op without the mod).
        registrar.playToClient(com.cio.createinteroperable.thermal.climate.RoomClimateSyncPacket.TYPE,
                com.cio.createinteroperable.thermal.climate.RoomClimateSyncPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.climate.RoomClimateSyncPacket::handle);
        registrar.playToClient(com.cio.createinteroperable.thermal.steam.ChimneySteamPacket.TYPE,
                com.cio.createinteroperable.thermal.steam.ChimneySteamPacket.STREAM_CODEC, com.cio.createinteroperable.thermal.steam.ChimneySteamPacket::handle);
    }
}
