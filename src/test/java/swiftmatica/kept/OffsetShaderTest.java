package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** build.py writes these shaders from the installed game; this checks that it changed the position and nothing else. */
class OffsetShaderTest {

    private static String read(String path) throws IOException {
        try (InputStream in = OffsetShaderTest.class.getClassLoader().getResourceAsStream(path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"entity", "item"})
    @DisplayName("the kept-model shader is the game's shader with ModelOffset added to the position")
    void shader_differsOnlyInPosition(String name) throws IOException {
        String kept = read("assets/swiftmatica/shaders/core/" + name + ".vsh");
        String game = read("assets/minecraft/shaders/core/" + name + ".vsh");
        assertTrue(kept.contains("vec3 offsetPosition = Position + ModelOffset;"));
        assertEquals(3, kept.split("offsetPosition", -1).length - 1 - 1, "position, spherical fog and cylindrical fog");
        assertEquals(game, kept.replace("    vec3 offsetPosition = Position + ModelOffset;\n", "").replace("offsetPosition", "Position"));
    }
}
