package com.cio.createinteroperable.architecture;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fails the build when CIO calls {@code String.toLowerCase()} / {@code toUpperCase()}
 * without a {@link java.util.Locale}.
 *
 * <p>Those use the player's system locale. On Turkish (and Azerbaijani) Windows,
 * {@code "WIDE".toLowerCase()} is {@code "wıde"} (dotless i), so an enum name
 * turned into a ResourceLocation or lang key crashes the game at startup
 * (0.1.321: {@code FenceMountRenderer$Post} -> "Non [a-z0-9/._-] character in path").
 * Always pass {@code Locale.ROOT}. Checked on bytecode, so method references
 * ({@code String::toLowerCase}) are caught too.
 */
class LocaleSafetyTest {

    @Test
    void noDefaultLocaleCaseConversion() {
        BytecodeModel model = BytecodeModel.load();
        List<String> offenders = new ArrayList<>();
        for (BytecodeModel.CioClass c : model.cio.values()) {
            for (String call : c.defaultLocaleCaseCalls) {
                offenders.add(c.name.replace('/', '.') + " " + call);
            }
        }
        assertTrue(offenders.isEmpty(),
                "toLowerCase()/toUpperCase() without a Locale breaks on Turkish systems; use Locale.ROOT:\n  "
                        + String.join("\n  ", offenders));
    }
}
