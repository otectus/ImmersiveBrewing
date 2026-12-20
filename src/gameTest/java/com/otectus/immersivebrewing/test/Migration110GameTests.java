package com.otectus.immersivebrewing.test;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.batch.JobLedger;
import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.guide.PlayerGuide;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.KitData;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Migration checks backed by immutable 1.0.2 world payloads; see the adjacent provenance manifest.
 * <p>NeoForge 1.21.1: 1.0.2 worlds only ever existed on Forge 1.20.1, and their potion, kit, carrier and ledger payloads are
 * pre-component item NBT that this branch does not read. The Forge suite's three item-payload cases are therefore not
 * ported; the version-independent guide migration and the provenance check are.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class Migration110GameTests {
    private static final String ROOT = "/migration/1_0_2/";

    @GameTest(template = "empty")
    public static void actualGuideMigratesOnceWithoutDiscardingLegacyResult(GameTestHelper h) {
        CompoundTag guide = fixture("showcase_guide.snbt");
        ItemStack notebook = TestSupport.loadStack(fixture("showcase_notebook.snbt"));
        h.assertTrue(notebook.is(ModItems.BREWERS_NOTEBOOK.get()) && notebook.getComponentsPatch().isEmpty(),
                "the captured dropped 1.0.2 Notebook item remains an ordinary untagged Notebook");
        CompoundTag legacyResult = guide.getCompound("last").copy();
        h.assertTrue(!guide.contains("dataVersion") && !guide.contains("history") && !guide.contains("filter"),
                "fixture is the unmigrated 1.0.2 guide payload");
        PlayerGuide.migrate(guide);
        h.assertTrue(guide.getInt("dataVersion") == PlayerGuide.DATA_VERSION && guide.getByte("servings") == 3,
                "migration installs the current version and the historical three-serving default");
        h.assertTrue(guide.contains("history", Tag.TAG_LIST) && guide.getList("history", Tag.TAG_COMPOUND).isEmpty()
                        && "all".equals(guide.getString("filter")),
                "new journal fields receive safe defaults");
        h.assertTrue(guide.getCompound("last").equals(legacyResult),
                "the complete old result explanation, including phase/addition fields unknown to migration, is unchanged");
        CompoundTag firstSave = parse(guide.toString(), "first guide save");
        PlayerGuide.migrate(firstSave);
        h.assertTrue(firstSave.equals(guide), "a reload and second migration are idempotent after the first save");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void migrationFixtureProvenanceShipsWithTests(GameTestHelper h) {
        String provenance = resource("provenance.json");
        h.assertTrue(provenance.contains("ModVersion=1.0.2") && provenance.contains("53bcb5b27f2cd123eca5d426bc9bbbdccdbbbb48"),
                "fixtures record runtime version evidence and the baseline commit");
        h.assertTrue(provenance.contains("No retained 1.0.2 world contained a non-empty carrier"),
                "known gaps are stated rather than represented as runtime captures");
        h.succeed();
    }

    private static int totalItems(ListTag stacks) {
        int total = 0;
        for (int i = 0; i < stacks.size(); i++) total += LedgerCodec.loadStack(stacks.getCompound(i)).getCount();
        return total;
    }

    private static int totalReserved(ListTag reserved) {
        int total = 0;
        for (int i = 0; i < reserved.size(); i++) total += LedgerCodec.loadStack(reserved.getCompound(i).getCompound("stack")).getCount();
        return total;
    }

    private static CompoundTag fixture(String name) {
        return parse(resource(name), name);
    }

    private static CompoundTag parse(String text, String description) {
        try {
            return TagParser.parseTag(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("invalid migration fixture " + description, e);
        }
    }

    private static String resource(String name) {
        try (InputStream in = Migration110GameTests.class.getResourceAsStream(ROOT + name)) {
            if (in == null) throw new IllegalStateException("missing migration fixture " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not read migration fixture " + name, e);
        }
    }

    private Migration110GameTests() {}
}
