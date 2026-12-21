package io.github.winteriscomingexe.foliosbrutalweather.core.lightning;

import java.util.Optional;

/**
 * Pure lightning silhouette categories shared across server telegraphs, client pools, and unit tests.
 */
public enum BoltStyle {
    GROUND_STRIKE("ground"),
    UPWARD_PILLAR("upward"),
    CLOUD_SHEET("sheet"),
    ION_WEB("ionweb");

    private final String id;

    BoltStyle(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<BoltStyle> fromId(String raw) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        String norm = raw.trim().toLowerCase();
        for (BoltStyle style : values()) {
            if (style.id.equals(norm)) return Optional.of(style);
        }
        return Optional.empty();
    }
}
