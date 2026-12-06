package com.cio.createinteroperable.architecture;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CIO's font JSONs may only reference vanilla's {@code minecraft:include/*} fonts, never a whole font
 * such as {@code minecraft:default}.
 *
 * <p>Vanilla finishes each font set on its own background thread and asks every provider in it for
 * every glyph. A referenced font's providers are shared, so when a font mod (I-Want-A-Better-Font)
 * turns {@code minecraft:default} into a TrueType face, every set referencing it reads that one
 * FreeType face from several threads at once, which crashed the game natively at load. The
 * {@code include/*} fonts are bitmap / unihex, which vanilla itself shares across threads.</p>
 */
class FontJsonReferencesTest {
    @Test
    void fontsOnlyReferenceVanillaIncludes() throws IOException {
        Path assets = Path.of(System.getProperty("cio.resources")).resolve("assets");
        List<String> bad = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> files = Files.walk(assets)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")
                    && p.getParent().toString().replace('\\', '/').matches(".*/assets/[^/]+/font(/.*)?")).toList()) {
                JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (!root.has("providers")) {
                    continue;
                }
                checked++;
                for (JsonElement e : root.getAsJsonArray("providers")) {
                    JsonObject p = e.getAsJsonObject();
                    if ("reference".equals(p.get("type").getAsString())) {
                        String id = p.get("id").getAsString();
                        if (!id.startsWith("minecraft:include/")) {
                            bad.add(assets.relativize(file) + " -> " + id);
                        }
                    }
                }
            }
        }
        assertTrue(checked >= 8, "expected the Letterino font JSONs, found " + checked);
        assertTrue(bad.isEmpty(), "font JSONs referencing a whole font (share its TrueType face across threads): " + bad);
    }
}
