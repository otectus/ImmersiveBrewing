package com.otectus.immersivebrewing.client.workshop;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Zero-dependency reflective bridge to RunecraftCore's client-only WorkstationFocusCoordinator.
 * Falls back to a safe standalone no-op when RunecraftCore is absent.
 */
public final class FocusCoordinatorBridge {
    private static final String TARGET = "com.runecraftcore.client.WorkstationFocusCoordinator";

    private static volatile boolean resolved;
    private static MethodHandle acquireHandle;
    private static MethodHandle releaseHandle;
    private static MethodHandle isOwnerHandle;
    private static MethodHandle hasOtherOwnerHandle;

    private FocusCoordinatorBridge() {}

    private static void resolve() {
        if (resolved) return;
        synchronized (FocusCoordinatorBridge.class) {
            if (resolved) return;
            try {
                Class<?> cls = Class.forName(TARGET);
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                acquireHandle = lookup.findStatic(cls, "acquire",
                        MethodType.methodType(void.class, String.class, Runnable.class));
                releaseHandle = lookup.findStatic(cls, "release",
                        MethodType.methodType(void.class, String.class));
                isOwnerHandle = lookup.findStatic(cls, "isOwner",
                        MethodType.methodType(boolean.class, String.class));
                hasOtherOwnerHandle = lookup.findStatic(cls, "hasOtherOwner",
                        MethodType.methodType(boolean.class, String.class));
            } catch (Throwable ignored) {
                acquireHandle = null;
                releaseHandle = null;
                isOwnerHandle = null;
                hasOtherOwnerHandle = null;
            }
            resolved = true;
        }
    }

    public static void acquire(String ownerId, Runnable forceRelease) {
        resolve();
        MethodHandle h = acquireHandle;
        if (h == null) return;
        try {
            h.invokeExact(ownerId, forceRelease);
        } catch (Throwable ignored) {
        }
    }

    public static void release(String ownerId) {
        resolve();
        MethodHandle h = releaseHandle;
        if (h == null) return;
        try {
            h.invokeExact(ownerId);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isOwner(String ownerId) {
        resolve();
        MethodHandle h = isOwnerHandle;
        if (h == null) return true;
        try {
            return (boolean) h.invokeExact(ownerId);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static boolean hasOtherOwner(String ownerId) {
        resolve();
        MethodHandle h = hasOtherOwnerHandle;
        if (h == null) return false;
        try {
            return (boolean) h.invokeExact(ownerId);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
