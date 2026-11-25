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
                 "interface": {"hide_hud": true, "hide_chat": true, "hide_player": false, "inventory_panel": true, "hover_outline": true, "sounds": true},
                 "clear_view": {"blocks": true, "entities": true, "particles": true, "fade": 0.5},
                 "inventory_drawer": {"side": "bottom"}, "inventory": {"position": [0,0,0]}, "placing": {"surface": "fill"},
                 "feedback": {"sounds": {"place": "minecraft:block.anvil.land"}, "reactions": [{"on": "open"}]},
                 "idle_visible": true, "put_away": true, "hud": {"slide": true, "keep_vignette": false}}
                """).getAsJsonObject();
    }

    @Test
    void invariantsHoldWhateverTheFileSays() {
        JsonObject out = StationSceneOptions.apply(hostile(), new StationSceneOptions.Options(0.3, 0.3, null, null, 1.5));
        assertFalse(out.has("_comment"), "authoring notes are not scene fields");
        JsonObject ui = out.getAsJsonObject("interface");
        assertFalse(ui.get("hide_hud").getAsBoolean());
        assertFalse(ui.get("hide_chat").getAsBoolean());
        assertTrue(ui.get("hide_player").getAsBoolean(), "the player's own body must not stand in the close-up");
        assertFalse(ui.get("inventory_panel").getAsBoolean());
        assertFalse(ui.get("hover_outline").getAsBoolean(), "the apparatus has its own highlights");
        assertFalse(ui.get("sounds").getAsBoolean());
        JsonObject clear = out.getAsJsonObject("clear_view");
        assertFalse(clear.get("blocks").getAsBoolean(), "walls are never made see-through");
        assertFalse(clear.get("entities").getAsBoolean());
        assertFalse(clear.get("particles").getAsBoolean());
        JsonObject neighbors = out.getAsJsonObject("camera").getAsJsonObject("neighbors");
        assertFalse(neighbors.get("enabled").getAsBoolean(), "only the validated Next station action switches stations");
        assertFalse(neighbors.get("keys").getAsBoolean());
        assertFalse(out.has("inventory_drawer"));
        assertFalse(out.getAsJsonObject("camera").has("inventory"));
        assertFalse(out.has("inventory"), "no library inventory laid out in the scene");
        assertFalse(out.has("placing"), "nothing is placed freely: items move only through Brewing's own intents");
        assertFalse(out.has("feedback"), "what others near a station see comes from the server's accepted effects");
        assertFalse(out.get("idle_visible").getAsBoolean());
        assertFalse(out.get("put_away").getAsBoolean());
        assertFalse(out.getAsJsonObject("hud").get("slide").getAsBoolean());
        assertTrue(out.getAsJsonObject("hud").get("keep_vignette").getAsBoolean(), "frost and the vignette warn the player");
    }

    @Test
    void theInspectGlanceIsKeyOnlyAndOtherGlancesStay() {
        JsonObject out = StationSceneOptions.apply(hostile(), new StationSceneOptions.Options(0.5, 0.3, SHOT, SHOT, 1.5));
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
        JsonObject out = StationSceneOptions.apply(hostile(), new StationSceneOptions.Options(0.3, 0.3, SHOT, null, 1.5));
        JsonObject camera = out.getAsJsonObject("camera");
        assertEquals(8F, camera.getAsJsonArray("position").get(0).getAsFloat(), 1e-6);
        assertEquals(6.5F, camera.getAsJsonArray("target").get(2).getAsFloat(), 1e-6);
        assertEquals(44F, camera.get("fov").getAsFloat(), 1e-6);
        assertEquals(1.5F, camera.get("keep_width").getAsFloat(), 1e-6);
    }

    @Test
    void flightTimesStayInTheLibrarysRange() {
        assertEquals(StationSceneOptions.MIN_FLIGHT, transition(new StationSceneOptions.Options(0, 0, null, null, 0)), 1e-6);
        assertEquals(StationSceneOptions.MAX_FLIGHT, transition(new StationSceneOptions.Options(99, 99, null, null, 0)), 1e-6);
    }

    private static float transition(StationSceneOptions.Options options) {
        return StationSceneOptions.apply(new JsonObject(), options).getAsJsonObject("camera").get("transition").getAsFloat();
    }

    /** A cut (no clear way to the shot) is the library's shortest flight; the inspect glance still moves as it always does. */
    @Test
    void aCutKeepsTheGlanceTime() {
        JsonObject camera = StationSceneOptions.apply(new JsonObject(), new StationSceneOptions.Options(0, 0.3, SHOT, SHOT, 1.5)).getAsJsonObject("camera");
        assertEquals(StationSceneOptions.MIN_FLIGHT, camera.get("transition").getAsFloat(), 1e-6);
        assertEquals(0.3F, camera.getAsJsonArray("glances").get(0).getAsJsonObject().get("time").getAsFloat(), 1e-6);
    }

    /** A window narrower than the kept aspect widens the shot by exactly what keeps its width; a wider one leaves it. */
    @Test
    void aNarrowWindowKeepsTheShotsWidth() {
        StationSceneOptions.Bound bound = new StationSceneOptions.Bound(SHOT, 16.0 / 9.0);
        assertEquals(44, bound.fovIn(16.0 / 9.0), 1e-9);
        assertEquals(44, bound.fovIn(21.0 / 9.0), 1e-9);
        double narrow = bound.fovIn(4.0 / 3.0);
        assertTrue(narrow > 44);
        assertEquals(Math.tan(Math.toRadians(44) / 2) * 16.0 / 9.0, Math.tan(Math.toRadians(narrow) / 2) * 4.0 / 3.0, 1e-9, "the same width");
        assertEquals(44, new StationSceneOptions.Bound(SHOT, 0).fovIn(1), 1e-9, "a scene that keeps no width is not widened");
    }

    /** A scene already shown is moved to the shot wanted now; one that would have to turn or zoom out is not adopted. */
    @Test
    void aSceneAlreadyShownIsMovedOrNotAdopted() {
        StationSceneOptions.Bound bound = new StationSceneOptions.Bound(SHOT, 16.0 / 9.0);
        assertArrayEquals(new double[] {0, 0, 0}, StationSceneOptions.shift(bound, SHOT, 16.0 / 9.0), 1e-9);
        // The same direction from 3 pixels farther to the side and 2 higher.
        StationSceneOptions.Shot moved = new StationSceneOptions.Shot(new double[] {11, 28.1234567, -6}, new double[] {11, 9, 6.5}, 44);
        assertArrayEquals(new double[] {3, 2, 0}, StationSceneOptions.shift(bound, moved, 16.0 / 9.0), 1e-9);
        // Narrower is fine (the station is simply smaller in view); wider would cut off what the fit chose to show.
        StationSceneOptions.Shot closer = new StationSceneOptions.Shot(SHOT.position(), SHOT.target(), 36);
        assertNotNull(StationSceneOptions.shift(bound, closer, 16.0 / 9.0));
        StationSceneOptions.Shot wider = new StationSceneOptions.Shot(SHOT.position(), SHOT.target(), 50);
        assertNull(StationSceneOptions.shift(bound, wider, 16.0 / 9.0), "a library camera can not be zoomed out");
        assertNotNull(StationSceneOptions.shift(bound, wider, 4.0 / 3.0), "in this window the bound shot is already that wide");
        StationSceneOptions.Shot turned = new StationSceneOptions.Shot(SHOT.position(), new double[] {10, 7, 6.5}, 44);
        assertNull(StationSceneOptions.shift(bound, turned, 16.0 / 9.0), "a library camera can not be turned");
        StationSceneOptions.Shot nowhere = new StationSceneOptions.Shot(SHOT.position(), SHOT.position(), 44);
        assertNull(StationSceneOptions.shift(bound, nowhere, 16.0 / 9.0), "a shot without a direction is never matched");
    }

    @Test
    void theShippedScenesAreValidJsonForEveryStation() throws Exception {
        for (String station : new String[] {"brewers_kettle", "apothecary_mortar", "alembic", "apothecary_rack"}) {
            Path file = Path.of("src/main/resources/assets/immersive_brewing/diegesis/stations/" + station + ".json");
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            JsonObject out = StationSceneOptions.apply(json, new StationSceneOptions.Options(0.35, 0.35, null, null, 16.0 / 9.0));
            assertTrue(out.getAsJsonObject("camera").has("position"), station);
            assertFalse(out.getAsJsonObject("interface").get("hide_hud").getAsBoolean(), station);
        }
    }
}
