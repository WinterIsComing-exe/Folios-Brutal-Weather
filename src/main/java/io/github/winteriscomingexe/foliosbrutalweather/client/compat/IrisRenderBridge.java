package io.github.winteriscomingexe.foliosbrutalweather.client.compat;

import net.neoforged.fml.ModList;

import java.lang.reflect.Method;

/**
 * Pure-reflection Iris detector (zero compileOnly dependency, zero INVOKESTATIC bytecode leak).
 * Safe even when Iris is absent or updates internal classes across 1.21.1 releases.
 */
public final class IrisRenderBridge {
    private static boolean initialized = false;
    private static boolean available = false;
    private static Object irisApiInstance = null;
    private static Method isShaderPackInUseMethod = null;
    private static long lastCheckTick = -1000L;
    private static boolean cachedShaderActive = false;

    private IrisRenderBridge() {
    }

    public static boolean isIrisInstalled() {
        ensureInit();
        return available;
    }

    public static boolean isShaderPackActive(long clientTick) {
        ensureInit();
        if (!available) return false;
        if (Math.abs(clientTick - lastCheckTick) >= 20L) {
            refreshNow(clientTick);
        }
        return cachedShaderActive;
    }

    public static void invalidate() {
        lastCheckTick = -1000L;
    }

    private static void refreshNow(long clientTick) {
        lastCheckTick = clientTick;
        try {
            Object result = isShaderPackInUseMethod.invoke(irisApiInstance);
            cachedShaderActive = Boolean.TRUE.equals(result);
        } catch (Throwable ignored) {
            cachedShaderActive = false;
        }
    }

    private static void ensureInit() {
        if (initialized) return;
        initialized = true;
        if (!ModList.get().isLoaded("iris")) {
            available = false;
            return;
        }
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Method getInstance = apiClass.getMethod("getInstance");
            irisApiInstance = getInstance.invoke(null);
            isShaderPackInUseMethod = apiClass.getMethod("isShaderPackInUse");
            available = (irisApiInstance != null && isShaderPackInUseMethod != null);
        } catch (Throwable ignored) {
            available = false;
        }
    }
}
