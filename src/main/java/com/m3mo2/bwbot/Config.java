package com.m3mo2.bwbot;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class Config {
    public static final boolean DEFAULT_ENABLED = false;
    public static final float DEFAULT_MAX_DEG_PER_TICK = 18.0F;
    public static final int DEFAULT_HIT_GAP_MIN = 10;
    public static final int DEFAULT_REACTION_MIN_MS = 100;
    public static final int DEFAULT_REACTION_MAX_MS = 250;

    private static final Logger LOG = Logger.getLogger("bwbot");
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_MAX_DEG_PER_TICK = "maxDegPerTick";
    private static final String KEY_HIT_GAP_MIN = "hitGapMin";
    private static final String KEY_REACTION_MIN_MS = "reactionMinMs";
    private static final String KEY_REACTION_MAX_MS = "reactionMaxMs";

    private final File file;
    private boolean enabled = DEFAULT_ENABLED;
    private float maxDegPerTick = DEFAULT_MAX_DEG_PER_TICK;
    private int hitGapMin = DEFAULT_HIT_GAP_MIN;
    private int reactionMinMs = DEFAULT_REACTION_MIN_MS;
    private int reactionMaxMs = DEFAULT_REACTION_MAX_MS;

    public Config(File gameDir) {
        File base = gameDir == null ? new File(".") : gameDir;
        this.file = new File(new File(base, "config"), "bwbot.cfg");
    }

    public void load() {
        resetDefaults();
        try {
            loadInternal();
        } catch (Throwable t) {
            resetDefaults();
            LOG.log(Level.WARNING, "[bwbot] config load failed, using defaults: " + file.getPath(), t);
        }
    }

    private void loadInternal() {
        if (!file.exists()) {
            writeDefaults();
            return;
        }
        Properties props = new Properties();
        try (Reader reader = new InputStreamReader(new FileInputStream(file), strictUtf8())) {
            props.load(reader);
        } catch (Throwable t) {
            LOG.log(Level.WARNING, "[bwbot] config unreadable, using defaults: " + file.getPath(), t);
            return;
        }
        if (!props.containsKey(KEY_ENABLED)
                && !props.containsKey(KEY_MAX_DEG_PER_TICK)
                && !props.containsKey(KEY_HIT_GAP_MIN)
                && !props.containsKey(KEY_REACTION_MIN_MS)
                && !props.containsKey(KEY_REACTION_MAX_MS)) {
            LOG.warning("[bwbot] config has no recognized keys, using defaults: " + file.getPath());
            return;
        }

        boolean[] warned = new boolean[1];
        enabled = parseBoolean(props, KEY_ENABLED, DEFAULT_ENABLED, warned);
        maxDegPerTick = parseFloat(props, KEY_MAX_DEG_PER_TICK, DEFAULT_MAX_DEG_PER_TICK, warned);
        hitGapMin = parseInt(props, KEY_HIT_GAP_MIN, DEFAULT_HIT_GAP_MIN, warned);
        reactionMinMs = parseInt(props, KEY_REACTION_MIN_MS, DEFAULT_REACTION_MIN_MS, warned);
        reactionMaxMs = parseInt(props, KEY_REACTION_MAX_MS, DEFAULT_REACTION_MAX_MS, warned);

        if (!(maxDegPerTick > 0.0F) || Float.isInfinite(maxDegPerTick) || Float.isNaN(maxDegPerTick)) {
            warnOnce(warned, "config invalid " + KEY_MAX_DEG_PER_TICK + "; using default "
                    + DEFAULT_MAX_DEG_PER_TICK);
            maxDegPerTick = DEFAULT_MAX_DEG_PER_TICK;
        }
        if (hitGapMin < 0) {
            warnOnce(warned, "config invalid " + KEY_HIT_GAP_MIN + "; using default " + DEFAULT_HIT_GAP_MIN);
            hitGapMin = DEFAULT_HIT_GAP_MIN;
        }
        if (reactionMinMs < 0) {
            warnOnce(warned, "config invalid " + KEY_REACTION_MIN_MS + "; using default "
                    + DEFAULT_REACTION_MIN_MS);
            reactionMinMs = DEFAULT_REACTION_MIN_MS;
        }
        if (reactionMaxMs < 0) {
            warnOnce(warned, "config invalid " + KEY_REACTION_MAX_MS + "; using default "
                    + DEFAULT_REACTION_MAX_MS);
            reactionMaxMs = DEFAULT_REACTION_MAX_MS;
        }
        if (reactionMaxMs < reactionMinMs) {
            warnOnce(warned, "config " + KEY_REACTION_MAX_MS + " < " + KEY_REACTION_MIN_MS
                    + "; using default reaction range");
            reactionMinMs = DEFAULT_REACTION_MIN_MS;
            reactionMaxMs = DEFAULT_REACTION_MAX_MS;
        }

        LOG.info("[bwbot] config loaded enabled=" + enabled + " maxDegPerTick=" + maxDegPerTick
                + " hitGapMin=" + hitGapMin + " reactionMinMs=" + reactionMinMs
                + " reactionMaxMs=" + reactionMaxMs);
    }

    public boolean enabled() {
        return enabled;
    }

    public float maxDegPerTick() {
        return maxDegPerTick;
    }

    public int hitGapMin() {
        return hitGapMin;
    }

    public int reactionMinMs() {
        return reactionMinMs;
    }

    public int reactionMaxMs() {
        return reactionMaxMs;
    }

    public File file() {
        return file;
    }

    private void resetDefaults() {
        enabled = DEFAULT_ENABLED;
        maxDegPerTick = DEFAULT_MAX_DEG_PER_TICK;
        hitGapMin = DEFAULT_HIT_GAP_MIN;
        reactionMinMs = DEFAULT_REACTION_MIN_MS;
        reactionMaxMs = DEFAULT_REACTION_MAX_MS;
    }

    private void writeDefaults() {
        Properties props = new Properties();
        props.setProperty(KEY_ENABLED, String.valueOf(DEFAULT_ENABLED));
        props.setProperty(KEY_MAX_DEG_PER_TICK, String.valueOf(DEFAULT_MAX_DEG_PER_TICK));
        props.setProperty(KEY_HIT_GAP_MIN, String.valueOf(DEFAULT_HIT_GAP_MIN));
        props.setProperty(KEY_REACTION_MIN_MS, String.valueOf(DEFAULT_REACTION_MIN_MS));
        props.setProperty(KEY_REACTION_MAX_MS, String.valueOf(DEFAULT_REACTION_MAX_MS));
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                throw new java.io.IOException("could not create " + parent.getPath());
            }
            try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                props.store(writer, "bwbot configuration");
            }
            LOG.info("[bwbot] config missing, wrote defaults: " + file.getPath());
        } catch (Throwable t) {
            LOG.log(Level.WARNING, "[bwbot] config missing and could not write defaults; using defaults", t);
        }
    }

    private static CharsetDecoder strictUtf8() {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
    }

    private static boolean parseBoolean(Properties props, String key, boolean fallback, boolean[] warned) {
        String raw = props.getProperty(key);
        if (raw == null) return fallback;
        String value = raw.trim();
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        warnOnce(warned, "config invalid " + key + "=" + raw + "; using default " + fallback);
        return fallback;
    }

    private static float parseFloat(Properties props, String key, float fallback, boolean[] warned) {
        String raw = props.getProperty(key);
        if (raw == null) return fallback;
        try {
            return Float.parseFloat(raw.trim());
        } catch (Throwable t) {
            warnOnce(warned, "config invalid " + key + "=" + raw + "; using default " + fallback);
            return fallback;
        }
    }

    private static int parseInt(Properties props, String key, int fallback, boolean[] warned) {
        String raw = props.getProperty(key);
        if (raw == null) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (Throwable t) {
            warnOnce(warned, "config invalid " + key + "=" + raw + "; using default " + fallback);
            return fallback;
        }
    }

    private static void warnOnce(boolean[] warned, String message) {
        if (warned[0]) return;
        warned[0] = true;
        LOG.warning("[bwbot] " + message);
    }
}
