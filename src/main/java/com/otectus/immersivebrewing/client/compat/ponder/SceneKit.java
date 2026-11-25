package com.otectus.immersivebrewing.client.compat.ponder;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.guide.Lessons;
import com.otectus.immersivebrewing.client.presentation.anim.BrewerClip;
import com.otectus.immersivebrewing.config.ClientConfig;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.scene.PonderStoryBoard;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderScene;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The building blocks of the demonstrations: the layout, captions (shared text keys
 * {@code immersive_brewing.ponder.shared.<lesson>.<n>}), the demonstrating brewer, and presentation fixtures applied to the
 * stations of Ponder's own level (inventory display copies, snapshots from {@link DemoBench} drivers). Everything acts on the
 * demonstration's level through Ponder instructions, so pause, seek and replay rebuild it; nothing here can reach a real
 * station, the server or the player's data.
 */
final class SceneKit {
    /** The structures (tools/generate_ponder.py) and where their stations stand. */
    enum Layout {
        KETTLE("kettle", 5, new BlockPos(2, 1, 2), null, null, null),
        MORTAR("mortar", 5, null, new BlockPos(2, 1, 2), null, null),
        ALEMBIC("alembic", 5, null, null, new BlockPos(2, 1, 2), null),
        RACK("rack", 5, null, null, null, new BlockPos(2, 1, 2)),
        WORKSHOP("workshop", 7, new BlockPos(3, 1, 2), new BlockPos(1, 1, 2), new BlockPos(5, 1, 2), null),
        COOPERATION("cooperation", 5, new BlockPos(2, 1, 2), null, null, null),
        STANDS("stands", 5, new BlockPos(1, 1, 2), null, null, null),
        AUTOMATION("automation", 6, new BlockPos(2, 1, 2), null, null, new BlockPos(4, 1, 2));

        final String structure;
        final int plate;
        @Nullable final BlockPos kettle, mortar, alembic, rack;

        Layout(String structure, int plate, @Nullable BlockPos kettle, @Nullable BlockPos mortar, @Nullable BlockPos alembic,
               @Nullable BlockPos rack) {
            this.structure = structure;
            this.plate = plate;
            this.kettle = kettle;
            this.mortar = mortar;
            this.alembic = alembic;
            this.rack = rack;
        }
    }

    final SceneBuilder scene;
    final SceneBuildingUtil util;
    final Lessons lesson;
    final Layout layout;
    final boolean reducedMotion;
    @Nullable
    private ElementLink<BrewerActor> actor;
    @Nullable
    private ElementLink<BrewerActor> helper;

    private SceneKit(SceneBuilder scene, SceneBuildingUtil util, Lessons lesson, Layout layout) {
        this.scene = scene;
        this.util = util;
        this.lesson = lesson;
        this.layout = layout;
        this.reducedMotion = ClientConfig.get(ClientConfig.REDUCED_MOTION);
    }

    /** A storyboard: the title, the plate, the stations, the lesson's program, the end. */
    static PonderStoryBoard board(Lessons lesson, Layout layout, Consumer<SceneKit> program) {
        return (scene, util) -> {
            SceneKit kit = new SceneKit(scene, util, lesson, layout);
            scene.title(lesson.id(), lesson.id());
            scene.configureBasePlate(0, 0, layout.plate);
            scene.scaleSceneView(layout.plate > 5 ? 1.15F : 1.5F);
            scene.showBasePlate();
            scene.idle(8);
            scene.world().showSection(util.select().layersFrom(1), Direction.DOWN);
            scene.idle(14);
            program.accept(kit);
            scene.idle(20);
            scene.markAsFinished();
        };
    }

    BlockPos kettle() {
        return layout.kettle;
    }

    BlockPos mortar() {
        return layout.mortar;
    }

    BlockPos alembic() {
        return layout.alembic;
    }

    BlockPos rack() {
        return layout.rack;
    }

    // ------------------------------------------------------------------------------------------------ text

    private ResourceLocation caption(int n) {
        return ImmersiveBrewing.id(lesson.id() + "." + n);
    }

