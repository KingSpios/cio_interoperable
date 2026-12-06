package com.cio.createinteroperable.computer;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import com.cio.createinteroperable.api.computer.ComputerLink;

/**
 * Where a computer integration plugs in: its module installs a factory at
 * startup, and every {@link ComputerLinkBehaviour} asks it for a link the
 * first time its block entity ticks on the server. With no integration
 * installed nothing is ever created and the behaviour stays idle.
 */
public final class ComputerLinks {

    @Nullable
    private static volatile Function<SmartBlockEntity, ComputerLink> factory;

    private ComputerLinks() {
    }

    /** Called once by the integration's module; the factory returns null for a block it has nothing for. */
    public static void install(Function<SmartBlockEntity, ComputerLink> linkFactory) {
        factory = linkFactory;
    }

    @Nullable
    static ComputerLink create(SmartBlockEntity be) {
        Function<SmartBlockEntity, ComputerLink> f = factory;
        return f == null ? null : f.apply(be);
    }
}
