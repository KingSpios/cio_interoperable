package com.cio.createinteroperable.api.client;

import com.cio.createinteroperable.streetlight.client.StreetlightRenderer;
import net.minecraft.client.renderer.RenderType;

/** CIO's render types. Client only. */
public final class RenderTypesApi {
    /**
     * Additive, colour-only light (the Streetlight's god rays): opaque grey ramps add light to whatever
     * is behind them, and overlapping rays add up instead of hiding each other.
     */
    public static final RenderType ADDITIVE_LIGHT = StreetlightRenderer.ADDITIVE;

    private RenderTypesApi() {
    }
}
