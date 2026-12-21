package io.github.winteriscomingexe.foliosbrutalweather.core.hazard;

/**
 * Common-sense shelter classification shared by hazards, audio muffling, and flash attenuation.
 */
public enum ShelterState {
    EXPOSED(false, false, false),
    CANOPY_SOFT(false, false, false),
    OVERHANG_PARTIAL(false, false, false),
    ROOFED_GLASS(true, false, false),
    ROOFED_SOLID(true, false, true),
    CAVE_MOUTH(true, false, false),
    DEEP_UNDERGROUND(true, true, true),
    SUBMERGED_WATER(true, false, true);

    private final boolean dryFromVerticalRain;
    private final boolean deepIndoor;
    private final boolean blocksSkyFlash;

    ShelterState(boolean dryFromVerticalRain, boolean deepIndoor, boolean blocksSkyFlash) {
        this.dryFromVerticalRain = dryFromVerticalRain;
        this.deepIndoor = deepIndoor;
        this.blocksSkyFlash = blocksSkyFlash;
    }

    public boolean isDryFromVerticalRain() { return dryFromVerticalRain; }
    public boolean isDeepIndoor() { return deepIndoor; }
    public boolean blocksSkyFlash() { return blocksSkyFlash; }
}
