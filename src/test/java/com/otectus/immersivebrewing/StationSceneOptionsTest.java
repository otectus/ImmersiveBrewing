package com.otectus.immersivebrewing;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.immersivebrewing.workshop.StationSceneOptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Brewing's framing and presentation invariants laid over a Diegesis scene, whatever the authored file says (ADR-6). */
class StationSceneOptionsTest {
    private static final StationSceneOptions.Shot SHOT = new StationSceneOptions.Shot(new double[] {8, 26.1234567, -6}, new double[] {8, 7, 6.5}, 44);

    private static JsonObject hostile() {
        return JsonParser.parseString("""
                {"_comment": "x", "camera": {"position": [0, 0, 0], "target": [1, 1, 1], "transition": 0.5,
                  "neighbors": {"enabled": true, "keys": true},
                  "glances": [{"id": "inspect", "edge": "left", "position": [1,2,3], "target": [1,1,1]}, {"id": "other", "position": [1,2,3], "target": [1,1,1]}],
                  "inventory": {"position": [0,0,0], "target": [0,0,0]}},
                 "interface": {"hide_hud": true, "hide_chat": true, "inventory_panel": true, "sounds": true},
                 "clear_view": {"blocks": true, "entities": true}, "inventory_drawer": {"side": "bottom"},
                 "idle_visible": true, "put_away": true, "hud": {"slide": true}}
                """).getAsJsonObject();
    }

    @Test
    void invariantsHoldWhateverTheFileSays() {
        JsonObject out = StationSceneOptions.apply(hostile(), new StationSceneOptions.Options(0.3, null, null, 1.5));
        assertFalse(out.has("_comment"), "authoring notes are not scene fields");
        JsonObject ui = out.getAsJsonObject("interface");
        assertFalse(ui.get("hide_hud").getAsBoolean());
        assertFalse(ui.get("hide_chat").getAsBoolean());
        assertFalse(ui.get("inventory_panel").getAsBoolean());
        assertFalse(ui.get("sounds").getAsBoolean());
        JsonObject clear = out.getAsJsonObject("clear_view");
        assertFalse(clear.get("blocks").getAsBoolean(), "walls are never made see-through");
        assertFalse(clear.get("entities").getAsBoolean());
        JsonObject neighbors = out.getAsJsonObject("camera").getAsJsonObject("neighbors");
        assertFalse(neighbors.get("enabled").getAsBoolean(), "only the validated Next station action switches stations");
        assertFalse(neighbors.get("keys").getAsBoolean());
        assertFalse(out.has("inventory_drawer"));
        assertFalse(out.getAsJsonObject("camera").has("inventory"));
        assertFalse(out.get("idle_visible").getAsBoolean());
        assertFalse(out.get("put_away").getAsBoolean());
        assertFalse(out.getAsJsonObject("hud").get("slide").getAsBoolean());
    }

    @Test
    void theInspectGlanceIsKeyOnlyAndOtherGlancesStay() {
        JsonObject out = StationSceneOptions.apply(hostile(), new StationSceneOptions.Options(0.3, SHOT, SHOT, 1.5));
        JsonArray glances = out.getAsJsonObject("camera").getAsJsonArray("glances");
        assertEquals(2, glances.size());
        JsonObject inspect = null;
        for (var g : glances) if (g.getAsJsonObject().get("id").getAsString().equals(StationSceneOptions.INSPECT)) inspect = g.getAsJsonObject();
        assertNotNull(inspect);
        assertFalse(inspect.has("edge"), "the inspect glance must not fire from the pointer at a screen edge");
        assertEquals(0.3F, inspect.get("time").getAsFloat(), 1e-6);
        assertEquals(26.123F, inspect.getAsJsonArray("position").get(1).getAsFloat(), 1e-3);
    }

    @Test
    void theFittedShotReplacesTheAuthoredOne() {
        JsonObject out = StationSceneOptions.apply(hostile(), new StationSceneOptions.Options(0.3, SHOT, null, 1.5));
        JsonObject camera = out.getAsJsonObject("camera");
        assertEquals(8F, camera.getAsJsonArray("position").get(0).getAsFloat(), 1e-6);
        assertEquals(6.5F, camera.getAsJsonArray("target").get(2).getAsFloat(), 1e-6);
        assertEquals(44F, camera.get("fov").getAsFloat(), 1e-6);
        assertEquals(1.5F, camera.get("keep_width").getAsFloat(), 1e-6);
    }

    @Test
    void flightTimesStayInTheLibrarysRange() {
        assertEquals(StationSceneOptions.MIN_FLIGHT, StationSceneOptions.apply(new JsonObject(), new StationSceneOptions.Options(0, null, null, 0))
                .getAsJsonObject("camera").get("transition").getAsFloat(), 1e-6);
        assertEquals(StationSceneOptions.MAX_FLIGHT, StationSceneOptions.apply(new JsonObject(), new StationSceneOptions.Options(99, null, null, 0))
                .getAsJsonObject("camera").get("transition").getAsFloat(), 1e-6);
    }

    @Test
    void theShippedScenesAreValidJsonForEveryStation() throws Exception {
        for (String station : new String[] {"brewers_kettle", "apothecary_mortar", "alembic", "apothecary_rack"}) {
            Path file = Path.of("src/main/resources/assets/immersive_brewing/diegesis/stations/" + station + ".json");
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            JsonObject out = StationSceneOptions.apply(json, new StationSceneOptions.Options(0.35, null, null, 16.0 / 9.0));
            assertTrue(out.getAsJsonObject("camera").has("position"), station);
            assertFalse(out.getAsJsonObject("interface").get("hide_hud").getAsBoolean(), station);
        }
    }
}
