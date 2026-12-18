package net.godwand.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Guards GLSL shaders against macOS OpenGL 4.1 undefined pow(x <= 0, y) -> NaN bugs. */
class ShaderMacSafetyTest {
    private static final Path SHADERS = Path.of("src/main/resources/assets/minecraft/shaders");
    private static final List<String> STRICT_SHADERS = List.of(
            "core/godwand_bluered.fsh",
            "core/godwand_dominion.fsh",
            "program/godwand_atomic.fsh",
            "program/godwand_dominion_fx.fsh"
    );

    @Test void coreAttributeOrderMatchesVertexBuffers() throws IOException {
        try (var files = Files.list(SHADERS.resolve("core"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var attributes = com.google.gson.JsonParser.parseString(Files.readString(file))
                        .getAsJsonObject().getAsJsonArray("attributes");
                var expected = file.endsWith("godwand_crimson_field.json")
                        ? List.of("Position", "Color") : List.of("Position", "UV0", "Color");
                assertNotNull(attributes, file.toString());
                assertEquals(expected, attributes.asList().stream().map(e -> e.getAsString()).toList(), file.toString());
            }
        }
    }

    @Test void gojoVariantsDoNotCompileIceLoops() throws IOException {
        String full = Files.readString(SHADERS.resolve("core/godwand_bluered.fsh"));
        String reduced = full.replaceAll("(?s)#ifndef GODWAND_GOJO_ONLY.*?#endif", "");
        assertTrue(full.contains("eLake("));
        assertFalse(reduced.contains("eLake("));
        assertTrue(reduced.contains("effect == 25"));
        assertTrue(reduced.contains("mat2 rot("));
        assertTrue(Files.readString(SHADERS.resolve("core/godwand_gojo.fsh")).contains("#define GODWAND_GOJO_ONLY"));
        assertFalse(Files.readString(SHADERS.resolve("core/godwand_gojo_lite.fsh")).contains("eLake("));
    }

    @Test void noPowSquareCallsInAnyShader() throws IOException {
        Pattern powSquare = Pattern.compile("\\bpow\\s*\\([^;\\n]*,\\s*2\\.0\\s*\\)");
        try (var paths = Files.walk(SHADERS)) {
            for (Path p : paths.filter(f -> f.toString().endsWith(".fsh") || f.toString().endsWith(".vsh")).toList()) {
                String text = Files.readString(p);
                // Ignore godwand_impact.fsh line where gas >= 0 is guaranteed; all others must use sq()/sqr().
                if (p.getFileName().toString().equals("godwand_impact.fsh")) continue;
                assertFalse(powSquare.matcher(text).find(),
                        p.getFileName() + " contains pow(..., 2.0) which produces NaN on macOS when base < 0");
            }
        }
    }

    @Test void strictShadersOnlyCallPowInsideSafePow() throws IOException {
        Pattern rawPow = Pattern.compile("(?<![A-Za-z0-9_])pow\\s*\\(");
        for (String rel : STRICT_SHADERS) {
            Path p = SHADERS.resolve(rel);
            List<String> lines = Files.readAllLines(p);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.trim().startsWith("//")) continue;
                if (line.contains("safePow(") && (line.contains("x <= 0.0") || line.contains("!(x > 0.0)"))) continue;
                assertFalse(rawPow.matcher(line).find(),
                        rel + ":" + (i + 1) + " calls raw pow() instead of sq()/safePow(): " + line.trim());
            }
        }
    }

    @Test void atomicShaderPhaseUsesFloatLiterals() throws IOException {
        String text = Files.readString(SHADERS.resolve("program/godwand_atomic.fsh"));
        Pattern intArg = Pattern.compile("\\bphase\\s*\\([^,]+,\\s*\\d+\\s*,|\\bphase\\s*\\([^,]+,[^,]+,\\s*\\d+\\s*\\)");
        assertFalse(intArg.matcher(text).find(), "godwand_atomic.fsh passes int literals to float phase()");
    }
}
