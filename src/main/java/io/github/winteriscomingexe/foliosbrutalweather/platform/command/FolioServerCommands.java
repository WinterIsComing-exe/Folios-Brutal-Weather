package io.github.winteriscomingexe.foliosbrutalweather.platform.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.definition.WeatherId;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.DimensionWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.EscalationModel;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.StormCore;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.WeatherPhase;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.network.NetworkBridge;
import io.github.winteriscomingexe.foliosbrutalweather.platform.persistence.WeatherSavedData;
import io.github.winteriscomingexe.foliosbrutalweather.platform.lightning.LightningServerEngine;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Authoritative server-side /fbw command tree (safe on dedicated servers).
 */
public final class FolioServerCommands {
    private static final String[] WEATHER_IDS = Arrays.stream(WeatherId.values()).map(WeatherId::id).toArray(String[]::new);
    private static final String[] PHASE_IDS = {"omen", "buildup", "crack", "rupture", "clearing"};
    private static final String[] BOLT_STYLES = Arrays.stream(BoltStyle.values()).map(BoltStyle::id).toArray(String[]::new);

    private FolioServerCommands() {
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("fbw")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[FBW] " + ModConstants.MOD_NAME + " v" + ModConstants.MOD_VERSION
                                            + " (schema v" + ModConstants.DATA_SCHEMA_VERSION + ") — storm and lightning engines online."
                            ), false);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("config")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[FBW Server] mode=" + GameplayConfig.ESCALATION_MODE.get()
                                                    + ", graceDays=" + GameplayConfig.STARTER_GRACE_DAYS.get()
                                                    + ", maxCores=" + GameplayConfig.MAX_CORES_PER_CLUSTER.get()
                                                    + ", terrainDamage=" + GameplayConfig.ALLOW_TERRAIN_DAMAGE.get()
                                                    + ", blocksSleep=" + GameplayConfig.VIOLENT_PEAK_BLOCKS_SLEEP.get()
                                    ), false);
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("spawn")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("weather", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(WEATHER_IDS, b))
                                        .executes(ctx -> spawnStorm(ctx.getSource(), StringArgumentType.getString(ctx, "weather"), 0.0, null))
                                        .then(Commands.argument("distance", DoubleArgumentType.doubleArg(0.0, 1200.0))
                                                .executes(ctx -> spawnStorm(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "weather"),
                                                        DoubleArgumentType.getDouble(ctx, "distance"),
                                                        null))
                                                .then(Commands.argument("phase", StringArgumentType.word())
                                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(PHASE_IDS, b))
                                                        .executes(ctx -> spawnStorm(
                                                                ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "weather"),
                                                                DoubleArgumentType.getDouble(ctx, "distance"),
                                                                StringArgumentType.getString(ctx, "phase")))))))
                        .then(Commands.literal("phase")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("phase", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(PHASE_IDS, b))
                                        .executes(ctx -> setPhase(ctx.getSource(), StringArgumentType.getString(ctx, "phase"))))
                                .then(Commands.literal("auto")
                                        .requires(src -> src.hasPermission(2))
                                        .executes(ctx -> setAutoPhase(ctx.getSource()))))
                        .then(Commands.literal("anomaly")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg(-1.0, 1.0))
                                        .executes(ctx -> setAnomaly(ctx.getSource(), DoubleArgumentType.getDouble(ctx, "value")))))
                        .then(Commands.literal("freeze")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(ctx -> setFrozen(ctx.getSource(), BoolArgumentType.getBool(ctx, "enabled")))))
                        .then(Commands.literal("signature")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> triggerSignature(ctx.getSource())))
                        .then(Commands.literal("strike")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> scheduleTestStrike(
                                        ctx.getSource(), 0.0, BoltStyle.GROUND_STRIKE, false))
                                .then(Commands.argument("offset", DoubleArgumentType.doubleArg(-64.0, 128.0))
                                        .then(Commands.argument("style", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(BOLT_STYLES, b))
                                                .then(Commands.argument("pre_echo", BoolArgumentType.bool())
                                                        .executes(ctx -> {
                                                            var style = BoltStyle.fromId(
                                                                    StringArgumentType.getString(ctx, "style"));
                                                            if (style.isEmpty()) {
                                                                ctx.getSource().sendFailure(Component.literal(
                                                                        "[FBW] Unknown bolt style."));
                                                                return 0;
                                                            }
                                                            return scheduleTestStrike(
                                                                    ctx.getSource(),
                                                                    DoubleArgumentType.getDouble(ctx, "offset"),
                                                                    style.get(),
                                                                    BoolArgumentType.getBool(ctx, "pre_echo"));
                                                        })))))
                        .then(Commands.literal("clear")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> clearAll(ctx.getSource(), true))
                                .then(Commands.literal("hard").executes(ctx -> clearAll(ctx.getSource(), false)))
                                .then(Commands.literal("smooth").executes(ctx -> clearAll(ctx.getSource(), true))))
                        .then(Commands.literal("forecast")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> showForecast(ctx.getSource())))
                        .then(Commands.literal("wave")
                                .requires(src -> src.hasPermission(2))
                                .then(Commands.literal("days")
                                        .then(Commands.argument("days", IntegerArgumentType.integer(0, 1000))
                                                .executes(ctx -> setDays(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "days")))))
                                .then(Commands.literal("reset").executes(ctx -> resetWave(ctx.getSource()))))
                        .then(Commands.literal("profile")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> showProfile(ctx.getSource())))
        );
    }

    private static int scheduleTestStrike(CommandSourceStack src, double offset, BoltStyle style, boolean preEcho) {
        ServerLevel level = src.getServer().overworld();
        Vec3 pos = src.getPosition();
        long seed = WeatherSavedData.get(level).state().nextRandom().nextLong();
        LightningServerEngine.scheduleStrike(
                level, pos.x, pos.y + offset, pos.z, style,
                preEcho, false, GameplayConfig.STRIKE_TELEGRAPH_TICKS.get(),
                420.0, seed
        );
        src.sendSuccess(() -> Component.literal(
                "[FBW] Scheduled a telegraphed " + style.id() + " strike" + (preEcho ? " with pre-echo" : "") + "."
        ), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int spawnStorm(CommandSourceStack src, String weatherArg, double distance, String phaseArg) {
        var weatherOpt = WeatherId.fromId(weatherArg);
        if (weatherOpt.isEmpty()) {
            src.sendFailure(Component.literal("[FBW] Unknown weather id: " + weatherArg));
            return 0;
        }
        WeatherPhase phase = null;
        if (phaseArg != null) {
            var opt = WeatherPhase.fromId(phaseArg);
            if (opt.isEmpty() || opt.get() == WeatherPhase.EXPIRED) {
                src.sendFailure(Component.literal("[FBW] Invalid phase: " + phaseArg));
                return 0;
            }
            phase = opt.get();
        }
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        DimensionWeatherState state = data.state();
        Vec3 pos = src.getPosition();
        double heading = state.nextRandom().nextDouble() * Math.PI * 2.0;
        long now = level.getGameTime();

        StormCore spawned = state.spawnCoreUpwind(weatherOpt.get(), pos.x, pos.z, distance, heading, now, phase);
        NetworkBridge.broadcastCoreUpsert(level, now, spawned);
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal(
                "[FBW] Spawned #" + spawned.coreId() + " " + spawned.weatherId().id()
                        + " dist=" + (int) distance + "m"
                        + (spawned.signatureMoment() ? " [SIGNATURE]" : "")
        ), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setPhase(CommandSourceStack src, String phaseArg) {
        var opt = WeatherPhase.fromId(phaseArg);
        if (opt.isEmpty() || opt.get() == WeatherPhase.EXPIRED) {
            src.sendFailure(Component.literal("[FBW] Invalid phase: " + phaseArg));
            return 0;
        }

        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        Vec3 pos = src.getPosition();
        long now = level.getGameTime();
        StormCore nearest = data.state().findNearestCore(pos.x, pos.z, now);
        if (nearest == null) {
            src.sendFailure(Component.literal("[FBW] No active storm cores."));
            return 0;
        }
        StormCore updated = nearest.withPhaseOverride(opt.get(), now);
        data.state().replaceNearestCore(pos.x, pos.z, now, updated);
        NetworkBridge.broadcastCoreUpsert(level, now, updated);
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Core #" + updated.coreId() + " -> phase " + opt.get().id()), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setAutoPhase(CommandSourceStack src) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        Vec3 pos = src.getPosition();
        long now = level.getGameTime();
        StormCore nearest = data.state().findNearestCore(pos.x, pos.z, now);
        if (nearest == null) {
            src.sendFailure(Component.literal("[FBW] No active storm cores."));
            return 0;
        }
        StormCore updated = nearest.withAutoPhase();
        data.state().replaceNearestCore(pos.x, pos.z, now, updated);
        NetworkBridge.broadcastCoreUpsert(level, now, updated);
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Core #" + updated.coreId() + " restored to automatic phase."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setAnomaly(CommandSourceStack src, double val) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        Vec3 pos = src.getPosition();
        long now = level.getGameTime();
        StormCore nearest = data.state().findNearestCore(pos.x, pos.z, now);
        if (nearest == null) {
            src.sendFailure(Component.literal("[FBW] No active storm cores."));
            return 0;
        }
        StormCore updated = nearest.withAnomalyOverride(val);
        data.state().replaceNearestCore(pos.x, pos.z, now, updated);
        NetworkBridge.broadcastCoreUpsert(level, now, updated);
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Core #" + updated.coreId() + " anomalyOverride=" + val), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setFrozen(CommandSourceStack src, boolean freeze) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        Vec3 pos = src.getPosition();
        long now = level.getGameTime();
        StormCore nearest = data.state().findNearestCore(pos.x, pos.z, now);
        if (nearest == null) {
            src.sendFailure(Component.literal("[FBW] No active storm cores."));
            return 0;
        }
        StormCore updated = nearest.withFrozen(freeze, now);
        data.state().replaceNearestCore(pos.x, pos.z, now, updated);
        NetworkBridge.broadcastCoreUpsert(level, now, updated);
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Core #" + updated.coreId() + " frozen=" + freeze), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int triggerSignature(CommandSourceStack src) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        Vec3 pos = src.getPosition();
        long now = level.getGameTime();
        StormCore nearest = data.state().findNearestCore(pos.x, pos.z, now);
        if (nearest != null) {
            StormCore updated = nearest.withSignatureMoment(true);
            data.state().replaceNearestCore(pos.x, pos.z, now, updated);
            NetworkBridge.broadcastCoreUpsert(level, now, updated);
            data.flushDirtyFlag();
            src.sendSuccess(() -> Component.literal("[FBW] Forced SIGNATURE on core #" + updated.coreId()), true);
        } else {
            data.state().setForceNextSignature(true);
            src.sendSuccess(() -> Component.literal("[FBW] Next spawned core will force SIGNATURE."), true);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int clearAll(CommandSourceStack src, boolean smooth) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        long now = level.getGameTime();
        data.state().clearAll(smooth, now);
        NetworkBridge.broadcastFullSnapshot(level, WeatherServerManager.buildSnapshot(level, data.state()));
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Cleared active storm cores (" + (smooth ? "smooth" : "hard") + ")."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int showForecast(CommandSourceStack src) {
        ServerLevel level = src.getServer().overworld();
        DimensionWeatherState state = WeatherSavedData.get(level).state();
        state.getForecastQueue().ensureFilled(state.nextRandom(), state.getCurrentTier(),
                state.getCalmWindowRemainingTicks() > 0L,
                WeatherServerManager.resolveBiomeCategory(level, net.minecraft.core.BlockPos.containing(src.getPosition())));
        String upcoming = state.getForecastQueue().view().stream().map(WeatherId::id).collect(Collectors.joining(" -> "));
        src.sendSuccess(() -> Component.literal(
                "[FBW Forecast] Tier=" + state.getCurrentTier()
                        + ", CalmRem=" + (state.getCalmWindowRemainingTicks() / 20L) + "s"
                        + ", Queue=[" + upcoming + "]"
        ), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setDays(CommandSourceStack src, int days) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        data.state().setActiveAccumulatedTicks(days * EscalationModel.TICKS_PER_ACTIVE_DAY);
        data.state().advanceClock(GameplayConfig.STARTER_GRACE_DAYS.get(), GameplayConfig.ESCALATION_MODE.get(), GameplayConfig.LOCKED_TIER.get());
        NetworkBridge.broadcastFullSnapshot(level, WeatherServerManager.buildSnapshot(level, data.state()));
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Set activeDays=" + days + " (tier=" + data.state().getCurrentTier() + ")"), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int resetWave(CommandSourceStack src) {
        ServerLevel level = src.getServer().overworld();
        WeatherSavedData data = WeatherSavedData.get(level);
        data.state().resetProgression();
        NetworkBridge.broadcastFullSnapshot(level, WeatherServerManager.buildSnapshot(level, data.state()));
        data.flushDirtyFlag();
        src.sendSuccess(() -> Component.literal("[FBW] Reset progression wave to Day 0 / Grace."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int showProfile(CommandSourceStack src) {
        ServerLevel level = src.getServer().overworld();
        DimensionWeatherState state = WeatherSavedData.get(level).state();
        long days = state.getActiveAccumulatedTicks() / EscalationModel.TICKS_PER_ACTIVE_DAY;
        src.sendSuccess(() -> Component.literal(
                "[FBW Profile] activeCores=" + state.getActiveCores().size()
                        + ", tier=" + state.getCurrentTier()
                        + ", activeDays=" + days
                        + ", shelterCache=" + ShelterEvaluator.cacheSize()
                        + ", rainMirror=" + state.getLastVanillaMirrorRain()
                        + ", thunderMirror=" + state.getLastVanillaMirrorThunder()
        ), false);
        return Command.SINGLE_SUCCESS;
    }
}
