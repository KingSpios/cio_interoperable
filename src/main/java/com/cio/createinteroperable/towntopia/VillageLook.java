package com.cio.createinteroperable.towntopia;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * How one village's villagers are dressed: the skin set (a TownTopia theme name in lower case: classic, london, modern
 * or rustic) and that village's own skin changes, in TownTopia's own line format
 * ({@code "rustic: guard_2 = classic"}). Vanilla types only, so the saved data and the packets can load without
 * TownTopia.
 */
public final class VillageLook {
    private final String theme;
    private final List<String> changes;
    private Map<String, String> parsed;

    public VillageLook(String theme, List<String> changes) {
        this.theme = theme == null ? "" : theme;
        this.changes = List.copyOf(changes);
    }

    public String theme() {
        return this.theme;
    }

    public List<String> changes() {
        return this.changes;
    }

    /** The theme the skin's picture is taken from while {@code inUse} is worn, or null when it is not changed. */
    public String changeFor(String inUse, String skin) {
        Map<String, String> map = this.parsed;
        if (map == null) {
            map = new HashMap<>();
            for (String line : this.changes) {
                int colon = line.indexOf(':');
                int equals = colon < 0 ? -1 : line.indexOf('=', colon + 1);
                if (equals < 0) {
                    continue;
                }
                String set = name(line.substring(0, colon));
                String key = line.substring(colon + 1, equals).trim().toLowerCase(Locale.ROOT);
                String from = name(line.substring(equals + 1));
                if (!set.isEmpty() && !key.isEmpty() && !from.isEmpty()) {
                    map.put(set + ":" + key, from);
                }
            }
            this.parsed = map;
        }
        return map.get(inUse + ":" + skin);
    }

    /** A theme name as TownTopia reads it: trimmed, lower case, "victorian" meaning classic. */
    public static String name(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return s.equals("victorian") ? "classic" : s;
    }

    /** True for the four theme names. */
    public static boolean validTheme(String s) {
        return s.equals("classic") || s.equals("london") || s.equals("modern") || s.equals("rustic");
    }
}
