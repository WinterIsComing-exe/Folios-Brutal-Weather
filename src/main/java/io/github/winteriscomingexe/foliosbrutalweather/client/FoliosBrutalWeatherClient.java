package io.github.winteriscomingexe.foliosbrutalweather.client;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import io.github.winteriscomingexe.foliosbrutalweather.client.command.FolioClientCommands;
import io.github.winteriscomingexe.foliosbrutalweather.client.debug.WeatherHudOverlay;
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
        NetworkBridge.setClientHandlers(ClientWeatherState::applySnapshot, ClientWeatherState::applyDelta);

        modEventBus.addListener(this::onClientSetup);
        modEventBus.addListener(this::onRegisterGuiLayers);

        NeoForge.EVENT_BUS.addListener(FolioClientCommands::onRegisterClientCommands);
        NeoForge.EVENT_BUS.addListener(this::onClientTickPost);
        NeoForge.EVENT_BUS.addListener(this::onClientLogout);
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        FoliosBrutalWeather.LOGGER.info("Folio's Brutal Weather client engine initialized.");
    }

    private void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(FoliosBrutalWeather.MODID, "debug_hud"),
                WeatherHudOverlay::render
        );
    }

    private void onClientTickPost(ClientTickEvent.Post event) {
        ClientWeatherState.onClientTick(Minecraft.getInstance());
    }

    private void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientWeatherState.flush();
    }
}
