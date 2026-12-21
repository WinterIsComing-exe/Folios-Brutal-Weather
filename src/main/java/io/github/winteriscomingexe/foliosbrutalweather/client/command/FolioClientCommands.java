package io.github.winteriscomingexe.foliosbrutalweather.client.command;

import com.mojang.brigadier.Command;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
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
        );
    }
}
