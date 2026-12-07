package com.otectus.immersivebrewing.client.compat.ponder;

import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.ApothecaryMortarBlockEntity;
import com.otectus.immersivebrewing.blockentity.BrewersKettleBlockEntity;
import com.otectus.immersivebrewing.client.guide.Lessons;
import com.otectus.immersivebrewing.client.presentation.anim.BrewerClip;
import com.otectus.immersivebrewing.minigame.preparation.PreparationMode;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.registry.ModItems;
import com.otectus.immersivebrewing.workshop.KettleProcess;
import com.otectus.immersivebrewing.workshop.ReactionFamily;
import com.otectus.immersivebrewing.workshop.WorkshopKind;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.PonderStoryBoard;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import java.util.List;

/**
 * Every demonstration's storyboard. Each shows the real operation (the pure processes, through {@link DemoBench}) on the
 * stations of Ponder's own level, with a failure and its recovery where the lesson is about one. Captions are
 * {@code immersive_brewing.ponder.shared.<lesson>.<n>} in the lang files; tools/generate_book.py checks that each storyboard
 * method shows every caption of its lesson and none past them. Long waits are shortened, and the captions say so.
 *
 * <p>Nothing here opens a working view, claims a part, sends an intent, moves a real item, records history or awards
 * anything: the stations and stacks are the demonstration level's, and every change is a Ponder instruction.</p>
 */
final class LessonScenes {
    private LessonScenes() {}

