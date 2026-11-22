package com.cio.createinteroperable.radio;

/**
 * What can be on the air, so a listener can say what it takes ({@link RadioListener#accepts}):
 * a Radio Telephone on a call doesn't take TeleLink audio as a listener (its call does), and a
 * speaker the addon already plays the addon's own audio on doesn't take it twice.
 */
public enum ContentKind {
    /** A Radio Telephone's call: the voices and sounds around the phone, as the far phone hears them. */
    CALL,
    /** TeleLink's DFPWM audio ({@code k = "audio"}): a computer's radio call, or a radio station on Telecontrol. */
    TELELINK_AUDIO,
    /** The ComputerCraft CEE Addon's own typed audio ({@code type = "audio"}): a Microphone broadcast. */
    TYPED_AUDIO,
    /** A sound station's songs, loops and one-off sounds, played by name (Microcast). */
    STATION_SOUNDS
}
