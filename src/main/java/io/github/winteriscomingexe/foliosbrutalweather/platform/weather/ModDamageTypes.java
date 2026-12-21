package io.github.winteriscomingexe.foliosbrutalweather.platform.weather;

import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;

/**
 * Custom brutal weather damage type keys backed by data/foliosbrutalweather/damage_type/*.json.
 */
public final class ModDamageTypes {
    public static final ResourceKey<DamageType> ACID_RAIN = create("acid_rain");
    public static final ResourceKey<DamageType> HAILSTONE = create("hailstone");
    public static final ResourceKey<DamageType> ASH_CHOKE = create("ash_choke");
    public static final ResourceKey<DamageType> ION_ARC = create("ion_arc");

    private ModDamageTypes() {
    }

    private static ResourceKey<DamageType> create(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(ModConstants.MOD_ID, name));
    }
}
