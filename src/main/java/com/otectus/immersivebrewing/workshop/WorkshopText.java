package com.otectus.immersivebrewing.workshop;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Shared readable name and cue helpers (client and server) so custom reaction families remain legible even on clients
 * with no custom resource pack or translations loaded.
 */
public final class WorkshopText {
    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z0-9_.-]+\\.[a-z0-9_.-]+$");

    public static boolean looksLikeTranslationKey(@Nullable String text) {
        return text != null && KEY_PATTERN.matcher(text).matches();
    }

    public static String humanize(String pathOrName) {
        String s = pathOrName == null ? "Generic" : pathOrName;
        int slash = s.lastIndexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);
        int colon = s.lastIndexOf(':');
        if (colon >= 0) s = s.substring(colon + 1);
        String[] parts = s.replace('-', '_').split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) out.append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return out.isEmpty() ? "Reaction" : out.toString();
    }

    public static String autoKey(String prefix, ResourceLocation id) {
        return prefix + "." + id.getNamespace() + "." + id.getPath().replace('/', '.');
    }

    public static Component translatable(@Nullable String key, @Nullable String fallback) {
        if (key == null || key.isEmpty()) return Component.literal(fallback == null ? "" : fallback);
        if (fallback == null || fallback.isEmpty()) return Component.translatable(key);
        return Component.translatableWithFallback(key, fallback);
    }

    /** Encodes a translatable key plus fallback text for compact result tip arguments (`key|fallback`). */
    public static String encodeFallbackArg(String key, String fallback) {
        return "ib_fb:" + key + "|" + fallback;
    }

    @Nullable
    public static Component decodeArg(String arg) {
        if (arg == null) return null;
        if (arg.startsWith("ib_fb:")) {
            String rest = arg.substring(6);
            int bar = rest.indexOf('|');
            if (bar >= 0) {
                return translatable(rest.substring(0, bar), rest.substring(bar + 1));
            }
            return Component.translatable(rest);
        }
        return null;
    }

    private WorkshopText() {}
}
