package com.cio.createinteroperable.goggles.client;

import com.cio.createinteroperable.CreateInteroperable;
import com.cio.createinteroperable.goggles.RadioEmitter;
import com.cio.createinteroperable.goggles.RadioGogglesItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client side of Radio Goggles: the antennas the server says are on the air near the player
 * ({@code RadioEmittersPacket}, every 10 ticks while the goggles are worn), drawn as rings by
 * {@link RadioRingRenderer}, and the goggles' own model on the player's head.
 */
public final class RadioGogglesClient {
    /** An emitter is still on the air this long after the last packet that listed it (packets come every 10 ticks). */
    static final int ON_AIR_GRACE_TICKS = 15;

    private static final Map<Key, Tracked> EMITTERS = new HashMap<>();
    private static ClientLevel trackedLevel;

    private RadioGogglesClient() {
    }

    public static void register(IEventBus modEventBus) {
        RadioRingRenderer.init();
        modEventBus.addListener(ModelEvent.ModifyBakingResult.class, RadioGogglesClient::modifyBakingResult);
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, RadioGogglesClient::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> EMITTERS.clear());
    }

    public static void accept(List<RadioEmitter> emitters) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        sameLevel(level);
        long now = level.getGameTime();
        for (RadioEmitter emitter : emitters) {
            Key key = new Key(emitter.pos().asLong(), emitter.receiving());
            Tracked tracked = EMITTERS.get(key);
            if (tracked == null || !tracked.emitter.equals(emitter) || now - tracked.lastSeen > ON_AIR_GRACE_TICKS) {
                EMITTERS.put(key, new Tracked(emitter, now, now));
            } else {
                tracked.lastSeen = now;
            }
        }
    }

    private static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || EMITTERS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        sameLevel(mc.level);
        long now = mc.level.getGameTime();
        EMITTERS.values().removeIf(t -> now - t.lastSeen > ON_AIR_GRACE_TICKS + RadioRingRenderer.LIFE_TICKS);
        if (EMITTERS.isEmpty() || !RadioGogglesItem.isWorn(mc.player)) {
            return;
        }
        RadioRingRenderer.render(event, EMITTERS.values());
    }

    /** Positions only mean something in one level: forget them on a dimension change. */
    private static void sameLevel(ClientLevel level) {
        if (level != trackedLevel) {
            trackedLevel = level;
            EMITTERS.clear();
        }
    }

    /** On the head the goggles draw their 3D model, as Create's do. */
    private static void modifyBakingResult(ModelEvent.ModifyBakingResult event) {
        ModelResourceLocation key = ModelResourceLocation.inventory(CreateInteroperable.rl("radio_goggles"));
        event.getModels().computeIfPresent(key, (k, model) -> new RadioGogglesModel(model));
    }

    /** A block may transmit and receive at once (a dish on both pins): one entry for each. */
    private record Key(long pos, boolean receiving) {
    }

    /** An emitter and the window it has been on the air for, in client game time. */
    static final class Tracked {
        final RadioEmitter emitter;
        final long firstSeen;
        long lastSeen;

        Tracked(RadioEmitter emitter, long firstSeen, long lastSeen) {
            this.emitter = emitter;
            this.firstSeen = firstSeen;
            this.lastSeen = lastSeen;
        }
    }
}
