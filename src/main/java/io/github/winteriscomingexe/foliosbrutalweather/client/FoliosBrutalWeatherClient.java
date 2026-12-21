package io.github.winteriscomingexe.foliosbrutalweather.client;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import io.github.winteriscomingexe.foliosbrutalweather.client.compat.IonItemVisuals;
import io.github.winteriscomingexe.foliosbrutalweather.client.compat.IrisRenderBridge;
import io.github.winteriscomingexe.foliosbrutalweather.client.command.FolioClientCommands;
import io.github.winteriscomingexe.foliosbrutalweather.client.debug.WeatherHudOverlay;
import io.github.winteriscomingexe.foliosbrutalweather.client.audio.StormAudioEngine;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere.BrutalClientEffects;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere.SkyFogModifier;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.atmosphere.StormVeilRenderer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning.BoltPool;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.lightning.LightningRenderer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.FlashController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.MediumTimeController;
import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.platform.network.NetworkBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Physical client-only entry point. Never loaded on dedicated servers.
 */
@Mod(value = FoliosBrutalWeather.MODID, dist = Dist.CLIENT)
public class FoliosBrutalWeatherClient {
    public FoliosBrutalWeatherClient(IEventBus modEventBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        NetworkBridge.setClientHandlers(
                ClientWeatherState::applySnapshot,
                ClientWeatherState::applyDelta,
                LightningRenderer::handleTelegraph,
                LightningRenderer::handleImpact
        );

        modEventBus.addListener(this::onClientSetup);
        modEventBus.addListener(this::onRegisterGuiLayers);

        NeoForge.EVENT_BUS.addListener(FolioClientCommands::onRegisterClientCommands);
        NeoForge.EVENT_BUS.addListener(this::onClientTickPost);
        NeoForge.EVENT_BUS.addListener(this::onClientLogout);
        NeoForge.EVENT_BUS.addListener(LightningRenderer::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(SkyFogModifier::onComputeFogColor);
        NeoForge.EVENT_BUS.addListener(SkyFogModifier::onRenderFog);
        NeoForge.EVENT_BUS.addListener(BrutalClientEffects::onComputeCameraAngles);
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        BoltPool.warmUp();
        event.enqueueWork(IonItemVisuals::register);
        FoliosBrutalWeather.LOGGER.info("Folio's Brutal Weather client engine initialized.");
    }

    private void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(FoliosBrutalWeather.MODID, "debug_hud"),
                WeatherHudOverlay::render
        );
    }

    private void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientWeatherState.onClientTick(mc);
        if (mc.level != null && !mc.isPaused()) {
            MediumTimeController.tick(ClientWeatherState.currentTarget(), mc.level.getGameTime());
            FlashController.tickDecay(1.0f);
            StormAudioEngine.tick(mc);
            StormVeilRenderer.tickClientParticles(mc);
            BrutalClientEffects.tick(mc);
        }
    }

    private void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientWeatherState.flush();
        BoltPool.reset();
        FlashController.reset();
        MediumTimeController.reset();
        StormAudioEngine.reset();
        LightningRenderer.reset();
        IrisRenderBridge.invalidate();
    }
}
