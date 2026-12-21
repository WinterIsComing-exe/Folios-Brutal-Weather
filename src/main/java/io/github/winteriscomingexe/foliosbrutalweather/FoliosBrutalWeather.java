package io.github.winteriscomingexe.foliosbrutalweather;

import com.mojang.logging.LogUtils;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.platform.command.FolioServerCommands;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.ShelterEvaluator;
import io.github.winteriscomingexe.foliosbrutalweather.platform.events.WeatherServerManager;
import io.github.winteriscomingexe.foliosbrutalweather.platform.network.NetworkBridge;
import io.github.winteriscomingexe.foliosbrutalweather.platform.lightning.LightningServerEngine;
import io.github.winteriscomingexe.foliosbrutalweather.platform.weather.ThermalHeatCache;
import io.github.winteriscomingexe.foliosbrutalweather.platform.weather.VanillaOverhaulServerHandler;
import io.github.winteriscomingexe.foliosbrutalweather.platform.weather.AcidRainBehavior;
import io.github.winteriscomingexe.foliosbrutalweather.platform.weather.BrutalWeathersServerHandler;
import io.github.winteriscomingexe.foliosbrutalweather.platform.weather.IonStormBehavior;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

/**
 * Main NeoForge 1.21.1 bootstrap. Wires buses, configs, networking, and lifecycle hooks only.
 */
@Mod(FoliosBrutalWeather.MODID)
public class FoliosBrutalWeather {
    public static final String MODID = ModConstants.MOD_ID;
    public static final Logger LOGGER = LogUtils.getLogger();

    public FoliosBrutalWeather(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.SERVER, GameplayConfig.SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientVisualConfig.SPEC);

        // Mod event bus
        modEventBus.addListener(this::onCommonSetup);
        modEventBus.addListener(this::onConfigLoading);
        modEventBus.addListener(this::onConfigReloading);
        modEventBus.addListener(NetworkBridge::onRegisterPayloads);

        // Game event bus
        NeoForge.EVENT_BUS.addListener(FolioServerCommands::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onPlayerRespawn);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onCanPlayerSleep);
        NeoForge.EVENT_BUS.addListener(WeatherServerManager::onServerStopped);
        NeoForge.EVENT_BUS.addListener(LightningServerEngine::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(LightningServerEngine::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(LightningServerEngine::onServerStopped);
        NeoForge.EVENT_BUS.addListener(VanillaOverhaulServerHandler::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(VanillaOverhaulServerHandler::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(VanillaOverhaulServerHandler::onServerStopped);
        NeoForge.EVENT_BUS.addListener(AcidRainBehavior::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(IonStormBehavior::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(IonStormBehavior::onServerStopped);
        NeoForge.EVENT_BUS.addListener(BrutalWeathersServerHandler::onLevelTickPost);
        NeoForge.EVENT_BUS.addListener(BrutalWeathersServerHandler::onServerStopped);

        NeoForge.EVENT_BUS.addListener(ShelterEvaluator::onBlockBreak);
        NeoForge.EVENT_BUS.addListener(ShelterEvaluator::onBlockPlace);
        NeoForge.EVENT_BUS.addListener(ShelterEvaluator::onPlayerLogout);
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("{} v{} initialized (schema v{})",
                ModConstants.MOD_NAME, ModConstants.MOD_VERSION, ModConstants.DATA_SCHEMA_VERSION);
    }

    private void onConfigLoading(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == GameplayConfig.SPEC) {
            GameplayConfig.validateAndLog();
        } else if (event.getConfig().getSpec() == ClientVisualConfig.SPEC) {
            ClientVisualConfig.validateAndLog();
        }
    }

    private void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == GameplayConfig.SPEC) {
            GameplayConfig.validateAndLog();
            WeatherServerManager.onConfigReloaded(ServerLifecycleHooks.getCurrentServer());
            LOGGER.info("Reloaded and resynced server gameplay configuration for {}", MODID);
        } else if (event.getConfig().getSpec() == ClientVisualConfig.SPEC) {
            ClientVisualConfig.validateAndLog();
            LOGGER.info("Reloaded client visual configuration for {}", MODID);
        }
    }
}
