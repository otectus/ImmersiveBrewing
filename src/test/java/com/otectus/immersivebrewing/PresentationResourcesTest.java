package com.otectus.immersivebrewing;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.otectus.immersivebrewing.client.guide.Lessons;
import com.otectus.immersivebrewing.client.guide.NotebookTopics;
import com.otectus.immersivebrewing.client.presentation.anim.BrewerClip;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The 1.3.0 presentation resources and their Java contracts agree: body clips, rig bones and clips, demonstration structures
 * and lessons, Notebook entries the code opens, and the rule that each library is reached only from its own packages (so a
 * missing optional library's classes are never loaded, and common code never loads client code).
 */
class PresentationResourcesTest {
    private static Path findRoot() {
        Path p = Path.of("").toAbsolutePath().normalize();
        while (p != null && !Files.isDirectory(p.resolve("src/main"))) p = p.getParent();
        return p != null ? p : Path.of("").toAbsolutePath().normalize();
    }

    private static final Path ROOT = findRoot();
    private static final Path ASSETS = ROOT.resolve("src/main/resources/assets/immersive_brewing");
    private static final Path DATA = ROOT.resolve("src/main/resources/data/immersive_brewing");
    private static final Path JAVA = ROOT.resolve("src/main/java/com/otectus/immersivebrewing");

    private static JsonObject json(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    @Test
    void everyBodyClipHasBothTwinsWithItsLengthAndLoop() throws IOException {
        for (BrewerClip clip : BrewerClip.values()) {
            for (String id : List.of(clip.id(), clip.id() + "_reduced")) {
                Path file = ASSETS.resolve("player_animation/" + id + ".json");
                assertTrue(Files.exists(file), "missing body clip " + file);
                JsonObject emote = json(file).getAsJsonObject("emote");
                assertEquals(clip.length, emote.get("endTick").getAsInt(), id + " length");
                assertEquals(clip.loop, emote.get("isLoop").getAsBoolean(), id + " loop");
                for (JsonElement move : emote.getAsJsonArray("moves")) {
                    for (String part : move.getAsJsonObject().keySet()) {
                        assertTrue(Set.of("tick", "easing", "head", "torso", "rightArm", "leftArm").contains(part),
                                id + " keys " + part + ": only the upper body is posed, never the legs or the root");
                    }
                }
            }
        }
    }

    private static Set<String> bones(String rig) throws IOException {
        Set<String> out = new HashSet<>();
        JsonArray bones = json(ASSETS.resolve("geo/" + rig + ".geo.json")).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                .getAsJsonArray("bones");
        for (JsonElement bone : bones) out.add(bone.getAsJsonObject().get("name").getAsString());
        return out;
    }

    private static Set<String> clips(String rig) throws IOException {
        return json(ASSETS.resolve("animations/" + rig + ".animation.json")).getAsJsonObject("animations").keySet();
    }

    @Test
    void theRigsHaveEveryBoneAndClipTheRenderersUse() throws Exception {
        Class<?> rigs = Class.forName("com.otectus.immersivebrewing.client.presentation.geo.BrewingRigs", false, getClass().getClassLoader());
        String[][] fields = {{"KETTLE_BONES", "kettle_apparatus"}, {"TOOL_BONES", "mortar_tools"}, {"MORTAR_BONES", "mortar_station"},
                {"ALEMBIC_BONES", "alembic_apparatus"}, {"RACK_BONES", "apothecary_rack"}};
        String rigsSource = Files.readString(JAVA.resolve("client/presentation/geo/BrewingRigs.java"));
        for (String[] f : fields) {
            Field field = rigs.getDeclaredField(f[0]);
            field.setAccessible(true);
            Set<String> have = bones(f[1]);
            for (String bone : (String[]) field.get(null)) assertTrue(have.contains(bone), f[1] + " lacks bone " + bone);
            Matcher texMatch = Pattern.compile("new RigRenderer\\(\"" + Pattern.quote(f[1]) + "\",\\s*ImmersiveBrewing\\.id\\(\"([^\"]+)\"\\)\\)").matcher(rigsSource);
            String texRel = texMatch.find() ? texMatch.group(1) : "textures/rig/" + f[1] + ".png";
            assertTrue(Files.exists(ASSETS.resolve(texRel)), f[1] + " has no texture at " + texRel);
        }
        // Every clip the renderers sample exists in the rig they sample it from.
        String source = Files.readString(JAVA.resolve("client/presentation/geo/BrewingRigs.java"));
        Matcher m = Pattern.compile("(KETTLE|MORTAR_TOOLS|MORTAR_STATION|ALEMBIC|RACK)\\.animations\\(\\), \"([a-z_]+)\"").matcher(source);
        int found = 0;
        while (m.find()) {
            String rig = switch (m.group(1)) {
                case "KETTLE" -> "kettle_apparatus";
                case "MORTAR_TOOLS" -> "mortar_tools";
                case "MORTAR_STATION" -> "mortar_station";
                case "ALEMBIC" -> "alembic_apparatus";
                default -> "apothecary_rack";
            };
            if (m.group(2).endsWith("_")) continue; // a numbered family, checked below
            assertTrue(clips(rig).contains(m.group(2)), rig + " lacks clip " + m.group(2));
            found++;
        }
        for (int i = 0; i < 6; i++) assertTrue(clips("apothecary_rack").contains("tag_swing_" + i), "rack tag clip " + i);
        assertTrue(found >= 12, "the clip scan found too few uses (" + found + ")");
    }

    @Test
    void everyLessonHasAStructureTextAndAnEntry() throws Exception {
        Class<?> plugin = Class.forName("com.otectus.immersivebrewing.client.compat.ponder.BrewingPonderPlugin", false, getClass().getClassLoader());
        var structure = plugin.getDeclaredMethod("structure", Lessons.class);
        structure.setAccessible(true);
        JsonObject en = json(ASSETS.resolve("lang/en_us.json"));
        for (Lessons lesson : Lessons.values()) {
            String name = (String) structure.invoke(null, lesson);
            Path nbt = ASSETS.resolve("ponder/" + name + ".nbt");
            assertTrue(Files.exists(nbt), lesson + " plays on missing structure " + nbt);
            byte[] head = Files.readAllBytes(nbt);
            assertTrue(head.length > 2 && (head[0] & 0xFF) == 0x1F && (head[1] & 0xFF) == 0x8B, nbt + " is not a gzipped structure");
            assertTrue(en.has("lesson.immersive_brewing." + lesson.id()), "no name for lesson " + lesson.id());
            assertTrue(en.has("immersive_brewing.ponder." + lesson.id() + ".header"), "no Ponder title for " + lesson.id());
            assertTrue(en.has("immersive_brewing.ponder.shared." + lesson.id() + ".0"), "no captions for " + lesson.id());
            assertTrue(Files.exists(entry(lesson.entry)), lesson + " belongs to missing entry " + lesson.entry);
            for (String item : lesson.items) assertTrue(Files.exists(ASSETS.resolve("models/item/" + item + ".json")), lesson + " lists unknown item " + item);
        }
    }

    private static Path entry(String id) {
        return ASSETS.resolve("patchouli_books/brewers_notebook/en_us/entries/" + id + ".json");
    }

    @Test
    void theNotebookOpensOnlyEntriesThatExist() {
        for (WorkshopKind kind : WorkshopKind.values()) {
            for (int bits = 0; bits < 4; bits++) {
                String id = NotebookTopics.station(kind, (bits & 1) != 0, (bits & 2) != 0);
                assertTrue(Files.exists(entry(id)), kind + " opens missing entry " + id);
            }
        }
        for (String tab : List.of("", "start", "stations", "controls", "quality", "recovery", "recipes", "reagents", "compatibility",
                "favorites", "journal", "practice", "unknown")) {
            String id = NotebookTopics.forTab(tab);
            assertTrue(Files.exists(entry(id)), "old tab " + tab + " maps to missing entry " + id);
        }
        assertTrue(Files.exists(DATA.resolve("patchouli_books/brewers_notebook/book.json")));
    }

    @Test
    void theBookUsesTheExistingNotebookItem() throws IOException {
        JsonObject book = json(DATA.resolve("patchouli_books/brewers_notebook/book.json"));
        assertEquals("immersive_brewing:brewers_notebook", book.get("custom_book_item").getAsString());
        assertTrue(book.get("dont_generate_book").getAsBoolean(), "no second guidebook item may be registered");
        assertTrue(book.get("i18n").getAsBoolean());
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(JAVA)) {
            return files.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    private static List<String> importing(String prefix) throws IOException {
        List<String> out = new ArrayList<>();
        for (Path p : sources()) {
            String text = Files.readString(p);
            if (text.contains("import " + prefix) || text.contains(" " + prefix) && text.contains(prefix + ".")) {
                if (Pattern.compile("(?m)^import (static )?" + Pattern.quote(prefix)).matcher(text).find()
                        || text.contains(prefix + ".") && !text.contains("\"" + prefix)) {
                    out.add(JAVA.relativize(p).toString().replace('\\', '/'));
                }
            }
        }
        return out;
    }

    @Test
    void eachLibraryIsReachedOnlyFromItsOwnPackages() throws IOException {
        for (String file : importing("dev.kosmx")) {
            assertTrue(file.startsWith("client/presentation/anim/Brewer"), "playerAnimator reached from " + file);
        }
        for (String file : importing("net.createmod")) {
            assertTrue(file.startsWith("client/compat/ponder/"), "Ponder reached from " + file);
        }
        for (String file : importing("vazkii.patchouli")) {
            assertTrue(file.startsWith("client/guide/"), "Patchouli reached from " + file);
        }
        for (String file : importing("software.bernie.geckolib")) {
            assertTrue(file.startsWith("client/presentation/geo/"), "GeckoLib reached from " + file);
        }
    }

    @Test
    void commonCodeNeverLoadsClientCode() throws IOException {
        for (Path p : sources()) {
            String rel = JAVA.relativize(p).toString().replace('\\', '/');
            // Exempt by design (unchanged since 1.1): client-bound packets hand over to ClientPacketHandler only when handled on a
            // client, client mixins, and the mod constructor's DistExecutor call.
            if (rel.startsWith("client/") || rel.equals("ImmersiveBrewing.java") || rel.startsWith("mixin/")
                    || rel.startsWith("network/packet/") && rel.endsWith("S2C.java")) continue;
            String text = Files.readString(p);
            assertFalse(Pattern.compile("(?m)^import com\\.otectus\\.immersivebrewing\\.client\\.").matcher(text).find(),
                    rel + " imports client code");
        }
    }

    @Test
    void soundsAndSubtitlesMatchModSoundsRegistry() throws IOException {
        JsonObject sounds = json(ASSETS.resolve("sounds.json"));
        JsonObject en = json(ASSETS.resolve("lang/en_us.json"));
        assertTrue(sounds.has("kettle.settle"), "kettle.settle must exist in sounds.json");
        assertTrue(sounds.has("mortar.scrape"), "mortar.scrape must exist in sounds.json");
        for (String event : sounds.keySet()) {
            JsonObject entry = sounds.getAsJsonObject(event);
            String subtitle = entry.get("subtitle").getAsString();
            assertTrue(en.has(subtitle), "missing subtitle in en_us.json: " + subtitle);
            for (JsonElement s : entry.getAsJsonArray("sounds")) {
                String id = s.getAsJsonObject().get("name").getAsString().replace("immersive_brewing:", "");
                assertTrue(Files.exists(ASSETS.resolve("sounds/" + id + ".ogg")), "missing sound file: " + id);
            }
        }
        assertFalse(Files.exists(ASSETS.resolve("textures/rig")), "retired textures/rig directory must be absent");
        assertTrue(Files.exists(ASSETS.resolve("textures/block/station_mortar.png")));
        assertTrue(Files.exists(ASSETS.resolve("textures/block/station_rack.png")));
    }

    @Test
    void theOptionalLibrariesAreEnteredBehindTheirGates() throws IOException {
        String setup = Files.readString(JAVA.resolve("client/ClientSetup.java"));
        assertTrue(setup.contains("OptionalLibraries.ponder()"), "Ponder must be initialised only when it runs");
        String presentation = Files.readString(JAVA.resolve("client/presentation/Presentation.java"));
        assertTrue(presentation.contains("OptionalLibraries.bodyPoses()"), "body poses must start only with playerAnimator");
        String actor = Files.readString(JAVA.resolve("client/compat/ponder/BrewerActor.java"));
        assertTrue(actor.contains("OptionalLibraries.bodyPoses()"), "a demonstration's brewer may pose only with playerAnimator");
    }
}