    /** Caption {@code n} pointing at a spot; the scene waits to read it. */
    void say(int n, Vec3 at) {
        scene.overlay().showText(80).sharedText(caption(n)).pointAt(at).placeNearTarget().attachKeyFrame();
        scene.idle(90);
    }

    /** A caption with no target (a summary or a rule). */
    void note(int n) {
        scene.overlay().showText(80).sharedText(caption(n)).independent(0).attachKeyFrame();
        scene.idle(90);
    }

    /** A caption about something going wrong (red), with its own words: colour is never the only cue. */
    void bad(int n, Vec3 at) {
        scene.overlay().showText(80).sharedText(caption(n)).colored(PonderPalette.RED).pointAt(at).placeNearTarget().attachKeyFrame();
        scene.idle(90);
    }

    /** A caption about the right way (green). */
    void good(int n, Vec3 at) {
        scene.overlay().showText(80).sharedText(caption(n)).colored(PonderPalette.GREEN).pointAt(at).placeNearTarget().attachKeyFrame();
        scene.idle(90);
    }

    void idle(int ticks) {
        scene.idle(ticks);
    }

    // ------------------------------------------------------------------------------------------------ points

    /** A point of a station in its model pixels (the renderers' north-facing frame; the lessons' stations face north). */
    Vec3 at(BlockPos pos, double px, double py, double pz) {
        return new Vec3(pos.getX() + px / 16.0, pos.getY() + py / 16.0, pos.getZ() + pz / 16.0);
    }

    Vec3 vessel() {
        return at(kettle(), 7, 11, 9);
    }

    Vec3 rail() {
        return at(kettle(), 7, 5, -1.1);
    }

    Vec3 tray() {
        return at(kettle(), 3, 6, 6);
    }

    Vec3 burner() {
        return at(kettle(), 13.9, 5.5, 1.9);
    }

    Vec3 book() {
        return at(kettle(), 14, 9, 14);
    }

    Vec3 spout() {
        return at(kettle(), 8, 9.6, -0.6);
    }

    Vec3 paddle() {
        return at(kettle(), 1.3, 11, 10);
    }

    Vec3 bowl() {
        return at(mortar(), 8, 7, 8);
    }

    Vec3 cup() {
        return at(mortar(), 14.1, 2.6, 0.1);
    }

    Vec3 charge() {
        return at(alembic(), 5.9, 14, 8.4);
    }

    Vec3 diverter() {
        return at(alembic(), 12.2, 7.6, 8);
    }

    Vec3 receiver() {
        return at(alembic(), 13.4, 5.5, 5.2);
    }

    Vec3 waste() {
        return at(alembic(), 9.8, 4.6, 7.7);
    }

    Vec3 position(int slot) {
        int col = slot % 3, row = slot / 3;
        return at(rack(), col * 16.0 / 3 + 2.8, row == 0 ? 11.5 : 4.5, 2);
    }

    Vec3 cradle() {
        return at(rack(), 8, 1, 0.5);
    }

    void mark(Vec3 centre, double half, PonderPalette color, int ticks) {
        AABB box = new AABB(centre, centre).inflate(half);
        scene.overlay().chaseBoundingBoxOutline(color, box, box, ticks);
    }

    /** Shows the use of a part (a right-click, with the item it is made with). */
    void click(Vec3 at, int ticks, @Nullable ItemStack with) {
        var input = scene.overlay().showControls(at, Pointing.DOWN, ticks).rightClick();
        if (with != null && !with.isEmpty()) input.withItem(with);
    }

    void success(BlockPos pos) {
        scene.effects().indicateSuccess(pos);
    }

    // ------------------------------------------------------------------------------------------------ fixtures

    private static <T extends BlockEntity> void with(PonderScene scene, @Nullable BlockPos pos, Class<T> type, Consumer<T> change) {
        if (pos == null) return;
        BlockEntity entity = scene.getWorld().getBlockEntity(pos);
        if (type.isInstance(entity)) change.accept(type.cast(entity));
    }

