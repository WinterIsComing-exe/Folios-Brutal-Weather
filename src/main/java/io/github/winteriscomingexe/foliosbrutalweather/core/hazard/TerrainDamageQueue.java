package io.github.winteriscomingexe.foliosbrutalweather.core.hazard;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Bounded per-tick FIFO queue for destructive weather block mutations.
 * Never persisted to disk (prevents reload hazards and MSPT stutter spikes).
 */
public final class TerrainDamageQueue {
    private static final int MAX_BACKLOG = 256;
    private final Deque<Runnable> pending = new ArrayDeque<>();

    public boolean enqueue(Runnable mutation) {
        if (mutation == null || pending.size() >= MAX_BACKLOG) {
            return false;
        }
        pending.addLast(mutation);
        return true;
    }

    public int drainUpTo(int budget) {
        int executed = 0;
        int limit = Math.max(0, budget);
        while (executed < limit && !pending.isEmpty()) {
            Runnable job = pending.pollFirst();
            if (job != null) {
                job.run();
                executed++;
            }
        }
        return executed;
    }

    public int size() {
        return pending.size();
    }

    public void clear() {
        pending.clear();
    }
}
