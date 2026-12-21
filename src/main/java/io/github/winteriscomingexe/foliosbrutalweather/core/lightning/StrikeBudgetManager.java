package io.github.winteriscomingexe.foliosbrutalweather.core.lightning;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Enforces hard per-player packet ceilings so extreme Ion Storms never flood weak connections.
 */
public final class StrikeBudgetManager {
    private static final long WINDOW_TICKS = 20L;
    private static final int MAX_PACKETS_PER_WINDOW = 6;

    private record Window(long startTick, int count) {}

    private final Map<UUID, Window> perPlayer = new HashMap<>();

    public boolean tryConsume(UUID playerId, long gameTick) {
        Window w = perPlayer.get(playerId);
        if (w == null || gameTick - w.startTick() >= WINDOW_TICKS) {
            perPlayer.put(playerId, new Window(gameTick, 1));
            return true;
        }
        if (w.count() >= MAX_PACKETS_PER_WINDOW) {
            return false;
        }
        perPlayer.put(playerId, new Window(w.startTick(), w.count() + 1));
        return true;
    }

    public void removePlayer(UUID playerId) {
        perPlayer.remove(playerId);
    }

    public void clear() {
        perPlayer.clear();
    }
}
