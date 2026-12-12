package com.cio.createinteroperable.urbandecor;

import com.cio.createinteroperable.letsdo.BeachpartyRadio;
import com.cio.createinteroperable.radio.RadioSpeaker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Urban Decor's speaker as CIO extends its block entity ({@code mixin.urbandecor.UrbanSpeakerNodeMixin}):
 * an appliance that needs power, with a switch of its own (a bare-hand click, {@link UrbanSpeakers}),
 * and a pin on its back where a CEE wire from a radio's speaker pin attaches; then it plays what
 * the radio plays ({@link RadioSpeaker}). Upstream it only hums (its {@code sound_type}).
 *
 * <p>Geometry in model pixels facing north, as its model is: a full block whose grille is the
 * north face, so the back is the south face (z 16). The pin is a 1 x 1 px copper face in the
 * middle of the back, drawn on it, since the block leaves no room for a rod. The blockstate
 * turns the model by FACING like Beachparty's radio ({@link BeachpartyRadio#angle}).</p>
 */
public interface UrbanSpeaker extends RadioSpeaker {

    /** CEE node id of the speaker's pin. */
    int PIN_NODE = 0;
    /** The pin face on the back, in model pixels. */
    float PIN_X0 = 7.5f, PIN_X1 = 8.5f, PIN_Y0 = 7.5f, PIN_Y1 = 8.5f, BACK_Z = 16f;

    /** Switched on (the default): it plays while powered and fed by a radio. */
    boolean cio$speakerOn();

    void cio$setSpeakerOn(boolean on);

    /** Where the pin's wire attaches, in block units, turned with the model: on the back face, inside the block. */
    static Vec3 pinNode(BlockState state) {
        return BeachpartyRadio.turn(new Vec3((PIN_X0 + PIN_X1) / 32, (PIN_Y0 + PIN_Y1) / 32, (BACK_Z - 0.1f) / 16),
                BeachpartyRadio.angle(state));
    }
}
