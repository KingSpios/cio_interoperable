/**
 * Create: Interoperable's public API: the only CIO classes another mod should compile against.
 *
 * <p>Everything outside {@code com.cio.createinteroperable.api} is internal and may move or change
 * between versions. Classes here keep their names and signatures; a breaking change gets a new
 * method beside the old one, and the old one is deprecated for at least one release before it goes.</p>
 *
 * <ul>
 *     <li>{@link com.cio.createinteroperable.api.TooltipsApi}: CIO's short-summary / Shift-for-details item tooltips.</li>
 *     <li>{@link com.cio.createinteroperable.api.GridStandardApi}: device voltages under the Grid Standard startup option.</li>
 *     <li>{@link com.cio.createinteroperable.api.PoleLightingApi}: drawing power from a Utility Pole's lighting feed.</li>
 *     <li>{@code api.client}: CIO's screen header style and additive light render type (client only).</li>
 *     <li>{@code api.computer}: linking a block entity to computers ({@code ComputerLink}, {@code ComputerLinkApi});
 *     {@code api.computer.ccee} is the ComputerCraft CEE Addon side (needs CC: Tweaked, the addon and Electro Energetics).</li>
 * </ul>
 *
 * <p>Sub-packages follow CIO's gating rule: {@code client} is client-only, a package named after a
 * mod ({@code ccee}) only loads with that mod. {@code LoadSafetyTest} checks it.</p>
 */
package com.cio.createinteroperable.api;
