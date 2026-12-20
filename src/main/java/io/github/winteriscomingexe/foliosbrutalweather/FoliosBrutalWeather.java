package io.github.winteriscomingexe.foliosbrutalweather;

import com.mojang.logging.LogUtils;
import io.github.winteriscomingexe.foliosbrutalweather.core.ModConstants;
import io.github.winteriscomingexe.foliosbrutalweather.platform.command.FolioServerCommands;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.GameplayConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Main NeoForge 1.21.1 bootstrap. Wires buses and configs only; zero weather logic lives here.
 */
@Mod(FoliosBrutalWeather.MODID)
public class FoliosBrutalWeather {
    public static final String MODID = ModConstants.MOD_ID;
    public static final Logger LOGGER = LogUtils.getLogger();

    public FoliosBrutalWeather(IEventBus modEventBus, ModContainer modContainer) {
        // Explicit SERVER + CLIENT split (never COMMON) so multiplayer rules always sync cleanly.
        modContainer.registerConfig(ModConfig.Type.SERVER, GameplayConfig.SPEC);
        modContainer.registerConfig(ModConfig.Type.CLIENT, ClientVisualConfig.SPEC);

        // Explicit listener registration avoids annotation-bus drift across 21.1.x patch releases.
        modEventBus.addListener(this::onCommonSetup);
        modEventBus.addListener(this::onConfigLoading);
        modEventBus.addListener(this::onConfigReloading);

        NeoForge.EVENT_BUS.addListener(FolioServerCommands::onRegisterCommands);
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
            LOGGER.info("Reloaded server gameplay configuration for {}", MODID);
        } else if (event.getConfig().getSpec() == ClientVisualConfig.SPEC) {
            ClientVisualConfig.validateAndLog();
            LOGGER.info("Reloaded client visual configuration for {}", MODID);
        }
    }
}
