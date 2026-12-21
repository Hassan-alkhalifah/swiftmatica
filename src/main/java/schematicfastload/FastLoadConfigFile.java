package schematicfastload;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.slf4j.Logger;

/** Reads config/schematicfastload.properties, creating it with defaults and comments the first time. */
final class FastLoadConfigFile {

    private static final String HEADER = String.join(System.lineSeparator(),
            "Schematic Fast Load settings. Restart the game after editing.",
            "upgradeOldSchematics: rewrite old-version .litematic files once, in the background, so loading them",
            "  later skips Minecraft's slow data fixer (the multi-second freeze). true/false",
            "keepBackups: copy each original into config/schematicfastload/backups before upgrading it. true/false",
            "scanIntervalSeconds: how often to look for new or changed schematic files. 1-3600",
            "renderBudgetMs: most time per frame Litematica may spend building schematic meshes. 1-50,",
            "  or 0 to leave Litematica's own renderThreadNoTimeout setting in charge.",
            "optimizeDrawing: skip off-screen chests and look up item frames faster while drawing a build. It looks the",
            "  same; set it to false only if parts of a schematic go missing. true/false");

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
