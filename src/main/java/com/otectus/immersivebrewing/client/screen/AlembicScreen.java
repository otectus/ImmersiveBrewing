package com.otectus.immersivebrewing.client.screen;

import com.otectus.immersivebrewing.batch.JobState;
import com.otectus.immersivebrewing.batch.Operation;
import com.otectus.immersivebrewing.blockentity.AlembicBlockEntity;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.menu.AlembicMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.AlembicGroupC2S;
import com.otectus.immersivebrewing.network.packet.StationActionC2S;
import com.otectus.immersivebrewing.potion.QualityMath;
import com.otectus.immersivebrewing.session.SessionKind;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Loading the Alembic (§6.2). Single-source {@link #refreshActions} drives button visibility/tooltips and the
 * comparison inset from one preview revision; prior outputs are shown as a separate collection line without hiding the
 * idle preview; viewports narrower than 312 px collapse to the 176 px base with a toggleable comparison page that
 * masks slot interactions while open.
 */
public class AlembicScreen extends StationScreen<AlembicMenu> {
    private static final int WIDE_WIDTH = 312;

    private final Ui.ScrollArea comparison = new Ui.ScrollArea();
    private Button purify;
    private Button reclaim;
    private Button cancel;
    private Button resume;
    private Button group;
    private Button practice;
    @Nullable
    private Button compareToggle;
    private boolean narrow;
    private boolean comparePage;
    @Nullable
    private AlembicBlockEntity.OperationPreview cachedPreview;
    private long lastViewFingerprint = Long.MIN_VALUE;

    public AlembicScreen(AlembicMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDE_WIDTH, AlembicMenu.HEIGHT);
    }

    @Override
    protected void init() {
        narrow = width < WIDE_WIDTH;
        if (!narrow) comparePage = false;
        this.imageWidth = narrow ? AlembicMenu.WIDTH : WIDE_WIDTH;
        super.init();

        purify = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.purify"), b -> {
            boolean assist = ClientConfig.get(ClientConfig.REQUEST_ASSIST);
            action(StationActionC2S.Action.START_PURIFICATION, StationActionC2S.withAssist(0,
                    assist ? ClientConfig.get(ClientConfig.ASSIST_TIME) : 1.0,
                    assist ? ClientConfig.get(ClientConfig.ASSIST_BAND) : 1.0));
        }).bounds(leftPos + 30, topPos + 40, 66, 18).build());

        reclaim = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.reclaim"),
                b -> action(StationActionC2S.Action.START_RECLAMATION, 0)).bounds(leftPos + 100, topPos + 40, 66, 18).build());

        cancel = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.cancel_reclaim"),
                b -> action(StationActionC2S.Action.CANCEL_PASSIVE, 0)).bounds(leftPos + 100, topPos + 40, 66, 18).build());

        resume = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.resume"),
                b -> action(StationActionC2S.Action.RESUME, 0)).bounds(leftPos + 30, topPos + 40, 66, 18).build());

        int gX = narrow ? leftPos + 8 : leftPos + 180;
        int gY = narrow ? topPos + 182 : topPos + 164;
        int gW = narrow ? 52 : 60;
        int pX = narrow ? leftPos + 62 : leftPos + 244;
        int pY = narrow ? topPos + 182 : topPos + 164;
        int pW = narrow ? 52 : 60;
        group = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.alembic.group"),
                b -> {
                    StationBlockEntity st = station();
                    java.util.UUID inc = st == null ? com.otectus.immersivebrewing.blockentity.StationVisual.NONE : st.incarnation();
                    long rev = st == null ? -1L : st.stateRevision();
                    ModNetwork.sendToServer(new AlembicGroupC2S(menu.pos(), menu.containerId, inc, rev));
                }).bounds(gX, gY, gW, 18).build());

        practice = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.alembic.practice"),
                b -> {
                    ClientPacketHandler.practice(SessionKind.DISTILLATION);
                    onClose();
                }).bounds(pX, pY, pW, 18).build());

        if (narrow) {
            compareToggle = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.alembic.preview"),
                    b -> {
                        comparePage = !comparePage;
                        comparison.reset();
                        refreshActions();
                    }).bounds(leftPos + 114, topPos + 90, 54, 18).build());
        } else {
            compareToggle = null;
        }
        refreshActions();
    }

    private long viewFingerprint(@Nullable StationBlockEntity station) {
        long h = 17L;
        h = 31L * h + (comparePage ? 1 : 0);
        if (station != null) {
            h = 31L * h + station.stateRevision();
            h = 31L * h + (station.view().state() == null ? 0 : station.view().state().ordinal() + 1);
            h = 31L * h + (station.view().operation() == null ? 0 : station.view().operation().ordinal() + 1);
            h = 31L * h + station.fuelCharges();
        }
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            var s = menu.slots.get(AlembicBlockEntity.OUTPUT + i).getItem();
            h = 31L * h + s.getItem().hashCode() + 7L * s.getCount();
        }
        return h;
    }

    private boolean hasWaitingOutputs() {
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            if (!menu.slots.get(AlembicBlockEntity.OUTPUT + i).getItem().isEmpty()) return true;
        }
        return false;
    }

    private void refreshActions() {
        StationBlockEntity station = station();
        long fp = viewFingerprint(station);
        if (fp != lastViewFingerprint) {
            lastViewFingerprint = fp;
            comparison.reset();
        }

        boolean maskBase = narrow && comparePage;
        if (compareToggle != null) {
            compareToggle.visible = true;
            compareToggle.setMessage(Component.translatable(comparePage ? "gui.back" : "screen.immersive_brewing.alembic.preview"));
            compareToggle.setPosition(comparePage ? leftPos + 116 : leftPos + 114, comparePage ? topPos + 182 : topPos + 90);
            compareToggle.setWidth(comparePage ? 52 : 54);
        }

        if (station == null) {
            cachedPreview = null;
            purify.visible = !maskBase;
            reclaim.visible = !maskBase;
            resume.visible = false;
            cancel.visible = false;
            purify.active = false;
            reclaim.active = false;
            group.visible = false;
            practice.visible = false;
            if (getFocused() == purify || getFocused() == reclaim || getFocused() == resume || getFocused() == cancel) {
                setFocused(null);
            }
            return;
        }

        JobState state = station.view().state();
        Operation op = station.view().operation();
        boolean idle = state == null;
        boolean held = state == JobState.RECOVERY;
        boolean sealed = state == JobState.SEALED;
        boolean runningPurify = state == JobState.RUNNING && op == Operation.PURIFY;
        boolean runningReclaim = state == JobState.RUNNING && op == Operation.RECLAIM;
        cachedPreview = station instanceof AlembicBlockEntity alembic ? alembic.operationPreview() : null;

        purify.visible = !maskBase && !sealed && !runningPurify && !runningReclaim;
        resume.visible = !maskBase && sealed;
        reclaim.visible = !maskBase && !runningReclaim && !runningPurify;
        cancel.visible = !maskBase && runningReclaim;

        boolean syncBlocked = ClientPacketHandler.syncBlocked();
        boolean purifyOk = idle && !syncBlocked && cachedPreview != null && cachedPreview.problem() == null;
        boolean reclaimOk = idle && !syncBlocked && cachedPreview != null && cachedPreview.reclaimProblem() == null
                && cachedPreview.inputCount() > 0 && !cachedPreview.reclaimResult().isEmpty();

        purify.active = purifyOk;
        reclaim.active = reclaimOk;
        resume.active = sealed && !syncBlocked;
        cancel.active = runningReclaim;

        purify.setTooltip(Tooltip.create(held ? Component.translatable("screen.immersive_brewing.alembic.held")
                : !purifyOk && cachedPreview != null && cachedPreview.problem() != null ? cachedPreview.problem()
                : Component.translatable("screen.immersive_brewing.purify_tip")));
        reclaim.setTooltip(Tooltip.create(held ? Component.translatable("screen.immersive_brewing.alembic.held")
                : !reclaimOk && cachedPreview != null && cachedPreview.reclaimProblem() != null ? cachedPreview.reclaimProblem()
                : Component.translatable("screen.immersive_brewing.reclaim_tip")));

        boolean groupUseful = idle && cachedPreview != null && cachedPreview.inputCount() > 0
                && (cachedPreview.problem() != null || cachedPreview.purifyUnusedInputs() > 0);
        boolean showAux = narrow ? (comparePage && idle) : idle;
        group.visible = showAux;
        group.active = groupUseful;
        practice.visible = showAux;
        practice.active = idle && !syncBlocked;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (narrow && comparePage) {
            renderBackground(g, mouseX, mouseY, partialTick);
            Ui.panel(g, leftPos, topPos, imageWidth, imageHeight);
            Ui.fit(g, title, leftPos + titleLabelX, topPos + titleLabelY, imageWidth - 16, Ui.palette().text());
            renderExtras(g, mouseX, mouseY);
            for (var child : renderables) child.render(g, mouseX, mouseY, partialTick);
            return;
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refreshActions();
    }

    @Override
    protected void renderExtras(GuiGraphics g, int mouseX, int mouseY) {
        StationBlockEntity station = station();
        if ((!narrow || !comparePage) && station != null && station.view().operation() == Operation.RECLAIM
                && station.view().state() == JobState.RUNNING) {
            Ui.progress(g, leftPos + 35, topPos + 82, 108, 4, station.view().visual().progress(), Ui.palette().accent());
        }
        if (narrow && !comparePage) return;

        int insetX = narrow ? leftPos + 6 : leftPos + 176;
        int insetY = narrow ? topPos + 18 : topPos + 7;
        int insetW = narrow ? imageWidth - 12 : 128;
        int insetH = narrow ? 158 : 151;
        Ui.inset(g, insetX, insetY, insetW, insetH);
        Ui.Palette p = Ui.palette();
        comparison.bounds(insetX + 6, insetY + 6, insetW - 12, insetH - 12);
        comparison.begin(g);
        int y = comparison.top(), x = insetX + 6, w = comparison.width();

        if (!(station instanceof AlembicBlockEntity)) {
            y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.waiting"), x, y, w, p.insetMuted());
            comparison.end(g, y);
            return;
        }

        JobState state = station.view().state();
        boolean outputWaiting = hasWaitingOutputs();
        String heading = state != null ? "screen.immersive_brewing.alembic" : "screen.immersive_brewing.alembic.preview";
        y += Ui.wrapped(g, Component.translatable(heading).withStyle(style -> style.withBold(true)), x, y, w, p.insetText()) + 5;

        if (state != null) {
            if (state == JobState.RECOVERY) {
                y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.held"), x, y, w, Ui.onDark(p.warn())) + 4;
            }
            y += Ui.wrapped(g, station.view().status(), x, y, w, p.insetText()) + 5;
            if (outputWaiting) {
                y = renderPriorOutputs(g, x, y, w, p);
            }
            y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.fuel_charges", station.fuelCharges()), x, y, w, p.insetMuted());
        } else {
            // Prior outputs appear as a separate collection line without hiding the idle preview (§6.2).
            if (outputWaiting) {
                y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.collect_first"), x, y, w, Ui.onDark(p.warn())) + 3;
                y = renderPriorOutputs(g, x, y, w, p) + 3;
            }
            AlembicBlockEntity.OperationPreview preview = cachedPreview;
            if (preview != null) {
                if (preview.problem() != null) {
                    Component why = preview.coolantAvailable() < preview.coolantNeeded() && preview.inputCount() > 0
                            ? Component.translatable("screen.immersive_brewing.alembic.coolant_missing", preview.coolantNeeded(), preview.coolantAvailable())
                            : preview.problem();
                    y += Ui.wrapped(g, why, x, y, w, Ui.onDark(p.warn())) + 4;
                }
                if (preview.inputCount() > 0) {
                    Component sample = preview.sample().getHoverName();
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.input", preview.inputCount(), sample), x, y, w, p.insetText()) + 4;
                    Component container = preview.returnedContainer().isEmpty() ? Component.empty() : preview.returnedContainer().getHoverName();
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.purify_output",
                            preview.purifyOutput(), preview.returnedContainers(), container), x, y, w, p.insetText()) + 4;
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.fuel", preview.purifyFuel()), x, y, w, p.insetMuted()) + 4;
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.quality_range",
                            preview.qualityMinimum(), preview.qualityMaximum()), x, y, w, p.insetText()) + 4;
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.effects",
                            preview.eligibleEffects(), preview.totalEffects()), x, y, w, p.insetMuted()) + 4;
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.purify_compare",
                            preview.purifyOutput(), preview.qualityMaximum(), aggregateLoss(preview)), x, y, w, p.insetText()) + 4;
                    Component reclaimLine = preview.reclaimProblem() != null
                            ? preview.reclaimProblem()
                            : preview.reclaimResult().isEmpty()
                            ? Component.translatable("screen.immersive_brewing.alembic.unavailable")
                            : Component.translatable("screen.immersive_brewing.alembic.reclaim_compare",
                            preview.reclaimOutput(), preview.reclaimResult().getHoverName(), preview.reclaimContainers(), preview.reclaimFuel());
                    y += Ui.wrapped(g, reclaimLine, x, y, w, preview.reclaimProblem() != null ? Ui.onDark(p.warn()) : p.insetText()) + 4;
                    if (preview.reclaimDurationTicks() > 0 && !preview.reclaimResult().isEmpty()) {
                        String sec = preview.reclaimDurationTicks() % 20 == 0
                                ? Integer.toString(preview.reclaimDurationTicks() / 20)
                                : String.format(Locale.ROOT, "%.1f", preview.reclaimDurationTicks() / 20.0);
                        y += Ui.wrapped(g, Component.translatable("jei.immersive_brewing.reclamation.rule", sec, preview.reclaimFuel()),
                                x, y, w, p.insetMuted()) + 4;
                    }
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.keep", preview.inputCount(), preview.qualityIn()), x, y, w, p.insetMuted()) + 4;
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.attempt", preview.attemptsRemaining()), x, y, w, p.insetMuted()) + 4;
                    y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.alembic.attempt_warning"), x, y, w, Ui.onDark(p.warn()));
                }
            }
        }
        comparison.end(g, y);
    }

    private int renderPriorOutputs(GuiGraphics g, int x, int y, int w, Ui.Palette p) {
        for (int i = 0; i < AlembicBlockEntity.OUTPUT_SIZE; i++) {
            var stack = menu.slots.get(AlembicBlockEntity.OUTPUT + i).getItem();
            if (stack.isEmpty()) continue;
            g.renderItem(stack, x, y);
            y += Math.max(20, Ui.wrapped(g, Component.translatable("screen.immersive_brewing.result.made",
                    stack.getCount(), stack.getHoverName()), x + 22, y, w - 22, p.insetText()) + 4);
        }
        return y;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        label(g, title, titleLabelX, titleLabelY, imageWidth - 16, Ui.palette().text(), mouseX, mouseY);
        if (narrow && comparePage) return;
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.palette().text(), false);
        StationBlockEntity station = station();
        if (station == null) return;
        Ui.Palette p = Ui.palette();
        Component fuel = Component.translatable("screen.immersive_brewing.fuel_charges", station.fuelCharges());
        int labelW = narrow ? 102 : 160;
        label(g, station.view().status(), 8, 88, labelW, p.text(), mouseX, mouseY);
        label(g, fuel, 8, 100, labelW, p.muted(), mouseX, mouseY);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        return comparison.wheel(mx, my, scrollY) || super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (comparison.click(mx, my, button)) return true;
        // When the narrow comparison page covers the slots, mask slot interactions cleanly while still allowing visible footer buttons (§6.2).
        if (narrow && comparePage) {
            if (compareToggle != null && compareToggle.mouseClicked(mx, my, button)) return true;
            if (group != null && group.visible && group.mouseClicked(mx, my, button)) return true;
            if (practice != null && practice.visible && practice.mouseClicked(mx, my, button)) return true;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (comparison.drag(my)) return true;
        if (narrow && comparePage) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        comparison.release();
        if (narrow && comparePage) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        return comparison.key(key) || super.keyPressed(key, scan, modifiers);
    }

    private static int aggregateLoss(AlembicBlockEntity.OperationPreview preview) {
        double keep = preview.inputCount() * QualityMath.durationMultiplier(preview.qualityIn());
        double refined = preview.purifyOutput() * QualityMath.durationMultiplier(preview.qualityMaximum());
        return keep <= 0 ? 0 : Math.max(0, (int) Math.round(100 * (1 - refined / keep)));
    }
}
