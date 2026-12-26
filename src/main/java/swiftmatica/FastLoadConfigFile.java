package swiftmatica;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.slf4j.Logger;

/** Reads config/swiftmatica.properties, creating it with defaults and comments the first time. */
final class FastLoadConfigFile {

    private static final String HEADER = String.join(System.lineSeparator(),
            "Swiftmatica settings. Restart the game after editing.",
            "upgradeOldSchematics: rewrite old-version .litematic files once, in the background, so loading them",
            "  later skips Minecraft's slow data fixer (the multi-second freeze). true/false",
            "keepBackups: copy each original into config/swiftmatica/backups before upgrading it. true/false",
            "scanIntervalSeconds: how often to look for new or changed schematic files. 1-3600",
            "renderBudgetMs: most time per frame Litematica may spend building schematic meshes. 1-50,",
            "  or 0 to leave Litematica's own renderThreadNoTimeout setting in charge.",
            "optimizeDrawing: draw all parts of a build in one go, skip off-screen chests and look up item frames faster.",
            "  It looks the same; set it to false only if parts of a schematic go missing. true/false",
            "keepModels: build the schematic's chests, shulker boxes and item frames once and keep them on the graphics card,",
            "  instead of building them again every frame. Set it to false if they ever look wrong. true/false",
            "backgroundMeshing: build the schematic's block meshes on background threads instead of in the game's own frame.",
            "  Set it to false if blocks of a schematic ever go missing. true/false",
            "backgroundLoading: read the file on a background thread after a click in the load menu, so the game keeps",
            "  running until the build is ready. true/false");

    private FastLoadConfigFile() {
    }

    static FastLoadConfig loadOrCreate(Path file, Logger log) {
        if (!Files.exists(file)) {
            write(file, FastLoadConfig.DEFAULTS, log);
            return FastLoadConfig.DEFAULTS;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException | IllegalArgumentException e) {
            log.warn("Could not read {} ({}); using defaults", file, e.toString());
            return FastLoadConfig.DEFAULTS;
        }
        FastLoadConfig.ParseResult result = FastLoadConfig.parse(props);
        result.warnings().forEach(w -> log.warn("{}: {}", file.getFileName(), w));
        return result.config();
    }

    private static void write(Path file, FastLoadConfig config, Logger log) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                config.toProperties().store(writer, HEADER);
            }
        } catch (IOException e) {
            log.warn("Could not create {} ({}); using defaults", file, e.toString());
        }
    }
}
