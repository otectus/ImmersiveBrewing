package com.otectus.immersivebrewing.test;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.potion.BrewingMetadata;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.testing.KettleBot;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;

import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.RACK;
import static com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity.TRAY;

/**
 * Milestone 4 (spec 10): the Batch Carrier moves exact stacks (foreign tags and brewing data included) between hands
 * and stations, keeps whatever does not fit, holds no inventory-bearing item, exposes a narrow six-slot handler and can
 * never enter a recipe or a station slot itself.
 */
@GameTestHolder(ImmersiveBrewing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CarrierGameTests {
    static ItemStack carrier(ItemStack... contents) {
        ItemStack carrier = new ItemStack(ModItems.BATCH_CARRIER.get());
        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < CarrierContents.SLOTS; i++) list.add(i < contents.length ? contents[i] : ItemStack.EMPTY);
        CarrierContents.write(carrier, list);
        return carrier;
    }

    static ItemStack gradedSwiftness(String label) {
        ItemStack stack = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.SWIFTNESS);
        BrewingMetadata.write(stack, new BrewingMetadata(80, 84, 83, 0x7L, 0, null, "Jade", null, label, null));
        stack.getOrCreateTag().putString("other_mod_data", "kept");
        return stack;
    }

    @GameTest(template = "empty")
    public static void loadingAKettleMovesExactStacks(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        ItemStack a = gradedSwiftness("A");
        ItemStack b = gradedSwiftness("B");
        ItemStack held = carrier(a.copy(), b.copy(), new ItemStack(Items.GLASS_BOTTLE, 2), a.copy(), b.copy(), a.copy());
        FakePlayer player = TestSupport.player(h, "Porter");
        kettle.inventory().setStackInSlot(RACK + 4, TestSupport.water());
        kettle.inventory().setStackInSlot(RACK + 5, TestSupport.water());
        ItemStack after = TestSupport.use(player, kettle, held);
        h.assertTrue(after.is(ModItems.BATCH_CARRIER.get()), "the carrier stays in hand");
        h.assertTrue(ItemStack.isSameItemSameTags(kettle.inventory().getStackInSlot(RACK), a)
                && ItemStack.isSameItemSameTags(kettle.inventory().getStackInSlot(RACK + 1), b), "exact stacks, foreign tags and brewing data included");
        h.assertTrue(TestSupport.count(kettle, RACK, 6, Items.POTION) == 6, "four loaded into the four free slots");
        List<ItemStack> left = CarrierContents.read(after);
        h.assertTrue(CarrierContents.count(after) == 3, "what did not fit stays in the carrier: " + left);
        h.assertTrue(left.stream().anyMatch(s -> s.is(Items.GLASS_BOTTLE) && s.getCount() == 2), "empty bottles are not loaded");
        h.assertTrue(left.stream().anyMatch(s -> ItemStack.isSameItemSameTags(s, a)), "the sixth potion is still there, unchanged");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void collectingFinishedBottles(GameTestHelper h) {
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        TestSupport.load(kettle, 3, 1, new ItemStack(Items.NETHER_WART), new ItemStack(Items.SUGAR));
        FakePlayer player = TestSupport.player(h, "Collector");
        TestSupport.openKettle(player, kettle);
        kettle.startBrew(player, TestSupport.plan(h, kettle, KettleGameTests.SWIFTNESS).key(), 1F, 1F);
        h.assertTrue(TestSupport.use(player, kettle, carrier()).is(ModItems.BATCH_CARRIER.get()) && CarrierContents.isEmpty(player.getMainHandItem()),
                "nothing to collect or load during a job");
        TestSupport.driveKettle(h, player, com.otectus.immersivebrewing.testing.KettleTender.competent());
        h.startSequence().thenWaitUntil(() -> h.assertTrue(kettle.ledger() == null, "still brewing")).thenExecute(() -> {
            List<ItemStack> expected = new ArrayList<>();
            for (int i = 0; i < 3; i++) expected.add(kettle.inventory().getStackInSlot(RACK + i).copy());
            ItemStack after = TestSupport.use(player, kettle, carrier());
            h.assertTrue(CarrierContents.count(after) == 3, "three finished bottles collected");
            h.assertTrue(TestSupport.count(kettle, RACK, 6, Items.POTION) == 0, "the rack is empty");
            List<ItemStack> inside = CarrierContents.read(after);
            for (ItemStack e : expected) {
                int wanted = expected.stream().filter(s -> ItemStack.isSameItemSameTags(s, e)).mapToInt(ItemStack::getCount).sum();
                int actual = inside.stream().filter(s -> ItemStack.isSameItemSameTags(s, e)).mapToInt(ItemStack::getCount).sum();
                h.assertTrue(actual == wanted, "every exact brewed identity and its count survived legal stacking");
            }
            h.assertTrue(kettle.comparatorSignal() == 0, "the output comparator falls to zero");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void nothingInventoryBearingFits(GameTestHelper h) {
        h.assertTrue(!CarrierContents.accepts(new ItemStack(ModItems.BATCH_CARRIER.get())), "no nested carriers");
        h.assertTrue(!CarrierContents.accepts(new ItemStack(ModItems.RECOVERY_BATCH.get())), "no recovery batches");
        h.assertTrue(!CarrierContents.accepts(new ItemStack(Items.SHULKER_BOX)), "no shulker boxes");
        h.assertTrue(!CarrierContents.accepts(new ItemStack(Items.BUNDLE)), "no bundles");
        h.assertTrue(!CarrierContents.accepts(new ItemStack(Items.SUGAR)), "no loose reagents");
        h.assertTrue(CarrierContents.accepts(TestSupport.water()) && CarrierContents.accepts(new ItemStack(Items.TIPPED_ARROW))
                && CarrierContents.accepts(new ItemStack(Items.GLASS_BOTTLE)), "potion containers do");

        ItemStack held = carrier();
        IItemHandler handler = held.getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(IllegalStateException::new);
        h.assertTrue(handler.getSlots() == 6, "six slots");
        h.assertTrue(handler.insertItem(0, new ItemStack(ModItems.BATCH_CARRIER.get()), false).getCount() == 1, "the handler refuses a carrier");
        h.assertTrue(handler.insertItem(0, TestSupport.water(), true).isEmpty() && CarrierContents.isEmpty(held), "simulation writes nothing");
        h.assertTrue(handler.insertItem(0, TestSupport.water(), false).isEmpty() && CarrierContents.count(held) == 1, "execution writes the carrier");
        h.assertTrue(handler.insertItem(0, gradedSwiftness("X"), false).getCount() == 1, "a different stack does not merge into an occupied slot");
        h.assertTrue(handler.extractItem(0, 1, false).is(Items.POTION) && CarrierContents.isEmpty(held), "and it comes back out");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void theCarrierNeverEntersARecipeOrStation(GameTestHelper h) {
        ItemStack held = carrier(TestSupport.water());
        h.assertTrue(!net.minecraftforge.common.brewing.BrewingRecipeRegistry.isValidIngredient(held)
                && !net.minecraftforge.common.brewing.BrewingRecipeRegistry.isValidInput(held), "not a brewing ingredient or input");
        BrewersKettleBlockEntity kettle = TestSupport.kettle(h);
        h.assertTrue(!kettle.inventory().isItemValid(TRAY, held) && !kettle.inventory().isItemValid(RACK, held), "not a Kettle tray or rack item");
        ApothecaryMortarBlockEntity mortar = TestSupport.mortar(h, new BlockPos(1, 1, 1));
        h.assertTrue(!mortar.inventory().isItemValid(ApothecaryMortarBlockEntity.INPUT, held), "not a Mortar reagent");
        h.setBlock(new BlockPos(7, 1, 7), com.otectus.immersivebrewing.registry.ModBlocks.ALEMBIC.get());
        AlembicBlockEntity alembic = (AlembicBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(7, 1, 7)));
        h.assertTrue(!alembic.inventory().isItemValid(AlembicBlockEntity.INPUT, held), "not an Alembic input");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void theAlembicLoadsAndCollectsToo(GameTestHelper h) {
        AlembicBlockEntity alembic = TestSupport.alembic(h);
        alembic.inventory().setStackInSlot(AlembicBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
        ItemStack awkward = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.AWKWARD);
        FakePlayer player = TestSupport.player(h, "Hauler");
        ItemStack held = TestSupport.use(player, alembic, carrier(awkward.copy(), awkward.copy(), awkward.copy()));
        h.assertTrue(CarrierContents.isEmpty(held) && TestSupport.count(alembic, AlembicBlockEntity.INPUT, 6, Items.POTION) == 3, "three loaded into the still");
        TestSupport.openAlembic(player, alembic);
        alembic.startReclamation(player);
        h.assertTrue(alembic.ledger() != null, "reclaiming");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(alembic.ledger() == null, "still reclaiming")).thenExecute(() -> {
            ItemStack after = TestSupport.use(player, alembic, carrier());
            h.assertTrue(CarrierContents.count(after) == 3 && CarrierContents.read(after).get(0).is(Items.GLASS_BOTTLE), "the bottles were collected");
            h.assertTrue(TestSupport.count(alembic, AlembicBlockEntity.OUTPUT, 6, ModItems.SPENT_ALCHEMICAL_SALT.get()) == 1,
                    "the salt is not a potion container and stays");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void selectedPotionEquipsWithoutInventoryLoss(GameTestHelper h) {
        FakePlayer player = TestSupport.player(h, "Equipper");
        ItemStack selected = gradedSwiftness("Selected");
        ItemStack displaced = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
        ItemStack held = carrier(selected.copy());
        CarrierContents.setSelected(held, 0);
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, held);
        player.getInventory().setItem(1, displaced.copy());
        for (int i = 2; i < 9; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));

        h.assertTrue(BatchCarrierItem.equipSelected(player, net.minecraft.world.InteractionHand.MAIN_HAND) == BatchCarrierItem.EquipResult.EQUIPPED,
                "a full hotbar safely swaps with another potion stack");
        h.assertTrue(ItemStack.isSameItemSameTags(player.getInventory().getItem(1), selected), "the exact selected potion moved to the hotbar");
        h.assertTrue(player.getInventory().selected == 1 && ItemStack.isSameItemSameTags(player.getMainHandItem(), selected),
                "equip also selects the exact potion in the active hotbar");
        h.assertTrue(ItemStack.isSameItemSameTags(CarrierContents.read(player.getInventory().getItem(0)).get(0), displaced), "the displaced potion moved into the vacated carrier slot");
        for (int i = 2; i < 9; i++) h.assertTrue(player.getInventory().getItem(i).getCount() == 64, "unrelated full slot " + i + " was untouched");

        ItemStack offhand = carrier(gradedSwiftness("Offhand"));
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, offhand);
        player.getInventory().setItem(2, ItemStack.EMPTY);
        ItemStack offhandExpected = CarrierContents.read(offhand).get(0).copy();
        h.assertTrue(BatchCarrierItem.equipSelected(player, net.minecraft.world.InteractionHand.OFF_HAND) == BatchCarrierItem.EquipResult.EQUIPPED
                && ItemStack.isSameItemSameTags(player.getMainHandItem(), offhandExpected), "offhand carriers select a real free hotbar slot");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void emptySelectionStopsAndFutureMetadataIsPreserved(GameTestHelper h) {
        FakePlayer player = TestSupport.player(h, "Careful");
        ItemStack held = carrier(ItemStack.EMPTY, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.POISON), gradedSwiftness("Safe"));
        CarrierContents.setSelected(held, 0);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, held);
        h.assertTrue(BatchCarrierItem.equipSelected(player, net.minecraft.world.InteractionHand.OFF_HAND) == BatchCarrierItem.EquipResult.EMPTY_SELECTION,
                "an exhausted selection stops by default");
        CarrierContents.Meta meta = CarrierContents.meta(held);
        CarrierContents.writeMeta(held, new CarrierContents.Meta(0, "Caves", meta.labelColor(), 2, true, CarrierContents.read(held)));
        h.assertTrue(BatchCarrierItem.equipSelected(player, net.minecraft.world.InteractionHand.OFF_HAND) == BatchCarrierItem.EquipResult.EQUIPPED,
                "opt-in advancement finds a safe stack");
        h.assertTrue(PotionUtils.getPotion(player.getInventory().getItem(0)) == Potions.SWIFTNESS, "auto-advance skipped the harmful potion");
        h.assertTrue(CarrierContents.meta(held).selected() == 2 && CarrierContents.isMissing(held, 2), "selection and missing loadout survive on the item");

        ItemStack future = carrier(TestSupport.water());
        net.minecraft.nbt.CompoundTag payload = new net.minecraft.nbt.CompoundTag();
        payload.putInt("schema", CarrierContents.SCHEMA + 1);
        payload.putString("future", "keep");
        future.getOrCreateTag().put(CarrierContents.META_KEY, payload.copy());
        h.assertTrue(!CarrierContents.setSelected(future, 4) && future.getTag().getCompound(CarrierContents.META_KEY).equals(payload),
                "unknown newer preferences are preserved byte-for-byte");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void twentyFourBitLabelColorSurvivesShortDataSyncAndCyclesCleanly(GameTestHelper h) {
        int[] presetColors = {0x8B5A2B, 0xA33B32, 0xC07A24, 0xD2B84B, 0x3B7A57, 0x315A91, 0x684A91, 0xE0E0E0};
        FakePlayer player = TestSupport.player(h, "ColorSync");
        ItemStack held = carrier();
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        var menu = new com.otectus.immersivebrewing.menu.BatchCarrierMenu(1, player.getInventory(), net.minecraft.world.InteractionHand.MAIN_HAND);
        player.containerMenu = menu;
        try {
            for (int rgb : presetColors) {
                boolean applied = new com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S(
                        1, com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S.Action.SET_COLOR, rgb | 0xFF000000, "").apply(player);
                h.assertTrue(applied, "SET_COLOR applied for 0x" + Integer.toHexString(rgb));
                menu.broadcastChanges();
                for (int i = 0; i < menu.containerDataCount(); i++) {
                    menu.setData(i, (short) menu.containerData(i));
                }
                h.assertTrue(menu.labelColor() == rgb, "24-bit label color survived signed 16-bit sync: expected 0x"
                        + Integer.toHexString(rgb) + ", got 0x" + Integer.toHexString(menu.labelColor()));
            }
            new com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S(
                    1, com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S.Action.SET_COLOR, 0xFF123456, "").apply(player);
            menu.broadcastChanges();
            for (int i = 0; i < menu.containerDataCount(); i++) {
                menu.setData(i, (short) menu.containerData(i));
            }
            h.assertTrue(menu.labelColor() == 0x123456, "arbitrary 24-bit color masked to 0xFFFFFF and preserved");
        } finally {
            player.containerMenu = player.inventoryMenu;
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void detachedMenuExternalMutationAndCorruptCarrierStaySafe(GameTestHelper h) {
        FakePlayer player = TestSupport.player(h, "CarrierSafe");
        ItemStack held = carrier();
        ItemStack swift = gradedSwiftness("Orig");
        List<ItemStack> init = CarrierContents.read(held);
        init.set(0, swift.copy());
        CarrierContents.write(held, init);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        var menu = new com.otectus.immersivebrewing.menu.BatchCarrierMenu(2, player.getInventory(), net.minecraft.world.InteractionHand.MAIN_HAND);
        player.containerMenu = menu;
        try {
            // Equip from same open carrier is blocked (§3.4).
            h.assertTrue(BatchCarrierItem.equipSelected(player, net.minecraft.world.InteractionHand.MAIN_HAND) == BatchCarrierItem.EquipResult.BUSY,
                    "equipSelected blocked while carrier menu is open for that stack");

            // External concurrent mutation invalidates the menu; closing must NOT overwrite the external edit (P0-2).
            ItemStack external = gradedSwiftness("External");
            List<ItemStack> extList = CarrierContents.read(held);
            extList.set(1, external.copy());
            CarrierContents.write(held, extList);
            h.assertTrue(!menu.stillValid(player), "external contents mutation invalidates menu");
            menu.removed(player);
            h.assertTrue(ItemStack.matches(CarrierContents.read(held).get(1), external),
                    "closing invalidated menu never overwrote external mutation");

            // Replacing carrier in hand with another carrier invalidates a fresh menu.
            ItemStack second = carrier();
            var menu2 = new com.otectus.immersivebrewing.menu.BatchCarrierMenu(3, player.getInventory(), net.minecraft.world.InteractionHand.MAIN_HAND);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, second);
            h.assertTrue(!menu2.stillValid(player), "replacing held carrier invalidates menu");
            menu2.removed(player);
            h.assertTrue(CarrierContents.isEmpty(second), "closing menu after swap never flushes old carrier contents into replacement");
        } finally {
            player.containerMenu = player.inventoryMenu;
        }

        // Duplicate slot entry & unavailable item ID are detected read-only with raw NBT preserved (§3.4).
        ItemStack dup = carrier();
        net.minecraft.nbt.ListTag dupList = new net.minecraft.nbt.ListTag();
        net.minecraft.nbt.CompoundTag e1 = swift.save(new net.minecraft.nbt.CompoundTag());
        e1.putByte("Slot", (byte) 0);
        net.minecraft.nbt.CompoundTag e2 = swift.save(new net.minecraft.nbt.CompoundTag());
        e2.putByte("Slot", (byte) 0);
        dupList.add(e1);
        dupList.add(e2);
        dup.getOrCreateTag().put(CarrierContents.KEY, dupList);
        h.assertTrue(!CarrierContents.isWritable(dup), "duplicate slot carrier is read-only");
        net.minecraft.nbt.CompoundTag rawBefore = dup.getTag().copy();
        h.assertTrue(!CarrierContents.tryWrite(dup, List.of()), "write refused on duplicate-slot carrier");
        h.assertTrue(dup.getTag().equals(rawBefore), "raw NBT preserved untouched on duplicate-slot carrier");

        ItemStack missingId = carrier();
        net.minecraft.nbt.ListTag missList = new net.minecraft.nbt.ListTag();
        net.minecraft.nbt.CompoundTag me = new net.minecraft.nbt.CompoundTag();
        me.putByte("Slot", (byte) 0);
        me.putString("id", "missingmod:ghost_flask");
        me.putByte("Count", (byte) 1);
        missList.add(me);
        missingId.getOrCreateTag().put(CarrierContents.KEY, missList);
        h.assertTrue(!CarrierContents.isWritable(missingId), "missing-item carrier is read-only");
        h.assertTrue("recovery.immersive_brewing.missing_item".equals(CarrierContents.inspect(missingId).reasonKey()),
                "missing-item reason reported");

        // Resolvable item that later lost its storage tag stays readable and safely withdrawable (never auto-deleted).
        ItemStack legacyTagLost = carrier();
        net.minecraft.nbt.ListTag tagLostList = new net.minecraft.nbt.ListTag();
        net.minecraft.nbt.CompoundTag appleTag = new ItemStack(Items.APPLE).save(new net.minecraft.nbt.CompoundTag());
        appleTag.putByte("Slot", (byte) 0);
        tagLostList.add(appleTag);
        legacyTagLost.getOrCreateTag().put(CarrierContents.KEY, tagLostList);
        h.assertTrue(CarrierContents.isWritable(legacyTagLost), "resolvable item that lost storage tag remains writable for withdrawal");
        h.assertTrue(CarrierContents.read(legacyTagLost).get(0).is(Items.APPLE), "resolvable non-tag item is preserved for safe withdrawal");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void curiosCheckedCommitFailsClosedWithoutMutatingHotbar(GameTestHelper h) {
        FakePlayer player = TestSupport.player(h, "CurioFailClosed");
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, ItemStack.EMPTY);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);

        ItemStack curioCarrier = carrier();
        ItemStack swift = gradedSwiftness("CurioSwift");
        List<ItemStack> c = CarrierContents.read(curioCarrier);
        c.set(0, swift.copy());
        CarrierContents.write(curioCarrier, c);

        // 1. Rejected Curios write fails closed before granting the hotbar half (P0-1).
        try {
            com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.testOverride = p -> p == player
                    ? new com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.EquippedCarrier(
                    "belt", 0, curioCarrier.copy(), (t, expected, updated) ->
                            com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.CommitStatus.REJECTED)
                    : null;
            BatchCarrierItem.EquipResult res = BatchCarrierItem.equipSelected(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(res == BatchCarrierItem.EquipResult.SOURCE_CHANGED, "rejected curio write fails closed: " + res);
            h.assertTrue(player.getInventory().getItem(0).isEmpty(), "hotbar received no duplicate potion on rejected curio write");
        } finally {
            com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.testOverride = null;
        }
        h.succeed();
    }

    private CarrierGameTests() {}
}
