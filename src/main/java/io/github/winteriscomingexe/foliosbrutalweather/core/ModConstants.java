package io.github.winteriscomingexe.foliosbrutalweather.core;

/**
 * Pure, loader-independent constants safe for unit tests and future Fabric extraction.
 */
public final class ModConstants {
    public static final String MOD_ID = "foliosbrutalweather";
    public static final String MOD_NAME = "Folio's Brutal Weather";
    public static final String MOD_VERSION = "0.1.0-alpha";

    /**
     * Increment only when persisted SavedData layout changes in a way requiring migration.
     */
    public static final int DATA_SCHEMA_VERSION = 2;

    private ModConstants() {
    }
}
