package io.github.winteriscomingexe.foliosbrutalweather;

import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.MaterialStability;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.TerrainDamageQueue;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazardRulesTest {
    @Test
    void materialStabilityProtectsStructuralStoneAndSolidGlass() {
        assertTrue(MaterialStability.canHailShatter(MaterialStability.THIN_GLASS_PANE));
        assertFalse(MaterialStability.canHailShatter(MaterialStability.SOLID_OR_TINTED_GLASS));
        assertFalse(MaterialStability.canHailShatter(MaterialStability.STONE_OR_BRICK));
        assertFalse(MaterialStability.canHailShatter(MaterialStability.METAL_OR_OBSIDIAN));
    }

    @Test
    void acidCorrosionEnforcesFivePercentSafeFloor() {
        assertTrue(MaterialStability.canCorrodeArmorSafely(0, 100));
        assertTrue(MaterialStability.canCorrodeArmorSafely(94, 100));
        assertFalse(MaterialStability.canCorrodeArmorSafely(95, 100));
        assertFalse(MaterialStability.canCorrodeArmorSafely(99, 100));
    }

    @Test
    void overheadShieldRequiresUpwardPitchAndWindBraceScalesCleanly() {
        assertTrue(MaterialStability.isBlockingOverheadHail(true, -45.0f));
        assertFalse(MaterialStability.isBlockingOverheadHail(true, 0.0f));
        assertFalse(MaterialStability.isBlockingOverheadHail(false, -80.0f));

        assertEquals(0.0, MaterialStability.windBraceScale(false, true, false));
        assertTrue(MaterialStability.windBraceScale(true, false, true) < 0.15);
    }

    @Test
    void hailSuspensionSyncsZeroDamageDuringFreezeWindow() {
        assertTrue(MaterialStability.isHailSuspendedPhase(50L, true));
        assertFalse(MaterialStability.isHailDamageTick(50L, true));
        assertFalse(MaterialStability.isHailSuspendedPhase(84L, true));
        assertTrue(MaterialStability.isHailDamageTick(84L, true));
    }

    @Test
    void terrainDamageQueueEnforcesPerTickBudget() {
        TerrainDamageQueue queue = new TerrainDamageQueue();
        AtomicInteger executed = new AtomicInteger();
        for (int i = 0; i < 40; i++) {
            assertTrue(queue.enqueue(executed::incrementAndGet));
        }
        assertEquals(10, queue.drainUpTo(10));
        assertEquals(10, executed.get());
        assertEquals(30, queue.size());
    }

    @Test
    void terrainDamageQueueRejectsNullAndCapsBacklog() {
        TerrainDamageQueue queue = new TerrainDamageQueue();
        assertFalse(queue.enqueue(null));
        for (int i = 0; i < 256; i++) {
            assertTrue(queue.enqueue(() -> {}));
        }
        assertFalse(queue.enqueue(() -> {}));
        assertEquals(256, queue.size());
    }
}
