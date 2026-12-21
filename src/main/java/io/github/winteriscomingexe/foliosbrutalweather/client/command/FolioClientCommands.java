package io.github.winteriscomingexe.foliosbrutalweather.client.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.audio.StormAudioEngine;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning.BoltPool;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.FlashController;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.core.lightning.BoltStyle;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.Arrays;
import java.util.Random;

/**
 * Client-only /fbwclient command tree (separate root avoids Brigadier collision with server /fbw).
 */
public final class FolioClientCommands {
    private static final String[] BOLT_STYLES = Arrays.stream(BoltStyle.values())
            .map(BoltStyle::id)
            .toArray(String[]::new);

    private FolioClientCommands() {
    }

    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("fbwclient")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[FBW Client] preset=" + ClientVisualConfig.QUALITY_PRESET.get()
                                            + ", forceSafe=" + ClientVisualConfig.FORCE_SAFE_PIPELINE.get()
                                            + ", flash=" + ClientVisualConfig.FLASH_INTENSITY.get()
                                            + ", noFlash=" + ClientVisualConfig.NO_FLASH_MODE.get()
                                            + ", shake=" + ClientVisualConfig.CAMERA_SHAKE_SCALE.get()
                                            + ", volume=" + ClientVisualConfig.WEATHER_VOLUME.get()
                            ), false);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("hud")
                                .executes(ctx -> {
                                    boolean shown = ClientWeatherState.toggleHud();
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[FBW Client] Telemetry HUD " + (shown ? "ON" : "OFF")
                                    ), false);
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("flash")
                                .executes(ctx -> {
                                    var mc = net.minecraft.client.Minecraft.getInstance();
                                    if (mc.level == null) {
                                        ctx.getSource().sendFailure(Component.literal("[FBW Client] Join a world first."));
                                        return 0;
                                    }
                                    FlashController.trigger(1.0f, 0xF4F7FF, mc.level.getGameTime());
                                    ctx.getSource().sendSuccess(
                                            () -> Component.literal("[FBW Client] Flash test triggered."), false);
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("bolts")
                                .executes(ctx -> {
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[FBW Client] Active bolts: " + BoltPool.activeBoltCount()), false);
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, BoltPool.MAX_BOLTS))
                                        .then(Commands.argument("style", StringArgumentType.word())
                                                .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                                        java.util.stream.Stream.concat(
                                                                Arrays.stream(BOLT_STYLES), java.util.stream.Stream.of("all")),
                                                        b))
                                                .executes(ctx -> spawnTestBolts(
                                                        ctx.getSource(),
                                                        IntegerArgumentType.getInteger(ctx, "count"),
                                                        StringArgumentType.getString(ctx, "style"))))))
                        .then(Commands.literal("diag")
                                .executes(ctx -> {
                                    boolean hasIris = ModList.get().isLoaded("iris");
                                    boolean hasSodium = ModList.get().isLoaded("sodium");
                                    boolean hasDh = ModList.get().isLoaded("distanthorizons");
                                    boolean hasSoundPhys = ModList.get().isLoaded("sound_physics_remastered");
                                    boolean hasParticleRain = ModList.get().isLoaded("particlerain");
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[FBW Diag] v" + ModConstants.MOD_VERSION
                                                    + " | preset=" + ClientVisualConfig.QUALITY_PRESET.get()
                                                    + " | cores=" + ClientWeatherState.activeCoreCount()
                                                    + " | shelter=" + ClientWeatherState.localShelter().name()
                                                    + " | compat=[iris=" + hasIris
                                                    + ", sodium=" + hasSodium
                                                    + ", dh=" + hasDh
                                                    + ", soundPhys=" + hasSoundPhys
                                                    + ", particleRain=" + hasParticleRain + "]"
                                    ), false);
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("freeze")
                                .executes(ctx -> {
                                    MediumTimeController.triggerManualFreeze(48);
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[FBW Client] Medium suspension triggered for 48 ticks."
                                    ), false);
                                    return Command.SINGLE_SUCCESS;
                                })
                                .then(Commands.argument("ticks", IntegerArgumentType.integer(20, 120))
                                        .executes(ctx -> {
                                            int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
                                            MediumTimeController.triggerManualFreeze(ticks);
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "[FBW Client] Medium suspension triggered for " + ticks + " ticks."
                                            ), false);
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("audio")
                                .then(Commands.literal("close")
                                        .executes(ctx -> {
                                            StormAudioEngine.playTestClip(net.minecraft.client.Minecraft.getInstance(), "close");
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Queued close thunder test."), false);
                                            return Command.SINGLE_SUCCESS;
                                        }))
                                .then(Commands.literal("far")
                                        .executes(ctx -> {
                                            StormAudioEngine.playTestClip(net.minecraft.client.Minecraft.getInstance(), "far");
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Queued far thunder test."), false);
                                            return Command.SINGLE_SUCCESS;
                                        }))
                                .then(Commands.literal("pre_echo")
                                        .executes(ctx -> {
                                            StormAudioEngine.playTestClip(net.minecraft.client.Minecraft.getInstance(), "pre_echo");
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Queued pre-echo thunder test."), false);
                                            return Command.SINGLE_SUCCESS;
                                        })))
                        .then(Commands.literal("pipeline")
                                .then(Commands.literal("standard")
                                        .executes(ctx -> {
                                            WeatherRenderRouter.setForcedMode(WeatherRenderRouter.ForcedMode.STANDARD);
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Render pipeline override: STANDARD"), false);
                                            return Command.SINGLE_SUCCESS;
                                        }))
                                .then(Commands.literal("fabulous")
                                        .executes(ctx -> {
                                            WeatherRenderRouter.setForcedMode(WeatherRenderRouter.ForcedMode.FABULOUS);
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Render pipeline override: FABULOUS"), false);
                                            return Command.SINGLE_SUCCESS;
                                        }))
                                .then(Commands.literal("iris")
                                        .executes(ctx -> {
                                            WeatherRenderRouter.setForcedMode(WeatherRenderRouter.ForcedMode.IRIS_SIM);
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Render pipeline override: IRIS_SIM"), false);
                                            return Command.SINGLE_SUCCESS;
                                        }))
                                .then(Commands.literal("safe")
                                        .executes(ctx -> {
                                            WeatherRenderRouter.setForcedMode(WeatherRenderRouter.ForcedMode.SAFE);
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Render pipeline override: SAFE"), false);
                                            return Command.SINGLE_SUCCESS;
                                        }))
                                .then(Commands.literal("auto")
                                        .executes(ctx -> {
                                            WeatherRenderRouter.setForcedMode(WeatherRenderRouter.ForcedMode.AUTO);
                                            ctx.getSource().sendSuccess(() -> Component.literal("[FBW Client] Render pipeline override: AUTO"), false);
                                            return Command.SINGLE_SUCCESS;
                                        })))
        );
    }

    private static int spawnTestBolts(
            net.minecraft.commands.CommandSourceStack source, int count, String styleArg
    ) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            source.sendFailure(Component.literal("[FBW Client] Join a world first."));
            return 0;
        }
        boolean all = styleArg.equalsIgnoreCase("all");
        var selected = BoltStyle.fromId(styleArg);
        if (!all && selected.isEmpty()) {
            source.sendFailure(Component.literal("[FBW Client] Unknown bolt style: " + styleArg));
            return 0;
        }

        Random random = new Random(mc.level.getGameTime() ^ mc.player.getUUID().getLeastSignificantBits());
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double distance = 18.0 + random.nextDouble() * 76.0;
            double x = mc.player.getX() + Math.cos(angle) * distance;
            double z = mc.player.getZ() + Math.sin(angle) * distance;
            double y = mc.player.getY() + 16.0 + random.nextDouble() * 54.0;
            BoltStyle style = all ? BoltStyle.values()[i % BoltStyle.values().length] : selected.get();
            int core = style == BoltStyle.ION_WEB ? 0xB8F4FF : 0xF4F7FF;
            int halo = style == BoltStyle.ION_WEB ? 0x55CFFF : 0x7C91FF;
            BoltPool.spawnBolt(style, x, y, z, 28.0f, (float) distance, 60,
                    false, core, halo, 1.0f, random.nextLong(), true);
        }
        source.sendSuccess(() -> Component.literal(
                "[FBW Client] Spawned " + count + " test bolt(s), style=" + styleArg + "."), false);
        return Command.SINGLE_SUCCESS;
    }
}
