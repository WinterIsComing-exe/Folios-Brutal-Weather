package io.github.winteriscomingexe.foliosbrutalweather.platform.weather;

import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.MaterialStability;
import io.github.winteriscomingexe.foliosbrutalweather.core.hazard.ShelterState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.List;

/**
 * Dedicated Sulfuric / Acid Squall module:
 * - Zero stone/obsidian melting (Law 1 common sense!)
 * - Damages exposed monsters right alongside careless players (Law 6 Hide vs Brave It!)
 * - Submerged head cleanly dilutes surface acid; bosses & golems stay immune to rain cheese
 * - Worn-armor durability stops safely at 5% floor; Netherite resists heavily (Law 5!)
 */
public final class AcidRainBehavior {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private AcidRainBehavior() {
    }

    public static void onLevelTickPost(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) {
            return;
        }
        long now = level.getGameTime();
        if (now % 20L != 0L || level.players().isEmpty()) return;

        DimensionWeatherState state = WeatherSavedData.get(level).state();
        if (state.getActiveCores().isEmpty()) return;

        for (ServerPlayer player : level.players()) {
            CoreSample sample = DimensionWeatherState.evaluateFromCores(
                    state.getActiveCores(), player.getX(), player.getY(), player.getZ(), now,
                    WeatherServerManager.resolveBiomeCategory(level, player.blockPosition())
            );
            boolean activeAcid = sample.dominantWeather() == WeatherId.ACID_SQUALL
                    || "corrosive_tempest".equals(sample.synergyId());
            if (!activeAcid || sample.inEye() || sample.intensity() < 0.35) continue;

            if (!player.isCreative() && !player.isSpectator() && !WeatherServerManager.isInHazardGrace(player, now)) {
                ShelterState shelter = ShelterEvaluator.evaluate(level, player);
                if (!shelter.isDryFromVerticalRain() && shelter != ShelterState.SUBMERGED_WATER) {
                    applyPlayerAcid(level, player, shelter, sample);
                }
            }

            AABB box = player.getBoundingBox().inflate(40.0, 14.0, 40.0);
            List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, box);
            for (LivingEntity entity : nearby) {
                if (entity == player || entity instanceof ServerPlayer) continue;
                if (entity instanceof EnderDragon || entity instanceof WitherBoss
                        || entity instanceof Warden || entity instanceof IronGolem) {
                    continue;
                }
                if (entity instanceof Animal && !GameplayConfig.ACID_TARGETS_ANIMALS.get()) {
                    continue;
                }
                if (!(entity instanceof Monster) && !(entity instanceof Animal)) continue;
                if (((entity.getId() + (now / 20L)) & 1L) != 0L) continue;

                ShelterState shelter = ShelterEvaluator.evaluate(level, entity);
                if (shelter.isDryFromVerticalRain() || shelter == ShelterState.SUBMERGED_WATER) continue;
                float damage = (entity instanceof Monster ? 1.5f : 1.0f) * (float) sample.intensity();
                entity.hurt(level.damageSources().source(ModDamageTypes.ACID_RAIN), damage);
            }
        }
    }

    private static void applyPlayerAcid(ServerLevel level, ServerPlayer player, ShelterState shelter, CoreSample sample) {
        double canopyFactor = shelter == ShelterState.CANOPY_SOFT ? 0.55 : 1.0;
        double anomalyBoost = sample.anomalyFactor() >= 0.70 ? 1.35 : 1.0;
        float damage = (float) Math.min(2.5, 1.25 * sample.intensity() * canopyFactor * anomalyBoost);

        int netheritePieces = countNetheritePieces(player);
        damage *= (1.0f - Math.min(0.55f, netheritePieces * 0.14f));
        player.hurt(level.damageSources().source(ModDamageTypes.ACID_RAIN), Math.max(0.4f, damage));

        if (!GameplayConfig.ACID_ARMOR_WEAR.get() || level.getGameTime() % 80L != 0L) return;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty() || !stack.isDamageableItem() || isNetheriteArmor(stack)) continue;
            if (!MaterialStability.canCorrodeArmorSafely(stack.getDamageValue(), stack.getMaxDamage())) continue;
            stack.hurtAndBreak(1, level, player, item -> {});
        }
    }

    private static int countNetheritePieces(ServerPlayer player) {
        int count = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (isNetheriteArmor(player.getItemBySlot(slot))) count++;
        }
        return count;
    }

    private static boolean isNetheriteArmor(ItemStack stack) {
        return stack.is(Items.NETHERITE_HELMET)
                || stack.is(Items.NETHERITE_CHESTPLATE)
                || stack.is(Items.NETHERITE_LEGGINGS)
                || stack.is(Items.NETHERITE_BOOTS);
    }
}
