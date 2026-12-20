package io.github.winteriscomingexe.foliosbrutalweather.client;

import io.github.winteriscomingexe.foliosbrutalweather.FoliosBrutalWeather;
import io.github.winteriscomingexe.foliosbrutalweather.client.command.FolioClientCommands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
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
        modEventBus.addListener(this::onClientSetup);
        NeoForge.EVENT_BUS.addListener(FolioClientCommands::onRegisterClientCommands);
    }

    private void onClientSetup(FMLClientSetupEvent event) {
        FoliosBrutalWeather.LOGGER.info("Folio's Brutal Weather client initialized.");
    }
}
