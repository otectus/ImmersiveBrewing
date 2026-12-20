package com.otectus.immersivebrewing.client.compat;

import java.lang.reflect.Method;

/**
 * Whether an Iris/Oculus shader pack is drawing the world, read through Iris's public API by reflection (no dependency).
 * Shader packs treat translucent geometry drawn outside their managed passes as opaque, so effects that rely on vertex
 * alpha (the optional part fill) are skipped while a pack is active. Without Iris/Oculus this is always false.
 */
public final class ShaderCompat {
    private static boolean resolved;
    private static Object api;
    private static Method inUse;

    public static boolean shaderPackInUse() {
        if (!resolved) {
            resolved = true;
            try {
                Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object instance = c.getMethod("getInstance").invoke(null);
                Method method = c.getMethod("isShaderPackInUse");
                api = instance;
                inUse = method;
            } catch (Throwable ignored) {
                api = null;
                inUse = null;
            }
        }
        if (api == null || inUse == null) return false;
        try {
            return Boolean.TRUE.equals(inUse.invoke(api));
        } catch (Throwable ignored) {
            // Assume a pack is active if the API stops answering: the fill is then skipped, the outline always drawn.
            return true;
        }
    }

    private ShaderCompat() {}
}
