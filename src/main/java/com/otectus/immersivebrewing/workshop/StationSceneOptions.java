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
 * <li>The flight time ({@code cameraSeconds}, or the shortest flight where the way to the shot is not clear and the native
 * camera would cut) and the time a glance takes.</li>
 * <li>Brewing's presentation invariants, whatever the authored file says: the survival HUD, the screen overlays that warn the
 * player (frost, the vignette) and chat stay, the player's own body is not drawn (a close-up can be where their head is, and the
 * working view draws their arm itself; others still see them), no library inventory of any kind (panel, drawer, laid out in the scene or placed
 * freely), no hover outlines or UI sounds of the library's (the apparatus has its own), no feedback reactions (what others
 * near a station see comes from the server's accepted effects, never from one client's scene), no clear view (walls are never
 * made transparent, however softly they would fade: the fit finds a clear shot instead), the library's own neighbour flights
 * and keys off (the validated Next station action is the only way to another station), nothing drawn while idle, nothing put
 * away.</li>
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
     * @param transition flight time in seconds, in and back (0 for a cut: the library's shortest flight)
     * @param glance     how long the inspect glance takes, in seconds
     * @param working    the working shot, or null to keep the authored one
     * @param inspect    the inspect shot, or null to keep the authored glance (or none)
     * @param keepWidth  the aspect ratio whose width a narrower window keeps (Diegesis' {@code keep_width}); 0 keeps the fov
     */
    public record Options(double transition, double glance, @Nullable Shot working, @Nullable Shot inspect, double keepWidth) {}

    /** The shot a scene was registered with and the aspect ratio whose width it keeps. */
    public record Bound(Shot shot, double keepWidth) {
        /** The vertical field of view this shot really shows in a window of this shape: a narrower one than it keeps is widened. */
        public double fovIn(double aspect) {
            if (keepWidth <= 0 || aspect <= 0 || aspect >= keepWidth) return shot.fov();
            return 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(shot.fov()) / 2) * keepWidth / aspect));
        }
    }

    public static final String INSPECT = "inspect";
    /** Two shots look the same way when their directions are closer than this (about half a degree). */
    private static final double SAME_WAY = Math.cos(Math.toRadians(0.5));

    /**
     * How far, in station pixels, the camera of a scene already bound to {@code bound} must move to show what {@code wanted}
     * shows in a window of this shape, or null when moving is not enough: a library camera can be moved but neither turned nor
     * zoomed ({@code StationView.moveCamera}), so both must look the same way and the bound one at least as wide.
     */
    @Nullable
    public static double[] shift(Bound bound, Shot wanted, double aspect) {
        double[] a = direction(bound.shot()), b = direction(wanted);
        if (a[0] * b[0] + a[1] * b[1] + a[2] * b[2] < SAME_WAY || bound.fovIn(aspect) < wanted.fov() - 0.5) return null;
        double[] move = new double[3];
        for (int i = 0; i < 3; i++) move[i] = wanted.position()[i] - bound.shot().position()[i];
        return move;
    }

    private static double[] direction(Shot shot) {
        double[] d = new double[3];
        for (int i = 0; i < 3; i++) d[i] = shot.target()[i] - shot.position()[i];
        double length = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (length < 1e-6) return new double[] {0, 0, 0};
        for (int i = 0; i < 3; i++) d[i] /= length;
        return d;
    }

    /** Changes {@code json} in place and returns it. */
    public static JsonObject apply(JsonObject json, Options options) {
        // Authoring notes ("_comment") are not scene fields; the library's codec is strict.
        json.entrySet().removeIf(entry -> entry.getKey().startsWith("_"));
        JsonObject camera = object(json, "camera");
        camera.addProperty("transition", flight(options.transition()));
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
            inspect.addProperty("time", flight(options.glance()));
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
        ui.addProperty("hide_player", true);
        ui.addProperty("inventory_panel", false);
        ui.addProperty("hover_outline", false);
        ui.addProperty("sounds", false);
        JsonObject clear = object(json, "clear_view");
        clear.addProperty("blocks", false);
        clear.addProperty("entities", false);
        clear.addProperty("particles", false);
        json.remove("inventory_drawer");
        json.remove("inventory");
        json.remove("placing");
        json.remove("feedback");
        json.addProperty("idle_visible", false);
        json.addProperty("put_away", false);
        JsonObject hud = object(json, "hud");
        hud.addProperty("slide", false);
        hud.addProperty("keep_vignette", true);
        return json;
    }

    private static float flight(double seconds) {
        return (float) Math.max(MIN_FLIGHT, Math.min(MAX_FLIGHT, seconds));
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