    /** A display copy in a station's slot (the demonstration's own level only). */
    void put(@Nullable BlockPos pos, int slot, ItemStack stack) {
        ItemStack copy = stack.copy();
        scene.addInstruction(s -> with(s, pos, StationBlockEntity.class, be -> be.inventory().setStackInSlot(slot, copy.copy())));
    }

    /** A display copy at a rack position, with its reservation ghost and label. */
    void shelve(int slot, ItemStack stack, ItemStack ghost, String label) {
        ItemStack copy = stack.copy(), reserve = ghost.copy();
        BlockPos pos = rack();
        scene.addInstruction(s -> with(s, pos, ApothecaryRackBlockEntity.class, rack -> {
            rack.inventory().setStackInSlot(slot, copy.copy());
            rack.setFilter(slot, reserve.copy());
            rack.setLabel(slot, label);
        }));
    }

    /** Sets the snapshot a station's renderer draws now. */
    void present(@Nullable BlockPos pos, CompoundTag snapshot) {
        CompoundTag copy = snapshot.copy();
        scene.addInstruction(s -> with(s, pos, StationBlockEntity.class, be -> be.presentDemonstration(copy)));
    }

    /**
     * Runs a driver for {@code ticks} scene ticks alongside the captions: made fresh when the stretch starts, advanced each
     * tick by {@code perTick} (which receives the tick number), and drawn through its snapshot.
     */
    <T> void drive(@Nullable BlockPos pos, int ticks, Supplier<T> make, BiConsumer<T, Integer> perTick, Function<T, CompoundTag> snapshot) {
        scene.addInstruction(new FrameInstruction(ticks, false, () -> {
            T driver = make.get();
            return (s, tick) -> {
                perTick.accept(driver, tick);
                CompoundTag shown = snapshot.apply(driver);
                with(s, pos, StationBlockEntity.class, be -> be.presentDemonstration(shown));
            };
        }));
    }

    // ------------------------------------------------------------------------------------------------ the brewer

    /** The demonstrating brewer, faded in a step in front of {@code station} (its north side, toward the camera), facing it. */
    void brewer(BlockPos station) {
        actor = actorAt(new Vec3(station.getX() + 0.5, station.getY(), station.getZ() - 0.8), false);
    }

    /** A second brewer beside the first (cooperation). */
    void helper(BlockPos station) {
        helper = actorAt(new Vec3(station.getX() + 1.25, station.getY(), station.getZ() - 0.55), true);
    }

    private ElementLink<BrewerActor> actorAt(Vec3 where, boolean alex) {
        BrewerActor element = new BrewerActor(where, 0F, alex);
        ActorInstruction instruction = new ActorInstruction(10, Direction.DOWN, element);
        scene.addInstruction(instruction);
        ElementLink<BrewerActor> link = instruction.createLink(scene.getScene());
        scene.idle(10);
        return link;
    }

    void pose(@Nullable BrewerClip loop) {
        ElementLink<BrewerActor> link = actor;
        if (link != null) scene.addInstruction(s -> s.resolve(link).hold(loop));
    }

    void act(BrewerClip clip) {
        ElementLink<BrewerActor> link = actor;
        if (link != null) scene.addInstruction(s -> s.resolve(link).play(clip, s.getCurrentTime()));
    }

    void helperPose(@Nullable BrewerClip loop) {
        ElementLink<BrewerActor> link = helper;
        if (link != null) scene.addInstruction(s -> s.resolve(link).hold(loop));
    }

    void helperAct(BrewerClip clip) {
        ElementLink<BrewerActor> link = helper;
        if (link != null) scene.addInstruction(s -> s.resolve(link).play(clip, s.getCurrentTime()));
    }

    void holding(ItemStack stack) {
        ElementLink<BrewerActor> link = actor;
        ItemStack copy = stack.copy();
        if (link != null) scene.addInstruction(s -> s.resolve(link).item(copy));
    }

    /** Turns the view a little (skipped with reduced motion). */
    void turn(float degrees) {
        if (!reducedMotion) scene.rotateCameraY(degrees);
    }
}
