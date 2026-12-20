package io.github.winteriscomingexe.foliosbrutalweather;

import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchitectureSanityTest {
    @Test
    void modIdMatchesNeoForgeRules() {
        assertEquals("foliosbrutalweather", ModConstants.MOD_ID);
        assertTrue(ModConstants.MOD_ID.matches("[a-z][a-z0-9_]{1,63}"));
    }

    @Test
    void schemaVersionIsPositive() {
        assertTrue(ModConstants.DATA_SCHEMA_VERSION >= 1);
    }
}
