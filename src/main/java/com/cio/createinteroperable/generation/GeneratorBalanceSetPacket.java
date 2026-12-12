package com.cio.createinteroperable.generation;

import com.cio.createinteroperable.CIOConfig;
import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.Lang;
import com.cio.createinteroperable.compat.Mods;
import com.mojang.logging.LogUtils;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;

/**
 * Client &rarr; server: the Interoperable Manual's "CEE/CPG Generator Balance" buttons. The server decides: only an
 * operator (permission level 2) or the owner of a single-player world may change it, and only with both mods installed.
 * The value is stored in CIO's own config (saved to disk) and takes effect at the next world / server start (restart-only);
 * every client is told what is pending ({@link GeneratorBalanceSyncPacket}).
 */
public record GeneratorBalanceSetPacket(GeneratorBalance.Mode mode) implements CustomPacketPayload {
    public static final Type<GeneratorBalanceSetPacket> TYPE = new Type<>(CreateInteroperable.rl("generator_balance_set"));

    static final StreamCodec<ByteBuf, GeneratorBalance.Mode> MODE_CODEC = ByteBufCodecs.VAR_INT.map(
            i -> GeneratorBalance.Mode.values()[Math.floorMod(i, GeneratorBalance.Mode.values().length)],
            GeneratorBalance.Mode::ordinal);

    public static final StreamCodec<ByteBuf, GeneratorBalanceSetPacket> STREAM_CODEC = MODE_CODEC.map(
            GeneratorBalanceSetPacket::new, GeneratorBalanceSetPacket::mode);

    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** May this player change the setting? Operators, and the host of a single-player world. */
    public static boolean mayChange(ServerPlayer player) {
        return player.hasPermissions(2) || player.server.isSingleplayerOwner(player.getGameProfile());
    }

    public static void handle(GeneratorBalanceSetPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (!mayChange(player)) {
            player.sendSystemMessage(Lang.component("generation.denied"));
            LOGGER.warn("{} tried to change Generator Balance without permission", player.getGameProfile().getName());
            return;
        }
        if (packet.mode() != GeneratorBalance.Mode.UNBALANCED
                && !(Mods.POWER_GRID.present() && Mods.ELECTRO_ENERGETICS.present())) {
            player.sendSystemMessage(Lang.component("generation.needs_both"));
            return;
        }
        // Restart-only: saved for the next start; the mode in force this session doesn't move.
        if (CIOConfig.GENERATOR_BALANCE.get() != packet.mode()) {
            CIOConfig.GENERATOR_BALANCE.set(packet.mode());
            CIOConfig.SPEC.save();
            LOGGER.info("{} set Generator Balance to {} (takes effect at the next start)",
                    player.getGameProfile().getName(), packet.mode());
        }
        PacketDistributor.sendToAllPlayers(GeneratorBalanceSyncPacket.now());
        player.sendSystemMessage(Lang.component("generation.set", Lang.component(packet.mode().labelKey())));
    }
}
