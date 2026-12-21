package io.github.winteriscomingexe.foliosbrutalweather.client.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.audio.StormAudioEngine;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.WeatherRenderRouter;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * Client-only /fbwclient command tree (separate root avoids Brigadier collision with server /fbw).
 */
public final class FolioClientCommands {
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
}
