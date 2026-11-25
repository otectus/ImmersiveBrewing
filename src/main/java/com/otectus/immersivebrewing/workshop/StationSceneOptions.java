package com.otectus.immersivebrewing.workshop;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

/**
 * Lays Brewing's framing and a player's options over an authored station scene (Diegesis scene JSON) before the library
 * parses it (ADR-6). Pure JSON with no client or library classes, so unit tests and GameTests check every combination
 * against the library's codec.
 *
 * <p>What it sets:
 * <ul>
 * <li>The camera shot: the working pose that Brewing's obstruction-aware fit chose for this station and window
 * ({@code WorkshopCamera.framing}), in station pixels, with its field of view, and the {@code inspect} glance from the
 * inspect pose. Both hosts frame a station identically.</li>
 * <li>The flight time ({@code cameraSeconds}).</li>
 * <li>Brewing's presentation invariants, whatever the authored file says: the survival HUD and chat stay ({@code hide_hud}
 * and {@code hide_chat} false), no library inventory panel or drawer, no hover outlines or UI sounds of the library's (the
 * apparatus has its own), no clear view (walls are never made transparent: the fit finds a clear shot instead), the library's
 * own neighbour flights and keys off (the validated Next station action is the only way to another station), nothing drawn
 * while idle, nothing put away.</li>
 * </ul>
 * A resource pack that wants a scene of its own can still place a complete Diegesis scene at
 * {@code assets/immersive_brewing/diegesis/scenes/<station>.json}, which Diegesis prefers; it then frames the station itself.
 * No scene field can widen what the server accepts.
 */
public final class StationSceneOptions {
    /** Diegesis' shortest accepted flight, and its longest. */
    public static final float MIN_FLIGHT = 0.01F, MAX_FLIGHT = 10F;

    /** A camera shot in station pixels (north-authored, turned with the block). */
    public record Shot(double[] position, double[] target, double fov) {
        public Shot {
            if (position.length != 3 || target.length != 3) throw new IllegalArgumentException("A shot needs two points");
        }
    }

    /**
     * @param transition flight time in seconds
     * @param working    the working shot, or null to keep the authored one
     * @param inspect    the inspect shot, or null to keep the authored glance (or none)
     * @param keepWidth  the aspect ratio whose width a narrower window keeps (Diegesis' {@code keep_width}); 0 keeps the fov
     */
    public record Options(double transition, @Nullable Shot working, @Nullable Shot inspect, double keepWidth) {}

    public static final String INSPECT = "inspect";

    /** Changes {@code json} in place and returns it. */
    public static JsonObject apply(JsonObject json, Options options) {
        // Authoring notes ("_comment") are not scene fields; the library's codec is strict.
        json.entrySet().removeIf(entry -> entry.getKey().startsWith("_"));
        JsonObject camera = object(json, "camera");
        float flight = (float) Math.max(MIN_FLIGHT, Math.min(MAX_FLIGHT, options.transition()));
        camera.addProperty("transition", flight);
        if (options.working() != null) {
            camera.add("position", vec(options.working().position()));
            camera.add("target", vec(options.working().target()));
            camera.addProperty("fov", (float) Math.max(1, Math.min(170, options.working().fov())));
        }
        camera.addProperty("keep_width", (float) Math.max(0, Math.min(10, options.keepWidth())));
        JsonArray glances = camera.has("glances") && camera.get("glances").isJsonArray() ? camera.getAsJsonArray("glances") : new JsonArray();
        JsonArray kept = new JsonArray();
        JsonObject inspect = null;
        for (JsonElement element : glances) {
            if (!element.isJsonObject()) continue;
            JsonObject glance = element.getAsJsonObject();
            if (INSPECT.equals(string(glance, "id"))) inspect = glance;
            else kept.add(glance);
        }
        if (options.inspect() != null) {
            if (inspect == null) inspect = new JsonObject();
            inspect.addProperty("id", INSPECT);
            inspect.add("position", vec(options.inspect().position()));
            inspect.add("target", vec(options.inspect().target()));
            inspect.addProperty("fov", (float) Math.max(1, Math.min(170, options.inspect().fov())));
        }
        if (inspect != null) {
            // Reached only through the Inspect key: never by the pointer at a screen edge.
            inspect.remove("edge");
            inspect.addProperty("time", flight);
            inspect.addProperty("hint", false);
            kept.add(inspect);
        }
        camera.add("glances", kept);
        JsonObject neighbors = object(camera, "neighbors");
        neighbors.addProperty("enabled", false);
        neighbors.addProperty("keys", false);
        neighbors.addProperty("hint", false);
        camera.remove("inventory");
        JsonObject ui = object(json, "interface");
        ui.addProperty("hide_hud", false);
        ui.addProperty("hide_chat", false);
        ui.addProperty("inventory_panel", false);
        ui.addProperty("hover_outline", false);
        ui.addProperty("sounds", false);
        JsonObject clear = object(json, "clear_view");
        clear.addProperty("blocks", false);
        clear.addProperty("entities", false);
        clear.addProperty("particles", false);
        json.remove("inventory_drawer");
        json.addProperty("idle_visible", false);
        json.addProperty("put_away", false);
        object(json, "hud").addProperty("slide", false);
        return json;
    }

    private static JsonArray vec(double[] v) {
        JsonArray out = new JsonArray();
        for (double d : v) out.add((float) (Math.round(d * 1000.0) / 1000.0));
        return out;
    }

    @Nullable
    private static String string(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString() : null;
    }

    private static JsonObject object(JsonObject parent, String key) {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) parent.add(key, new JsonObject());
        return parent.getAsJsonObject(key);
    }

    private StationSceneOptions() {}
}