    static PonderStoryBoard scene(Lessons lesson) {
        return switch (lesson) {
            case FIRST_BREW -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::firstBrew);
            case CHOOSING_ROUTE -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::choosingRoute);
            case PREPARED_REAGENTS -> SceneKit.board(lesson, SceneKit.Layout.WORKSHOP, LessonScenes::preparedReagents);
            case PREPARATION_MATERIALS -> SceneKit.board(lesson, SceneKit.Layout.MORTAR, LessonScenes::preparationMaterials);
            case HEAT_AND_SETTLING -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::heatAndSettling);
            case REACTION_FAMILIES -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::reactionFamilies);
            case PADDLE_POSTURE -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::paddlePosture);
            case CONTROLLED_TRANSFERS -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::controlledTransfers);
            case CONTAINER_FINISHING -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::containerFinishing);
            case PURIFICATION -> SceneKit.board(lesson, SceneKit.Layout.ALEMBIC, LessonScenes::purification);
            case RECLAMATION -> SceneKit.board(lesson, SceneKit.Layout.ALEMBIC, LessonScenes::reclamation);
            case RACK_AND_CARRIER -> SceneKit.board(lesson, SceneKit.Layout.RACK, LessonScenes::rackAndCarrier);
            case QUALITY_IN_PRACTICE -> SceneKit.board(lesson, SceneKit.Layout.WORKSHOP, LessonScenes::qualityInPractice);
            case COOPERATIVE_BREWING -> SceneKit.board(lesson, SceneKit.Layout.COOPERATION, LessonScenes::cooperativeBrewing);
            case SEAL_AND_RECOVER -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::sealAndRecover);
            case BLOCKED_OUTPUT -> SceneKit.board(lesson, SceneKit.Layout.ALEMBIC, LessonScenes::blockedOutput);
            case STAND_MODES -> SceneKit.board(lesson, SceneKit.Layout.STANDS, LessonScenes::standModes);
            case AUTOMATION -> SceneKit.board(lesson, SceneKit.Layout.AUTOMATION, LessonScenes::automation);
            case OPTIONAL_INTEGRATIONS -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::optionalIntegrations);
            case ACCESS_AND_CONTROLS -> SceneKit.board(lesson, SceneKit.Layout.KETTLE, LessonScenes::accessAndControls);
        };
    }

    // ------------------------------------------------------------------------------------------------ helpers

    static ItemStack potion(Holder<Potion> potion) {
        return PotionContents.createItemStack(Items.POTION, potion);
    }

    private static ItemStack stack(Item item, int count) {
        return new ItemStack(item, count);
    }

    /** The supplies of a first Swiftness batch, staged at the kettle (display copies in the demonstration level). */
    private static void stageSwiftness(SceneKit k) {
        for (int i = 0; i < 3; i++) k.put(k.kettle(), BrewersKettleBlockEntity.RACK + i, potion(Potions.WATER));
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, stack(Items.NETHER_WART, 1));
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY + 1, stack(Items.SUGAR, 1));
        k.put(k.kettle(), BrewersKettleBlockEntity.FUEL, stack(Items.BLAZE_POWDER, 1));
        k.put(k.kettle(), BrewersKettleBlockEntity.PADDLE, new ItemStack(ModItems.WOODEN_BREWING_PADDLE.get()));
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
    }

    /** The staged bottles and doses move into the batch (the job owns them now). */
    private static void begin(SceneKit k) {
        for (int i = 0; i < 3; i++) k.put(k.kettle(), BrewersKettleBlockEntity.RACK + i, ItemStack.EMPTY);
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, ItemStack.EMPTY);
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY + 1, ItemStack.EMPTY);
    }

    private static DemoBench.Kettle swiftness(ReactionFamily family) {
        return new DemoBench.Kettle(family, 3, potion(Potions.WATER), potion(Potions.SWIFTNESS), List.of(Items.NETHER_WART, Items.SUGAR),
                PotionContentsService.colorRgb(potion(Potions.WATER)),
                PotionContentsService.colorRgb(potion(Potions.AWKWARD)),
                PotionContentsService.colorRgb(potion(Potions.SWIFTNESS)));
    }

    /** A complete scripted batch: three pours, burner, two doses with stirring and rests, a settle (shortened). */
    private static Timeline<DemoBench.Kettle> wholeBatch() {
        return new Timeline<DemoBench.Kettle>()
                .at(0, d -> d.process.pour(0)).at(14, d -> d.process.pour(1)).at(28, d -> d.process.pour(2))
                .at(40, d -> d.process.setBurner(5))
                .at(130, d -> d.process.dose(0)).at(136, d -> d.stirring = true).at(240, d -> d.stirring = false)
                .at(330, d -> d.process.dose(1)).at(336, d -> d.stirring = true).at(440, d -> d.stirring = false)
                .at(460, d -> d.process.setBurner(2))
                .fast(40, 130, 3).fast(240, 330, 4).fast(460, 560, 6);
    }

    private static void finishBottles(SceneKit k, Holder<Potion> result) {
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        for (int i = 0; i < 3; i++) k.put(k.kettle(), BrewersKettleBlockEntity.RACK + i, potion(result));
    }

    // ------------------------------------------------------------------------------------------------ first steps

    private static void firstBrew(SceneKit k) {
        stageSwiftness(k);
        k.brewer(k.kettle());
        k.pose(BrewerClip.KETTLE_READY);
        k.say(0, k.tray());
        k.mark(k.book(), 0.2, PonderPalette.WHITE, 60);
        k.say(1, k.book());
        begin(k);
        k.drive(k.kettle(), 560, () -> swiftness(ReactionFamily.GENERIC), wholeBatch().run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
        k.act(BrewerClip.POUR_BOTTLE);
        k.idle(40);
        k.act(BrewerClip.BURNER_TURN);
        k.say(2, k.burner());
        k.act(BrewerClip.DOSE_TIP);
        k.pose(BrewerClip.KETTLE_STIR);
        k.say(3, k.vessel());
        k.pose(BrewerClip.KETTLE_READY);
        k.idle(60);
        k.act(BrewerClip.DOSE_TIP);
        k.pose(BrewerClip.KETTLE_STIR);
        k.say(4, k.vessel());
        k.pose(BrewerClip.KETTLE_READY);
        k.act(BrewerClip.BURNER_TURN);
        k.good(5, k.vessel());
        k.idle(20);
        finishBottles(k, Potions.SWIFTNESS);
        k.act(BrewerClip.FILL_TAKE);
        k.good(6, k.spout());
        k.success(k.kettle());
        k.note(7);
    }

    private static void choosingRoute(SceneKit k) {
        stageSwiftness(k);
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY + 1, ItemStack.EMPTY);
        k.brewer(k.kettle());
        k.pose(BrewerClip.KETTLE_READY);
        k.say(0, k.book());
        k.mark(k.tray(), 0.25, PonderPalette.WHITE, 80);
        k.say(1, k.tray());
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY + 1, stack(Items.SUGAR, 1));
        k.click(k.book(), 40, null);
        k.say(2, k.book());
        k.bad(3, k.rail());
        k.say(4, k.book());
        for (int i = 0; i < 3; i++) k.put(k.kettle(), BrewersKettleBlockEntity.RACK + i, potion(Potions.AWKWARD));
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, ItemStack.EMPTY);
        k.good(5, k.rail());
    }

    private static void preparedReagents(SceneKit k) {
        k.put(k.mortar(), ApothecaryMortarBlockEntity.INPUT, stack(Items.SUGAR, 4));
        k.present(k.mortar(), DemoBench.idle(WorkshopKind.MORTAR));
        k.brewer(k.mortar());
        k.pose(BrewerClip.MORTAR_READY);
        k.say(0, k.bowl());
        k.put(k.mortar(), ApothecaryMortarBlockEntity.INPUT, ItemStack.EMPTY);
        k.drive(k.mortar(), 200, () -> new DemoBench.Mortar(PreparationMode.CRYSTALLINE, new ItemStack(Items.SUGAR), 4, 0.6, 0.78),
                new Timeline<DemoBench.Mortar>().at(0, d -> d.hands = DemoBench.Mortar.Hands.PRESS).at(20, d -> d.hands = DemoBench.Mortar.Hands.GRIND)
                        .at(150, d -> d.hands = DemoBench.Mortar.Hands.FOLD).at(185, d -> d.hands = DemoBench.Mortar.Hands.REST)
                        .fast(20, 150, 2).run(DemoBench.Mortar::advance), DemoBench.Mortar::snapshot);
        k.pose(BrewerClip.MORTAR_GRIND);
        k.say(1, k.bowl());
        k.pose(BrewerClip.MORTAR_READY);
        k.act(BrewerClip.MORTAR_COLLECT);
        k.present(k.mortar(), DemoBench.idle(WorkshopKind.MORTAR));
        k.put(k.mortar(), ApothecaryMortarBlockEntity.OUTPUT, new ItemStack(ModItems.PREPARED_REAGENT_KIT.get(), 4));
        k.good(2, k.cup());
        k.say(3, k.cup());
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, new ItemStack(ModItems.PREPARED_REAGENT_KIT.get(), 1));
        k.note(4);
    }

    private static void preparationMaterials(SceneKit k) {
        k.brewer(k.mortar());
        Object[][] families = {{PreparationMode.CRYSTALLINE, Items.SUGAR}, {PreparationMode.FIBROUS, Items.NETHER_WART},
                {PreparationMode.SOFT, Items.SPIDER_EYE}, {PreparationMode.BRITTLE, Items.GLOWSTONE_DUST}, {PreparationMode.LIQUID, Items.MAGMA_CREAM}};
        for (int f = 0; f < families.length; f++) {
            PreparationMode mode = (PreparationMode) families[f][0];
            Item item = (Item) families[f][1];
            boolean pressFirst = mode == PreparationMode.CRYSTALLINE || mode == PreparationMode.BRITTLE || mode == PreparationMode.SOFT;
            k.drive(k.mortar(), 120, () -> new DemoBench.Mortar(mode, new ItemStack(item), 3, 0.55, 0.75),
                    new Timeline<DemoBench.Mortar>().at(0, d -> d.hands = pressFirst ? DemoBench.Mortar.Hands.PRESS : DemoBench.Mortar.Hands.GRIND)
                            .at(16, d -> d.hands = mode == PreparationMode.LIQUID ? DemoBench.Mortar.Hands.FOLD : DemoBench.Mortar.Hands.GRIND)
                            .at(70, d -> d.effort = 0.95).at(90, d -> d.hands = DemoBench.Mortar.Hands.FOLD).at(110, d -> d.hands = DemoBench.Mortar.Hands.REST)
                            .fast(16, 90, 3).run(DemoBench.Mortar::advance), DemoBench.Mortar::snapshot);
            k.pose(mode == PreparationMode.LIQUID || mode == PreparationMode.FIBROUS ? BrewerClip.MORTAR_SCRAPE : BrewerClip.MORTAR_GRIND);
            if (f == 0) k.say(0, k.bowl());
            else if (f == 1) k.say(1, k.bowl());
            else if (f == 2) k.say(2, k.bowl());
            else if (f == 3) k.bad(3, k.bowl());
            else k.bad(4, k.bowl());
            k.idle(30);
        }
        k.pose(BrewerClip.MORTAR_READY);
        k.note(5);
    }

    // ------------------------------------------------------------------------------------------------ the kettle

    private static void heatAndSettling(SceneKit k) {
        k.brewer(k.kettle());
        k.pose(BrewerClip.KETTLE_READY);
        k.drive(k.kettle(), 520, () -> swiftness(ReactionFamily.GENERIC), new Timeline<DemoBench.Kettle>()
                .at(0, d -> { d.process.pour(0); d.process.pour(1); d.process.pour(2); }).at(10, d -> d.process.setBurner(4))
                .at(140, d -> d.process.setBurner(KettleProcess.BURNER_STEPS)).at(230, d -> d.process.setBurner(4))
                .at(250, d -> d.process.dose(0)).at(255, d -> { d.stirring = true; d.speed = 3.2; }).at(330, d -> { d.stirring = false; d.speed = 1.4; })
                .at(340, d -> d.process.setBurner(2)).fast(10, 130, 2).fast(340, 520, 4).run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
        k.act(BrewerClip.BURNER_TURN);
        k.say(0, k.burner());
        k.say(1, k.vessel());
        k.act(BrewerClip.BURNER_TURN);
        k.bad(2, k.vessel());
        k.pose(BrewerClip.KETTLE_STIR);
        k.bad(3, k.vessel());
        k.pose(BrewerClip.KETTLE_READY);
        k.good(4, k.vessel());
        k.idle(40);
    }

    private static void reactionFamilies(SceneKit k) {
        k.brewer(k.kettle());
        ReactionFamily[] all = ReactionFamily.values();
        for (int f = 0; f < all.length; f++) {
            ReactionFamily family = all[f];
            boolean deep = family == ReactionFamily.DENSE_SEDIMENT || family == ReactionFamily.MAGMA_STREAKS;
            k.drive(k.kettle(), 100, () -> swiftness(family), new Timeline<DemoBench.Kettle>()
                    .at(0, d -> { d.process.pour(0); d.process.pour(1); d.process.pour(2); d.process.setBurner(5); })
                    .at(20, d -> d.process.dose(0)).at(24, d -> { d.stirring = true; d.deep = deep; d.speed = family == ReactionFamily.LIGHT_FOAM
                            || family == ReactionFamily.SUSPENDED_BUBBLES ? 3.0 : 1.4; })
                    .at(70, d -> { d.stirring = false; d.process.setBurner(2); })
                    .fast(0, 20, 6).fast(70, 100, 4).run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
            k.pose(deep ? BrewerClip.KETTLE_STIR_DEEP : BrewerClip.KETTLE_STIR);
            k.say(f, k.vessel()); /* captions 0..8 */
            k.idle(10);
        }
        k.pose(BrewerClip.KETTLE_READY);
        k.note(9);
    }

    private static void paddlePosture(SceneKit k) {
        k.brewer(k.kettle());
        k.drive(k.kettle(), 420, () -> swiftness(ReactionFamily.DENSE_SEDIMENT), new Timeline<DemoBench.Kettle>()
                .at(0, d -> { d.process.pour(0); d.process.pour(1); d.process.pour(2); d.process.setBurner(5); })
                .at(10, d -> d.process.dose(0)).at(14, d -> d.stirring = true).at(110, d -> d.deep = true)
                .at(300, d -> d.speed = 2.4).at(380, d -> d.stirring = false).fast(0, 10, 8).run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
        k.pose(BrewerClip.KETTLE_STIR);
        k.say(0, k.vessel());
        k.pose(BrewerClip.KETTLE_STIR_DEEP);
        k.say(1, k.vessel());
        k.good(2, k.vessel());
        k.say(3, k.vessel());
        k.pose(BrewerClip.KETTLE_READY);
        k.note(4);
    }

    private static void controlledTransfers(SceneKit k) {
        stageSwiftness(k);
        k.brewer(k.kettle());
        k.pose(BrewerClip.CARRY_HOLD);
        k.holding(potion(Potions.WATER));
        k.say(0, k.rail());
        k.put(k.kettle(), BrewersKettleBlockEntity.RACK, ItemStack.EMPTY);
        k.drive(k.kettle(), 140, () -> swiftness(ReactionFamily.GENERIC), new Timeline<DemoBench.Kettle>()
                .at(0, d -> d.process.pour(0)).at(70, d -> d.process.pour(1)).at(84, d -> d.process.pour(2))
                .run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
        k.act(BrewerClip.POUR_BOTTLE);
        k.holding(ItemStack.EMPTY);
        k.say(1, k.vessel());
        k.bad(2, k.rail());
        k.pose(BrewerClip.KETTLE_READY);
        k.say(3, k.rail());
        k.note(4);
        finishBottles(k, Potions.SWIFTNESS);
        k.act(BrewerClip.FILL_TAKE);
        k.good(5, k.spout());
    }

    private static void containerFinishing(SceneKit k) {
        for (int i = 0; i < 3; i++) k.put(k.kettle(), BrewersKettleBlockEntity.RACK + i, potion(Potions.SWIFTNESS));
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.brewer(k.kettle());
        k.pose(BrewerClip.KETTLE_READY);
        k.say(0, k.rail());
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, stack(Items.GUNPOWDER, 1));
        k.act(BrewerClip.STATION_PLACE);
        k.say(1, k.tray());
        k.act(BrewerClip.SEAL_CLOSE);
        k.note(2);
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, ItemStack.EMPTY);
        for (int i = 0; i < 3; i++) {
            ItemStack splash = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS);
            k.put(k.kettle(), BrewersKettleBlockEntity.RACK + i, splash);
        }
        k.good(3, k.rail());
    }

    // ------------------------------------------------------------------------------------------------ the alembic

    private static void purification(SceneKit k) {
        k.brewer(k.alembic());
        k.pose(BrewerClip.ALEMBIC_READY);
        k.act(BrewerClip.ALEMBIC_CHARGE);
        k.say(0, k.charge());
        k.drive(k.alembic(), 620, () -> new DemoBench.Alembic(potion(Potions.SWIFTNESS), 3, 55), new Timeline<DemoBench.Alembic>()
                .at(0, d -> { d.process.setBurner(3); d.process.setValve(2); d.process.setDiverter(false); })
                .at(200, d -> d.process.setDiverter(true)).at(470, d -> d.process.setDiverter(false))
                .fast(0, 620, 2).run(d -> d.steps(1)), DemoBench.Alembic::snapshot);
        k.act(BrewerClip.ALEMBIC_VALVE);
        k.say(1, k.waste());
        k.act(BrewerClip.ALEMBIC_DIVERTER);
        k.say(2, k.diverter());
        k.good(3, k.receiver());
        k.act(BrewerClip.ALEMBIC_DIVERTER);
        k.bad(4, k.waste());
        k.note(5);
        k.note(6);
    }

    private static void reclamation(SceneKit k) {
        k.present(k.alembic(), DemoBench.reclaiming(0, false));
        k.brewer(k.alembic());
        k.act(BrewerClip.ALEMBIC_FITTING);
        k.say(0, k.charge());
        k.drive(k.alembic(), 200, () -> new int[] {0}, (state, tick) -> state[0] = Math.min(100, tick / 2),
                state -> DemoBench.reclaiming(state[0], state[0] < 100));
        k.pose(null);
        k.note(1);
        k.put(k.alembic(), AlembicBlockEntity.OUTPUT, new ItemStack(ModItems.SPENT_ALCHEMICAL_SALT.get(), 2));
        k.put(k.alembic(), AlembicBlockEntity.OUTPUT + 1, stack(Items.GLASS_BOTTLE, 3));
        k.good(2, k.waste());
        k.note(3);
    }

    private static void blockedOutput(SceneKit k) {
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) k.put(k.alembic(), AlembicBlockEntity.OUTPUT + i, potion(Potions.HEALING));
        k.present(k.alembic(), DemoBench.idle(WorkshopKind.ALEMBIC));
        k.brewer(k.alembic());
        k.pose(BrewerClip.ALEMBIC_READY);
        k.bad(0, k.receiver());
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) k.put(k.alembic(), AlembicBlockEntity.OUTPUT + i, ItemStack.EMPTY);
        k.act(BrewerClip.FILL_TAKE);
        k.good(1, k.receiver());
        k.bad(2, k.charge());
        k.note(3);
    }

    // ------------------------------------------------------------------------------------------------ storage

    private static void rackAndCarrier(SceneKit k) {
        k.shelve(0, potion(Potions.SWIFTNESS).copyWithCount(3), potion(Potions.SWIFTNESS), "Run");
        k.shelve(1, potion(Potions.HEALING).copyWithCount(2), potion(Potions.HEALING), "Heal");
        k.shelve(2, ItemStack.EMPTY, potion(Potions.FIRE_RESISTANCE), "Fire");
        k.brewer(k.rack());
        k.pose(null);
        k.say(0, k.position(0));
        k.mark(k.position(2), 0.2, PonderPalette.WHITE, 80);
        k.say(1, k.position(2));
        k.note(2);
        k.holding(new ItemStack(ModItems.BATCH_CARRIER.get()));
        k.act(BrewerClip.RACK_PACK);
        k.shelve(0, ItemStack.EMPTY, potion(Potions.SWIFTNESS), "Run");
        k.shelve(1, ItemStack.EMPTY, potion(Potions.HEALING), "Heal");
        k.say(3, k.cradle());
        k.act(BrewerClip.RACK_PLACE);
        k.shelve(0, potion(Potions.SWIFTNESS).copyWithCount(3), potion(Potions.SWIFTNESS), "Run");
        k.shelve(1, potion(Potions.HEALING).copyWithCount(2), potion(Potions.HEALING), "Heal");
        k.good(4, k.cradle());
    }

    // ------------------------------------------------------------------------------------------------ the workshop

    private static void qualityInPractice(SceneKit k) {
        k.brewer(k.kettle());
        k.note(0);
        k.put(k.kettle(), BrewersKettleBlockEntity.TRAY, stack(Items.SUGAR, 1));
        k.say(1, k.tray());
        k.put(k.mortar(), ApothecaryMortarBlockEntity.OUTPUT, new ItemStack(ModItems.PREPARED_REAGENT_KIT.get(), 1));
        k.say(2, k.cup());
        k.note(3);
        k.note(4);
    }

    private static void cooperativeBrewing(SceneKit k) {
        k.brewer(k.kettle());
        k.helper(k.kettle());
        k.drive(k.kettle(), 360, () -> {
            DemoBench.Kettle d = swiftness(ReactionFamily.GENERIC);
            d.process.pour(0);
            d.process.pour(1);
            d.process.pour(2);
            d.process.setBurner(5);
            d.process.dose(0);
            d.stirring = true;
            d.helperOnBurner = true;
            return d;
        }, new Timeline<DemoBench.Kettle>().at(180, d -> d.process.setBurner(3)).run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
        k.pose(BrewerClip.KETTLE_STIR);
        k.helperPose(BrewerClip.KETTLE_READY);
        k.say(0, k.vessel());
        k.helperAct(BrewerClip.BURNER_TURN);
        k.say(1, k.burner());
        k.bad(2, k.paddle());
        k.note(3);
    }

    private static void sealAndRecover(SceneKit k) {
        k.brewer(k.kettle());
        k.drive(k.kettle(), 120, () -> {
            DemoBench.Kettle d = swiftness(ReactionFamily.GENERIC);
            d.process.pour(0);
            d.process.pour(1);
            d.process.pour(2);
            d.process.setBurner(5);
            d.process.dose(0);
            return d;
        }, new Timeline<DemoBench.Kettle>().at(60, d -> { d.sealed = true; d.process.seal(); }).run(DemoBench.Kettle::step),
                DemoBench.Kettle::snapshot);
        k.act(BrewerClip.SEAL_CLOSE);
        k.say(0, k.vessel());
        k.note(1);
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.holding(new ItemStack(ModItems.RECOVERY_BATCH.get()));
        k.say(2, k.vessel());
        k.act(BrewerClip.STATION_PLACE);
        k.holding(ItemStack.EMPTY);
        k.drive(k.kettle(), 200, () -> {
            DemoBench.Kettle d = swiftness(ReactionFamily.GENERIC);
            d.process.pour(0);
            d.process.pour(1);
            d.process.pour(2);
            d.process.dose(0);
            d.sealed = true;
            return d;
        }, new Timeline<DemoBench.Kettle>().at(110, d -> { d.sealed = false; d.process.setBurner(5); }).run(DemoBench.Kettle::step),
                DemoBench.Kettle::snapshot);
        k.good(3, k.vessel());
        k.act(BrewerClip.UNSEAL_OPEN);
        k.good(4, k.vessel());
    }

    private static void standModes(SceneKit k) {
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.brewer(k.kettle());
        k.say(0, k.at(k.kettle().east().east(), 8, 8, 8));
        k.say(1, k.at(k.kettle().east().east(), 8, 8, 8));
        k.say(2, k.at(k.kettle().east().east(), 8, 8, 8));
        k.say(3, k.vessel());
        k.note(4);
    }

    private static void automation(SceneKit k) {
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.say(0, k.at(k.kettle().above(), 8, 8, 8));
        k.put(k.kettle(), BrewersKettleBlockEntity.RACK, potion(Potions.WATER));
        k.put(k.kettle(), BrewersKettleBlockEntity.FUEL, stack(Items.BLAZE_POWDER, 4));
        k.say(1, k.burner());
        k.say(2, k.at(k.kettle(), 8, 0, 8));
        k.shelve(0, stack(Items.GLASS_BOTTLE, 1), ItemStack.EMPTY, "");
        k.shelve(0, potion(Potions.WATER), ItemStack.EMPTY, "");
        k.say(3, k.position(0));
        k.note(4);
    }

    private static void optionalIntegrations(SceneKit k) {
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.note(0);
        k.note(1);
        k.say(2, k.book());
        k.click(k.book(), 60, new ItemStack(ModItems.BREWERS_NOTEBOOK.get()));
        k.note(3);
    }

    private static void accessAndControls(SceneKit k) {
        k.brewer(k.kettle());
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.note(0);
        k.drive(k.kettle(), 160, () -> {
            DemoBench.Kettle d = swiftness(ReactionFamily.GENERIC);
            d.process.pour(0);
            d.process.pour(1);
            d.process.pour(2);
            d.process.dose(0);
            d.stirring = true;
            d.speed = 1.2;
            return d;
        }, new Timeline<DemoBench.Kettle>().run(DemoBench.Kettle::step), DemoBench.Kettle::snapshot);
        k.pose(BrewerClip.KETTLE_STIR);
        k.say(1, k.vessel());
        k.note(2);
        k.note(3);
        k.pose(null);
        k.present(k.kettle(), DemoBench.idle(WorkshopKind.KETTLE));
        k.note(4);
    }
}
