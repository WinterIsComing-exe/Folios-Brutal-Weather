package io.github.winteriscomingexe.foliosbrutalweather.client.debug;

import io.github.winteriscomingexe.foliosbrutalweather.client.state.ClientWeatherState;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.EdgeOverlayRenderer;
import io.github.winteriscomingexe.foliosbrutalweather.client.render.screen.FlashController;
import io.github.winteriscomingexe.foliosbrutalweather.core.state.CoreSample;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/**
 * Lightweight toggleable telemetry overlay (/fbwclient hud) for rapid GitHub Actions testing.
 */
public final class WeatherHudOverlay {
    private WeatherHudOverlay() {
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null && !mc.options.hideGui
                && ClientWeatherState.isDebugHudVisible()) {
            Font font = mc.font;
            CoreSample sample = ClientWeatherState.currentTarget();
            double windSpeed = Math.hypot(ClientWeatherState.smoothWindX(), ClientWeatherState.smoothWindZ());
            String distText = Double.isFinite(sample.distToCoreCenter())
                    ? String.format(Locale.ROOT, "%.0fm", sample.distToCoreCenter())
                    : "none";

            String[] lines = {
                    "FBW Telemetry  |  Tier " + ClientWeatherState.currentTier()
                            + (ClientWeatherState.inStarterGrace() ? " (GRACE)" : ""),
                    "Weather: " + sample.dominantWeather().id()
                            + (sample.synergyId().equals("none") ? "" : " [" + sample.synergyId() + "]"),
                    "Phase: " + sample.phase().id()
                            + "  |  Int: " + pct(ClientWeatherState.smoothIntensity())
                            + "  |  Anom: " + pct(ClientWeatherState.smoothAnomaly()),
                    "Wind: " + String.format(Locale.ROOT, "%.2f", windSpeed)
                            + "  |  Core: " + distText
                            + (sample.inEye() ? " (EYE)" : "")
                            + "  |  Cores: " + ClientWeatherState.activeCoreCount(),
                    "Shelter: " + ClientWeatherState.localShelter().name()
                            + "  |  Sig: " + (sample.signatureMoment() ? "YES" : "no")
            };

            int maxWidth = 0;
            for (String line : lines) {
                maxWidth = Math.max(maxWidth, font.width(line));
            }

            int x = 6;
            int y = 6;
            int pad = 4;
            int lineHeight = 10;
            graphics.fill(x - pad, y - pad, x + maxWidth + pad, y + lines.length * lineHeight + pad - 1, 0x990D1117);

            int colorTitle = 0xFF7DD3FC;
            int colorBody = 0xFFE5E7EB;
            for (int i = 0; i < lines.length; i++) {
                graphics.drawString(font, lines[i], x, y + i * lineHeight, i == 0 ? colorTitle : colorBody, true);
            }
        }
        FlashController.renderPostComposite(graphics, deltaTracker);
        EdgeOverlayRenderer.renderPostComposite(graphics);
    }

    private static String pct(double value) {
        return String.format(Locale.ROOT, "%d%%", (int) Math.round(Math.max(0.0, Math.min(1.0, value)) * 100.0));
    }
}
