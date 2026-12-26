package swiftmatica;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Immutable mod settings. Parsing is pure so it can be tested without Minecraft. */
public record FastLoadConfig(boolean upgradeOldSchematics, boolean keepBackups, int scanIntervalSeconds, int renderBudgetMs,
        boolean optimizeDrawing, boolean keepModels, boolean backgroundMeshing, boolean backgroundLoading) {

    public static final String KEY_UPGRADE = "upgradeOldSchematics";
    public static final String KEY_BACKUPS = "keepBackups";
    public static final String KEY_SCAN_INTERVAL = "scanIntervalSeconds";
    public static final String KEY_RENDER_BUDGET = "renderBudgetMs";
    public static final String KEY_OPTIMIZE_DRAWING = "optimizeDrawing";
    public static final String KEY_KEEP_MODELS = "keepModels";
    public static final String KEY_BACKGROUND_MESHING = "backgroundMeshing";
    public static final String KEY_BACKGROUND_LOADING = "backgroundLoading";

    public static final int MIN_SCAN_INTERVAL_SECONDS = 1;
    public static final int MAX_SCAN_INTERVAL_SECONDS = 3600;
    public static final int MIN_RENDER_BUDGET_MS = 0;
    public static final int MAX_RENDER_BUDGET_MS = 50;

    public static final FastLoadConfig DEFAULTS = new FastLoadConfig(true, true, 5, 4, true, true, true, true);

    public FastLoadConfig {
        if (scanIntervalSeconds < MIN_SCAN_INTERVAL_SECONDS || scanIntervalSeconds > MAX_SCAN_INTERVAL_SECONDS) {
            throw new IllegalArgumentException("scanIntervalSeconds out of range: " + scanIntervalSeconds);
        }
        if (renderBudgetMs < MIN_RENDER_BUDGET_MS || renderBudgetMs > MAX_RENDER_BUDGET_MS) {
            throw new IllegalArgumentException("renderBudgetMs out of range: " + renderBudgetMs);
        }
    }

    /** 0 means "leave Litematica's own renderThreadNoTimeout behaviour alone". */
    public long renderBudgetNanos() {
        return renderBudgetMs * 1_000_000L;
    }

    public record ParseResult(FastLoadConfig config, List<String> warnings) {
        public ParseResult {
            warnings = List.copyOf(warnings);
        }
    }

    /** Reads settings, falling back to the default for any missing or invalid value and reporting why. */
    public static ParseResult parse(Properties props) {
        List<String> warnings = new ArrayList<>();
        boolean upgrade = readBoolean(props, KEY_UPGRADE, DEFAULTS.upgradeOldSchematics, warnings);
        boolean backups = readBoolean(props, KEY_BACKUPS, DEFAULTS.keepBackups, warnings);
        int interval = readInt(props, KEY_SCAN_INTERVAL, DEFAULTS.scanIntervalSeconds,
                MIN_SCAN_INTERVAL_SECONDS, MAX_SCAN_INTERVAL_SECONDS, warnings);
        int budget = readInt(props, KEY_RENDER_BUDGET, DEFAULTS.renderBudgetMs,
                MIN_RENDER_BUDGET_MS, MAX_RENDER_BUDGET_MS, warnings);
        boolean optimize = readBoolean(props, KEY_OPTIMIZE_DRAWING, DEFAULTS.optimizeDrawing, warnings);
        boolean keep = readBoolean(props, KEY_KEEP_MODELS, DEFAULTS.keepModels, warnings);
        boolean background = readBoolean(props, KEY_BACKGROUND_MESHING, DEFAULTS.backgroundMeshing, warnings);
        boolean loading = readBoolean(props, KEY_BACKGROUND_LOADING, DEFAULTS.backgroundLoading, warnings);
        return new ParseResult(new FastLoadConfig(upgrade, backups, interval, budget, optimize, keep, background, loading), warnings);
    }

    public Properties toProperties() {
        Properties props = new Properties();
        props.setProperty(KEY_UPGRADE, Boolean.toString(upgradeOldSchematics));
        props.setProperty(KEY_BACKUPS, Boolean.toString(keepBackups));
        props.setProperty(KEY_SCAN_INTERVAL, Integer.toString(scanIntervalSeconds));
        props.setProperty(KEY_RENDER_BUDGET, Integer.toString(renderBudgetMs));
        props.setProperty(KEY_OPTIMIZE_DRAWING, Boolean.toString(optimizeDrawing));
        props.setProperty(KEY_KEEP_MODELS, Boolean.toString(keepModels));
        props.setProperty(KEY_BACKGROUND_MESHING, Boolean.toString(backgroundMeshing));
        props.setProperty(KEY_BACKGROUND_LOADING, Boolean.toString(backgroundLoading));
        return props;
    }

    private static boolean readBoolean(Properties props, String key, boolean fallback, List<String> warnings) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        String value = raw.trim();
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        warnings.add(key + "='" + raw + "' is not true/false; using " + fallback);
        return fallback;
    }

    private static int readInt(Properties props, String key, int fallback, int min, int max, List<String> warnings) {
        String raw = props.getProperty(key);
        if (raw == null) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < min || value > max) {
                warnings.add(key + "=" + value + " is outside " + min + ".." + max + "; using " + fallback);
                return fallback;
            }
            return value;
        } catch (NumberFormatException e) {
            warnings.add(key + "='" + raw + "' is not a whole number; using " + fallback);
            return fallback;
        }
    }
}
