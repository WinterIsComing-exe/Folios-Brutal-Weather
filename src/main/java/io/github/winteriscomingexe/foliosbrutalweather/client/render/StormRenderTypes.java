package io.github.winteriscomingexe.foliosbrutalweather.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/**
 * Custom alpha-blended POSITION_COLOR RenderType for dark storm anvil skirts and precipitation streaks.
 * Fixes additive RenderType.lightning() turning dark storm walls into pale glowing haze!
 */
public final class StormRenderTypes extends RenderType {
    private StormRenderTypes(
            String name, VertexFormat fmt, VertexFormat.Mode mode, int bufSize,
            boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear
    ) {
        super(name, fmt, mode, bufSize, affectsCrumbling, sortOnUpload, setup, clear);
    }

    public static final RenderType STORM_TRANSLUCENT = RenderType.create(
            "fbw_storm_translucent",
            DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false)
    );
}
