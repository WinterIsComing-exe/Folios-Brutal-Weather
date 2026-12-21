package io.github.winteriscomingexe.foliosbrutalweather.client.render;

import io.github.winteriscomingexe.foliosbrutalweather.client.compat.IrisRenderBridge;
import io.github.winteriscomingexe.foliosbrutalweather.platform.config.ClientVisualConfig;
import net.minecraft.client.Minecraft;

/**
 * Resolves the live rendering pipeline across Vanilla/Sodium, Fabulous!, Iris, and Safe Override.
 */
public final class WeatherRenderRouter {
    public enum PipelineMode {
        STANDARD,
        FABULOUS_AWARE,
        IRIS_ACTIVE,
        SAFE_OVERRIDE
    }

    public enum ForcedMode {
        AUTO,
        STANDARD,
        FABULOUS,
        IRIS_SIM,
        SAFE
    }

    private static ForcedMode forcedMode = ForcedMode.AUTO;

    private WeatherRenderRouter() {
    }

    public static void setForcedMode(ForcedMode mode) {
        forcedMode = mode != null ? mode : ForcedMode.AUTO;
        IrisRenderBridge.invalidate();
    }

    public static ForcedMode forcedMode() {
        return forcedMode;
    }

    public static PipelineMode resolve(Minecraft mc) {
        if (ClientVisualConfig.FORCE_SAFE_PIPELINE.get() || forcedMode == ForcedMode.SAFE) {
            return PipelineMode.SAFE_OVERRIDE;
        }
        if (forcedMode == ForcedMode.IRIS_SIM) {
            return PipelineMode.IRIS_ACTIVE;
        }
        if (forcedMode == ForcedMode.FABULOUS) {
            return PipelineMode.FABULOUS_AWARE;
        }
        if (forcedMode == ForcedMode.STANDARD) {
            return PipelineMode.STANDARD;
        }
        long tick = mc.level != null ? mc.level.getGameTime() : 0L;
        if (IrisRenderBridge.isShaderPackActive(tick)) {
            return PipelineMode.IRIS_ACTIVE;
        }
        if (Minecraft.useShaderTransparency()) {
            return PipelineMode.FABULOUS_AWARE;
        }
        return PipelineMode.STANDARD;
    }
}
