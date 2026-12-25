package com.otectus.immersivebrewing.client.screen;

import com.otectus.immersivebrewing.blockentity.BatchStaging;
import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.client.ServerCatalog;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.config.EffectivePolicy;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat;
import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.network.DisplayStacks;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.BatchActionC2S;
import com.otectus.immersivebrewing.network.packet.BatchPreviewS2C;
import com.otectus.immersivebrewing.network.packet.CatalogQueryC2S;
import com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.StartBrewC2S;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Choosing a plan (§6.2): backed by pure {@link PlanLayout} geometry, epoch-bound queries, pending-action locking,
 * carrier source + loadout labeling, and explicit waiting/removed/omitted/resize states.
 */
public class KettlePlanScreen extends Screen {
    private static final int ROW = PlanLayout.ROW;
    private static final int ACTION_TIMEOUT_TICKS = 80;
    /** The planner on screen, or the one another screen (a recipe page) stands over. */
    private static WeakReference<KettlePlanScreen> open = new WeakReference<>(null);
    @Nullable
    private final Screen parent;
    private PlanListS2C plans;
    private final List<PlanListS2C.Entry> filtered = new ArrayList<>();
    private final Map<String, Integer> outputCounts = new HashMap<>();
    private EditBox search;
    private Button brew, filterButton, alternativesButton, infoButton;
    private Button favorite, togglePage, settingsPageButton, backButton;
    private Button prepare, finish, previous, next, servingsButton, carrierButton, kitsButton;
    private BatchPreviewS2C preview;
    private int previewRequest;
    private BatchStaging.Kits kits = BatchStaging.Kits.RAW;
    private int flags, page, request, debounce = -1, quantity, carrier = BatchStaging.NO_CARRIER, queriedGeneration = -1;
    private long queriedSyncEpoch = -1L;
    private PlanLayout layout;
    private PlanLayout.Page viewPage = PlanLayout.Page.LIST;
    // Retained for smoke-test reflection compatibility.
    private boolean compact, detailPage;
    private boolean expanded;
    private boolean routeChanged;
    private boolean routeRemoved;
    private boolean queryInFlight;
    private int pendingActionTicks;
    private boolean alternatives;
    private int settingsScroll;
    private final List<Button> rowButtons = new ArrayList<>();
    private final Ui.ScrollArea detail = new Ui.ScrollArea();
    private int selected = -1;
    private int scroll;
    private int px, py, pw, ph, listW, rows;

    public KettlePlanScreen(@Nullable Screen parent, PlanListS2C plans) {
        super(Component.translatable("screen.immersive_brewing.plans"));
        this.parent = parent;
        this.plans = plans;
        request = Math.max(0, plans.request());
        page = plans.page();
        queriedSyncEpoch = ClientPacketHandler.committedSyncEpoch();
        try { flags = Integer.parseInt(ClientGuide.catalogFilter().replace("catalog:", "")); }
        catch (NumberFormatException ignored) { flags = 0; }
        if (flags != 0 && flags != 1 && flags != 2 && flags != 4 && flags != 8 && flags != 16) flags = 0;
        if (plans.request() == PlanListS2C.SELECTED_ROUTE) flags = 0;
        quantity = Math.max(1, Math.min(maxServingsLimit(), plans.servings() > 0 ? plans.servings() : ClientGuide.preferredServings()));
        for (PlanListS2C.Entry e : plans.entries()) {
            outputCounts.merge(e.output().getDescriptionId() + e.output().getHoverName().getString(), 1, Integer::sum);
        }
    }

    private static int maxServingsLimit() {
        return EffectivePolicy.clientReady()
                ? Math.max(1, EffectivePolicy.client().maxBatchServings())
                : Math.max(1, ServerConfig.maxBatchServings());
    }

    /** Recreate bounded widgets after changing the compact page or resizing, retaining query and selection state. */
    @Override
    protected void rebuildWidgets() {
        clearWidgets();
        init();
    }

    private void applyRect(AbstractWidget w, PlanLayout.Rect r) {
        w.setX(r.x());
        w.setY(r.y());
        w.setWidth(Math.max(1, r.w()));
        w.setHeight(Math.max(1, r.h()));
    }

    @Override
    protected void init() {
        open = new WeakReference<>(this);
        ClientConfig.PlanLayoutMode mode = ClientConfig.get(ClientConfig.PLAN_LAYOUT);
        PlanLayout probe = PlanLayout.compute(width, height, mode, viewPage);
        if (!probe.settingsPageRequired && viewPage == PlanLayout.Page.SETTINGS) viewPage = PlanLayout.Page.LIST;
        if (!probe.compact) viewPage = PlanLayout.Page.LIST;
        layout = PlanLayout.compute(width, height, mode, viewPage);
        pw = layout.pw;
        ph = layout.ph;
        px = layout.px;
        py = layout.py;
        compact = layout.compact;
        detailPage = viewPage == PlanLayout.Page.DETAIL;
        listW = layout.listW;
        rows = layout.rows;

        List<Integer> availableCarriers = availableCarrierSlots();
        if (!availableCarriers.contains(carrier)) carrier = BatchStaging.NO_CARRIER;
        quantity = Math.max(1, Math.min(maxServingsLimit(), quantity));

        String query = search == null ? (plans.request() == PlanListS2C.SELECTED_ROUTE ? ""
                : plans.query().isEmpty() ? ClientGuide.search() : plans.query()) : search.getValue();

        backButton = addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
                .bounds(layout.backButton.x(), layout.backButton.y(), Math.max(20, layout.backButton.w()), Math.max(12, layout.backButton.h()))
                .build());

        if (layout.resizeNotice) {
            search = null;
            filterButton = alternativesButton = infoButton = brew = favorite = togglePage = settingsPageButton = null;
            prepare = finish = previous = next = servingsButton = carrierButton = kitsButton = null;
            rowButtons.clear();
            detail.bounds(layout.detailArea.x(), layout.detailArea.y(), layout.detailArea.w(), layout.detailArea.h());
            return;
        }

        PlanLayout.Rect searchR = layout.settingsPageRequired ? layout.settingsChildRect(layout.search, settingsScroll) : layout.search;
        search = new EditBox(font, searchR.x(), searchR.y(), Math.max(20, searchR.w()), Math.max(12, searchR.h()),
                Component.translatable("screen.immersive_brewing.search"));
        Ui.hint(search, Component.translatable("screen.immersive_brewing.search_hint"));
        search.setValue(query);
        search.setMaxLength(128);
        search.setResponder(s -> { page = 0; debounce = 6; invalidatePending(); });
        addRenderableWidget(search);

        PlanLayout.Rect filterR = layout.settingsPageRequired ? layout.settingsChildRect(layout.filterButton, settingsScroll) : layout.filterButton;
        filterButton = addRenderableWidget(Button.builder(Component.translatable("catalog.immersive_brewing.filter." + flags), b -> {
            flags = switch (flags) { case 0 -> 1; case 1 -> 2; case 2 -> 4; case 4 -> 8; case 8 -> 16; default -> 0; };
            b.setMessage(Component.translatable("catalog.immersive_brewing.filter." + flags));
            page = 0;
            invalidatePending();
            ModNetwork.sendToServer(new NotebookPrefsC2S(NotebookPrefsC2S.Action.SET_FILTER, "catalog:" + flags, ItemStack.EMPTY, 0));
            query();
        }).bounds(filterR.x(), filterR.y(), Math.max(20, filterR.w()), Math.max(12, filterR.h())).build());

        PlanLayout.Rect altR = layout.settingsPageRequired ? layout.settingsChildRect(layout.alternativesButton, settingsScroll) : layout.alternativesButton;
        alternativesButton = addRenderableWidget(Button.builder(Component.literal("≋"), b -> {
            alternatives = !alternatives;
            page = 0;
            invalidatePending();
            query();
        }).tooltip(Tooltip.create(Component.translatable("catalog.immersive_brewing.alternatives")))
                .bounds(altR.x(), altR.y(), Math.max(18, altR.w()), Math.max(12, altR.h())).build());

        if (compact) {
            Component toggleLabel = Component.translatable(viewPage == PlanLayout.Page.LIST
                    ? "screen.immersive_brewing.plan.show_route"
                    : "screen.immersive_brewing.plan.show_results");
            togglePage = addRenderableWidget(Button.builder(toggleLabel, b -> {
                viewPage = viewPage == PlanLayout.Page.LIST ? PlanLayout.Page.DETAIL : PlanLayout.Page.LIST;
                rebuildWidgets();
            }).bounds(layout.togglePageButton.x(), layout.togglePageButton.y(),
                    Math.max(20, layout.togglePageButton.w()), Math.max(12, layout.togglePageButton.h())).build());
        } else {
            togglePage = null;
        }

        if (layout.settingsPageRequired && viewPage == PlanLayout.Page.LIST) {
            settingsPageButton = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.plan.settings"), b -> {
                viewPage = PlanLayout.Page.SETTINGS;
                settingsScroll = 0;
                rebuildWidgets();
            }).bounds(layout.settingsButton.x(), layout.settingsButton.y(),
                    Math.max(20, layout.settingsButton.w()), Math.max(12, layout.settingsButton.h())).build());
        } else {
            settingsPageButton = null;
        }

        PlanLayout.Rect brewR = layout.brewButton.isEmpty() ? layout.backButton : layout.brewButton;
        brew = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.brew"), b -> start())
                .bounds(brewR.x(), brewR.y(), Math.max(20, brewR.w()), Math.max(12, brewR.h())).build());

        PlanLayout.Rect favR = layout.favoriteButton.isEmpty() ? layout.backButton : layout.favoriteButton;
        favorite = addRenderableWidget(Button.builder(Component.literal("☆"), b -> toggleFavorite())
                .bounds(favR.x(), favR.y(), Math.max(16, favR.w()), Math.max(12, favR.h())).build());

        PlanLayout.Rect opR = layout.operationButton.isEmpty() ? layout.backButton : layout.operationButton;
        prepare = addRenderableWidget(Button.builder(Component.translatable("staging.immersive_brewing.prepare"), b -> batch(BatchActionC2S.Action.PREPARE))
                .bounds(opR.x(), opR.y(), Math.max(20, opR.w()), Math.max(12, opR.h())).build());
        finish = addRenderableWidget(Button.builder(Component.translatable("finishing.immersive_brewing.finish"), b -> batch(BatchActionC2S.Action.FINISH))
                .bounds(opR.x(), opR.y(), Math.max(20, opR.w()), Math.max(12, opR.h())).build());

        PlanLayout.Rect kitsR = layout.kitsButton.isEmpty() ? layout.backButton : layout.kitsButton;
        kitsButton = addRenderableWidget(Button.builder(Component.translatable("staging.immersive_brewing.kits." + kits.name().toLowerCase(Locale.ROOT)), b -> {
            kits = BatchStaging.Kits.values()[(kits.ordinal() + 1) % BatchStaging.Kits.values().length];
            b.setMessage(Component.translatable("staging.immersive_brewing.kits." + kits.name().toLowerCase(Locale.ROOT)));
            invalidatePending();
            batch(BatchActionC2S.Action.PREVIEW);
        }).bounds(kitsR.x(), kitsR.y(), Math.max(20, kitsR.w()), Math.max(12, kitsR.h())).build());

        PlanLayout.Rect prevR = layout.settingsPageRequired ? layout.settingsChildRect(layout.previousButton, settingsScroll) : layout.previousButton;
        previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            page = Math.max(0, page - 1);
            invalidatePending();
            query();
        }).bounds(prevR.x(), prevR.y(), Math.max(16, prevR.w()), Math.max(12, prevR.h())).build());

        PlanLayout.Rect nextR = layout.settingsPageRequired ? layout.settingsChildRect(layout.nextButton, settingsScroll) : layout.nextButton;
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            page++;
            invalidatePending();
            query();
        }).bounds(nextR.x(), nextR.y(), Math.max(16, nextR.w()), Math.max(12, nextR.h())).build());

        PlanLayout.Rect servR = layout.settingsPageRequired ? layout.settingsChildRect(layout.servingsButton, settingsScroll) : layout.servingsButton;
        servingsButton = addRenderableWidget(Button.builder(Component.translatable("notebook.immersive_brewing.servings", quantity), b -> {
            quantity = quantity % maxServingsLimit() + 1;
            b.setMessage(Component.translatable("notebook.immersive_brewing.servings", quantity));
            invalidatePending();
            ModNetwork.sendToServer(new NotebookPrefsC2S(NotebookPrefsC2S.Action.SET_SERVINGS, "", ItemStack.EMPTY, quantity));
            query();
        }).bounds(servR.x(), servR.y(), Math.max(20, servR.w()), Math.max(12, servR.h())).build());

        PlanLayout.Rect carR = layout.settingsPageRequired ? layout.settingsChildRect(layout.carrierButton, settingsScroll) : layout.carrierButton;
        carrierButton = addRenderableWidget(Button.builder(carrierButtonLabel(carrier), b -> {
            carrier = nextCarrierSlot(carrier);
            b.setMessage(carrierButtonLabel(carrier));
            b.setTooltip(Tooltip.create(carrierButtonLabel(carrier)));
            invalidatePending();
            batch(BatchActionC2S.Action.PREVIEW);
        }).bounds(carR.x(), carR.y(), Math.max(20, carR.w()), Math.max(12, carR.h())).build());
        carrierButton.setTooltip(Tooltip.create(carrierButtonLabel(carrier)));

        if (!layout.detailArea.isEmpty()) {
            detail.bounds(layout.detailArea.x(), layout.detailArea.y(), layout.detailArea.w(), layout.detailArea.h());
        }

        rowButtons.clear();
        for (int i = 0; i < rows; i++) {
            final int row = i;
            PlanLayout.Rect rr = layout.rowRect(i);
            rowButtons.add(addRenderableWidget(Button.builder(Component.empty(), b -> {
                if (scroll + row < filtered.size()) {
                    select(scroll + row);
                    if (compact) {
                        viewPage = PlanLayout.Page.DETAIL;
                        rebuildWidgets();
                    }
                }
            }).bounds(rr.x(), rr.y(), rr.w(), rr.h()).build()));
        }

        infoButton = addRenderableWidget(Button.builder(Component.literal("i"), b -> {
            expanded = !expanded;
            detail.reset();
        }).tooltip(Tooltip.create(Component.translatable("screen.immersive_brewing.details")))
                .bounds(layout.infoButton.x(), layout.infoButton.y(), layout.infoButton.w(), layout.infoButton.h()).build());

        refilter();
        if (!query.isEmpty() || flags != 0) debounce = 0;
        if (!filtered.isEmpty()) select(Math.max(0, selected));
        applyProblemOnlyVisibility();
    }

    private void applyProblemOnlyVisibility() {
        if (plans.problem() == null) return;
        // Problem-only mode tested by widget reference rather than localized "Back" text (§6.2).
        for (var child : children()) {
            if (child instanceof AbstractWidget widget) {
                widget.visible = (widget == backButton);
            }
        }
    }

    private void invalidatePending() {
        preview = null;
        pendingActionTicks = 0;
    }

    private void refilter() {
        PlanListS2C.Entry previousSelection = current();
        String prevKey = previousSelection == null ? null : previousSelection.key().serialize();
        filtered.clear();
        List<PlanListS2C.Entry> favorites = new ArrayList<>();
        for (PlanListS2C.Entry e : plans.entries()) {
            if (ClientGuide.isFavorite(e.key().serialize())) favorites.add(e);
            else filtered.add(e);
        }
        filtered.addAll(0, favorites);
        selected = filtered.isEmpty() ? -1 : 0;
        boolean foundPrev = false;
        if (prevKey != null) {
            for (int i = 0; i < filtered.size(); i++) {
                if (filtered.get(i).key().serialize().equals(prevKey)) {
                    selected = i;
                    foundPrev = true;
                    break;
                }
            }
            if (!foundPrev && routeChanged) routeRemoved = true;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, filtered.size() - rows)));
        if (selected >= 0) scroll = Math.max(Math.min(scroll, selected), selected - rows + 1);
        detail.reset();
        updateButtons();
    }

    private void select(int index) {
        selected = index;
        if (selected >= 0) scroll = Math.max(Math.min(scroll, selected), selected - rows + 1);
        // Acknowledging a route clears reload-staleness banners once the player inspects/selects a replacement route (§6.2).
        if (routeChanged && index >= 0) {
            routeChanged = false;
            routeRemoved = false;
        }
        detail.reset();
        invalidatePending();
        updateButtons();
        batch(BatchActionC2S.Action.PREVIEW);
    }

    @Nullable
    private PlanListS2C.Entry current() {
        return selected >= 0 && selected < filtered.size() ? filtered.get(selected) : null;
    }

    private int activeMenuId() {
        if (plans.menuId() >= 0) return plans.menuId();
        if (minecraft != null && minecraft.player != null
                && minecraft.player.containerMenu instanceof com.otectus.immersivebrewing.menu.StationMenu sm
                && sm.pos().equals(plans.pos())) {
            return sm.containerId;
        }
        return com.otectus.immersivebrewing.menu.StationMenu.FOCUS_MENU_ID;
    }

    private int activeFocusEpoch() {
        if (activeMenuId() >= 0) return 0;
        if (plans.focusEpoch() > 0) return plans.focusEpoch();
        return com.otectus.immersivebrewing.client.workshop.ClientWorkshop.epoch();
    }

    private java.util.UUID stationIncarnation() {
        if (minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(plans.pos()) instanceof com.otectus.immersivebrewing.blockentity.StationBlockEntity st) {
            return st.incarnation();
        }
        return com.otectus.immersivebrewing.blockentity.StationVisual.NONE;
    }

    private void updateButtons() {
        if (layout == null || layout.resizeNotice) return;
        if (plans.problem() != null) {
            applyProblemOnlyVisibility();
            return;
        }
        if (brew == null) return;
        boolean blocked = ClientPacketHandler.syncBlocked() || !EffectivePolicy.clientReady();
        boolean awaitingAction = pendingActionTicks > 0;
        PlanListS2C.Entry e = current();
        brew.active = !blocked && !awaitingAction && e != null && e.available();
        boolean tooLong = e != null && e.key().serialize().length() > com.otectus.immersivebrewing.guide.PlayerGuide.MAX_KEY;
        favorite.active = e != null && !e.contextual() && !tooLong;
        favorite.setTooltip(Tooltip.create(Component.translatable(tooLong
                ? "notebook.immersive_brewing.favorite.too_long" : "notebook.immersive_brewing.tab.favorites")));
        favorite.setMessage(Component.literal(e != null && ClientGuide.isFavorite(e.key().serialize()) ? "★" : "☆"));
        boolean previewMatches = e != null && preview != null && preview.problem() == null
                && preview.plan().equals(e.key().serialize()) && preview.count() == quantity
                && preview.kits() == kits && preview.carrier() == carrier;
        if (prepare != null) prepare.active = !blocked && !awaitingAction && previewMatches;
        if (finish != null) finish.active = !blocked && !awaitingAction && previewMatches && e.finishReady();
        if (previous != null) previous.active = !queryInFlight && page > 0;
        if (next != null) next.active = !queryInFlight && (page + 1) * com.otectus.immersivebrewing.recipe.CatalogSearch.PAGE_SIZE < plans.total();
        if (kitsButton != null) {
            kitsButton.setTooltip(Tooltip.create(Component.translatable("staging.immersive_brewing.kits." + kits.name().toLowerCase(Locale.ROOT))));
        }

        if (compact) {
            boolean showList = viewPage == PlanLayout.Page.LIST;
            boolean showDetail = viewPage == PlanLayout.Page.DETAIL;
            boolean showSettings = layout.settingsPageRequired ? viewPage == PlanLayout.Page.SETTINGS : showList;
            if (layout.settingsPageRequired) {
                repositionSettingsWidgets(showSettings);
            } else {
                previous.visible = next.visible = servingsButton.visible = carrierButton.visible = showSettings;
                search.visible = filterButton.visible = alternativesButton.visible = showSettings;
            }
            kitsButton.visible = prepare.visible = finish.visible = showDetail;
            brew.visible = favorite.visible = showDetail;
            if (togglePage != null) togglePage.visible = true;
            if (settingsPageButton != null) settingsPageButton.visible = showList;
        }
        if (prepare != null && finish != null && (!compact || viewPage == PlanLayout.Page.DETAIL)) {
            boolean finishing = e != null && e.finishReady();
            prepare.visible = !finishing;
            finish.visible = finishing;
            Button operation = finishing ? finish : prepare;
            applyRect(operation, layout.operationButton);
        }
        for (int i = 0; i < rowButtons.size(); i++) {
            Button b = rowButtons.get(i);
            int index = scroll + i;
            b.visible = (!compact || viewPage == PlanLayout.Page.LIST) && index < filtered.size();
            if (b.visible) {
                var entry = filtered.get(index);
                b.setMessage(Component.literal(index == selected ? "> " : "").append(entry.output().getHoverName()));
            }
        }
    }

    private void repositionSettingsWidgets(boolean showSettings) {
        PlanLayout.Rect clip = layout.settingsArea;
        AbstractWidget[] widgets = {search, filterButton, alternativesButton, carrierButton, previous, servingsButton, next};
        PlanLayout.Rect[] bases = {layout.search, layout.filterButton, layout.alternativesButton, layout.carrierButton,
                layout.previousButton, layout.servingsButton, layout.nextButton};
        for (int i = 0; i < widgets.length; i++) {
            if (widgets[i] == null) continue;
            PlanLayout.Rect r = layout.settingsChildRect(bases[i], settingsScroll);
            applyRect(widgets[i], r);
            widgets[i].visible = showSettings && r.y() >= clip.y() && r.bottom() <= clip.bottom();
        }
    }

    private List<Integer> availableCarrierSlots() {
        List<Integer> slots = new ArrayList<>();
        if (minecraft == null || minecraft.player == null) return slots;
        for (int i = 0; i < 36; i++) {
            if (minecraft.player.getInventory().getItem(i).getItem() instanceof BatchCarrierItem) {
                slots.add(i);
            }
        }
        if (minecraft.player.getOffhandItem().getItem() instanceof BatchCarrierItem) {
            slots.add(BatchStaging.OFFHAND_CARRIER);
        }
        if ((!EffectivePolicy.clientReady() || EffectivePolicy.client().curiosAvailable())
                && CuriosCarrierCompat.findEquippedCarrier(minecraft.player) != null) {
            slots.add(BatchStaging.CURIOS_CARRIER);
        }
        return slots;
    }

    private int nextCarrierSlot(int current) {
        List<Integer> slots = availableCarrierSlots();
        if (slots.isEmpty()) return BatchStaging.NO_CARRIER;
        if (current == BatchStaging.NO_CARRIER) return slots.get(0);
        int idx = slots.indexOf(current);
        if (idx < 0) return slots.get(0);
        return idx + 1 < slots.size() ? slots.get(idx + 1) : BatchStaging.NO_CARRIER;
    }

    private ItemStack carrierStackForSlot(int slot) {
        if (minecraft == null || minecraft.player == null) return ItemStack.EMPTY;
        if (slot >= 0 && slot < 36) return minecraft.player.getInventory().getItem(slot);
        if (slot == BatchStaging.OFFHAND_CARRIER) return minecraft.player.getOffhandItem();
        if (slot == BatchStaging.CURIOS_CARRIER) {
            var curio = CuriosCarrierCompat.findEquippedCarrier(minecraft.player);
            return curio == null ? ItemStack.EMPTY : curio.stack();
        }
        return ItemStack.EMPTY;
    }

    private Component carrierButtonLabel(int slot) {
        if (slot == BatchStaging.NO_CARRIER) return Component.translatable("staging.immersive_brewing.carrier");
        Component where = slot == BatchStaging.OFFHAND_CARRIER
                ? Component.translatable("staging.immersive_brewing.carrier_offhand")
                : slot == BatchStaging.CURIOS_CARRIER
                ? Component.translatable("staging.immersive_brewing.carrier_curios")
                : Component.translatable("staging.immersive_brewing.carrier_selected", slot + 1);
        ItemStack stack = carrierStackForSlot(slot);
        String loadout = stack.isEmpty() ? null : CarrierContents.meta(stack).loadoutName();
        return loadout == null || loadout.isEmpty() ? where : where.copy().append(" · ").append(Component.literal(loadout));
    }

    private void start() {
        PlanListS2C.Entry e = current();
        if (e == null || !e.available() || ClientPacketHandler.syncBlocked() || !EffectivePolicy.clientReady() || pendingActionTicks > 0) return;
        boolean assist = ClientConfig.get(ClientConfig.REQUEST_ASSIST);
        float time = assist ? (float) (double) ClientConfig.get(ClientConfig.ASSIST_TIME) : 1F;
        float band = assist ? (float) (double) ClientConfig.get(ClientConfig.ASSIST_BAND) : 1F;
        long epoch = ClientPacketHandler.committedSyncEpoch();
        pendingActionTicks = ACTION_TIMEOUT_TICKS;
        ModNetwork.sendToServer(new StartBrewC2S(plans.pos(), epoch, activeMenuId(), activeFocusEpoch(),
                ClientPacketHandler.nextClientRequestId(), plans.generation(), e.key(), time, band));
        updateButtons();
    }

    private void toggleFavorite() {
        PlanListS2C.Entry e = current();
        if (e == null || e.contextual()) return;
        String key = e.key().serialize();
        if (key.length() > com.otectus.immersivebrewing.guide.PlayerGuide.MAX_KEY) return;
        NotebookPrefsC2S.Action action = ClientGuide.isFavorite(key) ? NotebookPrefsC2S.Action.REMOVE_FAVORITE : NotebookPrefsC2S.Action.ADD_FAVORITE;
        ModNetwork.sendToServer(new NotebookPrefsC2S(action, key, e.output(), 0));
    }

    @Override
    public void tick() {
        if (pendingActionTicks > 0) pendingActionTicks--;
        if (debounce >= 0 && --debounce < 0) query();
        long liveEpoch = ClientPacketHandler.committedSyncEpoch();
        boolean epochChanged = liveEpoch > 0 && queriedSyncEpoch > 0 && liveEpoch != queriedSyncEpoch;
        boolean genChanged = ServerCatalog.ready() && plans.generation() != 0
                && plans.generation() != ServerCatalog.generation()
                && queriedGeneration != ServerCatalog.generation();
        if (epochChanged || genChanged) {
            invalidatePending();
            routeChanged = true;
            query();
        }
        updateButtons();
    }

    private void query() {
        String text = search == null ? "" : search.getValue();
        request++;
        invalidatePending();
        queryInFlight = true;
        queriedGeneration = ServerCatalog.generation();
        queriedSyncEpoch = ClientPacketHandler.committedSyncEpoch();
        List<String> aliases = new ArrayList<>();
        String lower = text.toLowerCase(Locale.ROOT).trim();
        if (!lower.isEmpty()) {
            BuiltInRegistries.POTION.holders().forEach(holder -> {
                ItemStack s = PotionContents.createItemStack(Items.POTION, holder);
                if (s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(lower)) {
                    aliases.add(String.valueOf(holder.key().location()));
                }
            });
            for (var effect : BuiltInRegistries.MOB_EFFECT) {
                if (effect.getDisplayName().getString().toLowerCase(Locale.ROOT).contains(lower)) {
                    aliases.add(String.valueOf(BuiltInRegistries.MOB_EFFECT.getKey(effect)));
                }
            }
            for (var item : BuiltInRegistries.ITEM) {
                if (new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT).contains(lower)) {
                    aliases.add(String.valueOf(BuiltInRegistries.ITEM.getKey(item)));
                }
            }
        }
        ModNetwork.sendToServer(new NotebookPrefsC2S(NotebookPrefsC2S.Action.SET_SEARCH, text, ItemStack.EMPTY, 0));
        long epoch = ClientPacketHandler.committedSyncEpoch();
        int menuId = activeMenuId();
        int focusEpoch = activeFocusEpoch();
        List<String> bounded = CatalogQueryC2S.boundAliases(plans.pos(), epoch, menuId, focusEpoch, request,
                text, aliases.stream().distinct().limit(256).toList(), flags, page, alternatives, quantity);
        ModNetwork.sendToServer(new CatalogQueryC2S(plans.pos(), epoch, menuId, focusEpoch, request, text, bounded, flags, page, alternatives, quantity));
    }

    public void accept(PlanListS2C message) {
        if (!message.pos().equals(plans.pos()) || message.request() > 0 && message.request() < request) return;
        String selectedKey = current() == null ? "" : current().key().serialize();
        plans = message;
        page = message.page();
        queryInFlight = false;
        invalidatePending();
        refilter();
        if (message.servings() > 0) {
            quantity = Math.max(1, Math.min(maxServingsLimit(), message.servings()));
            if (servingsButton != null) servingsButton.setMessage(Component.translatable("notebook.immersive_brewing.servings", quantity));
        }
        if (message.request() == PlanListS2C.SELECTED_ROUTE) {
            debounce = -1;
            flags = 0;
            search = null;
            rebuildWidgets();
            return;
        }
        boolean preserved = false;
        for (int i = 0; i < filtered.size(); i++) {
            if (filtered.get(i).key().serialize().equals(selectedKey)) {
                selected = i;
                preserved = true;
                break;
            }
        }
        if (!selectedKey.isEmpty() && !preserved && routeChanged) {
            routeRemoved = true;
        }
        if (current() != null) batch(BatchActionC2S.Action.PREVIEW);
        applyProblemOnlyVisibility();
    }

    public void preview(BatchPreviewS2C message) {
        if (current() != null
                && message.pos().equals(plans.pos())
                && message.plan().equals(current().key().serialize())
                && message.count() == quantity
                && message.kits() == kits
                && message.carrier() == carrier
                && message.request() >= previewRequest) {
            preview = message;
            pendingActionTicks = 0;
            updateButtons();
        }
    }

    private void batch(BatchActionC2S.Action action) {
        var entry = current();
        if (entry == null) return;
        if (action != BatchActionC2S.Action.PREVIEW && pendingActionTicks > 0) return;
        int reqId = action == BatchActionC2S.Action.PREVIEW
                ? (previewRequest = ClientPacketHandler.nextClientRequestId())
                : (preview != null ? preview.request() : ClientPacketHandler.nextClientRequestId());
        if (action != BatchActionC2S.Action.PREVIEW) pendingActionTicks = ACTION_TIMEOUT_TICKS;
        long epoch = ClientPacketHandler.committedSyncEpoch();
        ModNetwork.sendToServer(new BatchActionC2S(plans.pos(), action, entry.key().serialize(), quantity, kits, carrier,
                preview == null ? 0 : preview.revision(), activeMenuId(), activeFocusEpoch(), reqId, epoch, stationIncarnation()));
        updateButtons();
    }

    public PlanListS2C plans() {
        return plans;
    }

    /** Later results of a search, for the planner that is open at that Kettle though another screen stands over it. */
    public static void update(PlanListS2C message) {
        KettlePlanScreen planner = open.get();
        if (planner != null && planner.plans.pos().equals(message.pos())) planner.accept(message);
    }

    @Override
    public void onClose() {
        if (open.get() == this) open.clear();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (layout != null && !layout.resizeNotice && (!compact || viewPage == PlanLayout.Page.DETAIL) && detail.click(mx, my, button)) return true;
        if (layout != null && !layout.resizeNotice && (!compact || viewPage == PlanLayout.Page.LIST)) {
            for (int i = 0; button == 0 && plans.problem() == null && i < rows; i++) {
                int index = scroll + i;
                if (index >= filtered.size()) break;
                if (layout.rowRect(i).contains(mx, my)) {
                    select(index);
                    if (compact) {
                        viewPage = PlanLayout.Page.DETAIL;
                        rebuildWidgets();
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (layout == null || layout.resizeNotice) return super.mouseScrolled(mx, my, scrollX, scrollY);
        if (layout.settingsPageRequired && viewPage == PlanLayout.Page.SETTINGS && layout.settingsArea.contains(mx, my)) {
            int maxScroll = Math.max(0, layout.settingsContentHeight() - layout.settingsArea.h() + 24);
            settingsScroll = Math.max(0, Math.min(maxScroll, settingsScroll - (int) Math.signum(scrollY) * 16));
            repositionSettingsWidgets(true);
            return true;
        }
        if ((!compact || viewPage == PlanLayout.Page.DETAIL) && detail.wheel(mx, my, scrollY)) return true;
        if ((compact && viewPage != PlanLayout.Page.LIST) || !layout.listInset.contains(mx, my)) {
            return super.mouseScrolled(mx, my, scrollX, scrollY);
        }
        int max = Math.max(0, filtered.size() - rows);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
        updateButtons();
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return detail.drag(my) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        detail.release();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (layout == null || layout.resizeNotice) return super.keyPressed(keyCode, scanCode, modifiers);
        if ((search == null || !search.isFocused()) && (!compact || viewPage == PlanLayout.Page.DETAIL) && detail.key(keyCode)) return true;
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN && !filtered.isEmpty() && (!compact || viewPage == PlanLayout.Page.LIST)) {
            select(Math.min(filtered.size() - 1, selected + 1));
            if (selected >= scroll + rows) scroll = selected - rows + 1;
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_UP && !filtered.isEmpty() && (!compact || viewPage == PlanLayout.Page.LIST)) {
            select(Math.max(0, selected - 1));
            if (selected < scroll) scroll = selected;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        Ui.panel(g, px, py, pw, ph);
        Ui.Palette p = Ui.palette();
        Component title = plans.input().isEmpty() || plans.servings() <= 0
                ? Component.translatable("screen.immersive_brewing.plans")
                : Component.translatable("screen.immersive_brewing.plans_for", plans.servings(), plans.input().getHoverName());
        Ui.fit(g, title, layout.titleRect.x(), layout.titleRect.y(), layout.titleRect.w(), p.text());

        if (layout.resizeNotice) {
            Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.resize"),
                    layout.detailArea.x(), layout.detailArea.y(), layout.detailArea.w(), p.warn());
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }

        if (plans.problem() != null) {
            detail.bounds(px + 6, py + 30, pw - 12, Math.max(20, ph - 62));
            detail.begin(g);
            int bottom = detail.top() + Ui.wrapped(g, plans.problem(), px + 6, detail.top(), detail.width(), p.bad());
            detail.end(g, bottom);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }

        if (layout.settingsPageRequired && viewPage == PlanLayout.Page.SETTINGS) {
            Ui.inset(g, layout.settingsArea.x() - 1, layout.settingsArea.y() - 1, layout.settingsArea.w() + 2, layout.settingsArea.h() + 2);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }

        if (!compact || viewPage == PlanLayout.Page.LIST) {
            Ui.inset(g, layout.listInset.x(), layout.listInset.y(), layout.listInset.w(), layout.listInset.h());
            if (queryInFlight || !EffectivePolicy.clientReady()) {
                Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.waiting"),
                        px + 10, layout.listTopY + 4, listW - 20, p.insetMuted());
            } else if (filtered.isEmpty()) {
                Ui.wrapped(g, Component.translatable("screen.immersive_brewing.no_plans"),
                        px + 10, layout.listTopY + 4, listW - 20, p.insetMuted());
            }
            if (filtered.size() > rows && rows > 0) {
                int barH = rows * ROW;
                int knob = Math.max(10, barH * rows / filtered.size());
                int ky = layout.listTopY + (barH - knob) * scroll / Math.max(1, filtered.size() - rows);
                g.fill(px + listW - 6, ky, px + listW - 4, ky + knob, p.muted());
            }
            Component pageLabel = plans.incomplete()
                    ? Component.translatable("catalog.immersive_brewing.incomplete_short", plans.total())
                    : Component.translatable("catalog.immersive_brewing.page", page + 1, plans.total());
            Ui.fit(g, pageLabel, px + 6, layout.pageLabelY, listW - 12, p.muted());
        }

        if (!compact || viewPage == PlanLayout.Page.DETAIL) {
            detail.begin(g);
            int bottom = details(g, current());
            detail.end(g, bottom);
        }

        super.render(g, mouseX, mouseY, partialTick);

        if ((!compact || viewPage == PlanLayout.Page.LIST) && plans.incomplete()
                && Ui.inside(mouseX, mouseY, px + 6, layout.pageLabelY, listW - 12, 10)) {
            g.renderTooltip(font, font.split(Component.translatable("catalog.immersive_brewing.incomplete", plans.total()),
                    Math.min(240, width - 24)), mouseX, mouseY);
        }
        if (layout.titleRect.contains(mouseX, mouseY) && font.width(title) > layout.titleRect.w()) {
            g.renderTooltip(font, font.split(title, 240), mouseX, mouseY);
        }
        for (int i = 0; (!compact || viewPage == PlanLayout.Page.LIST) && i < rows && scroll + i < filtered.size(); i++) {
            if (layout.rowRect(i).contains(mouseX, mouseY)) {
                g.renderTooltip(font, filtered.get(scroll + i).output(), mouseX, mouseY);
                break;
            }
        }
    }

    private int details(GuiGraphics g, @Nullable PlanListS2C.Entry e) {
        if (e == null) {
            if (queryInFlight || !EffectivePolicy.clientReady()) {
                return detail.top() + Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.waiting"),
                        layout.detailArea.x(), detail.top(), detail.width(), Ui.palette().muted());
            }
            if (routeRemoved) {
                return detail.top() + Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.removed"),
                        layout.detailArea.x(), detail.top(), detail.width(), Ui.palette().warn());
            }
            return detail.top();
        }
        Ui.Palette p = Ui.palette();
        int x = layout.detailArea.x();
        int w = detail.width();
        int y = detail.top();
        g.renderItem(e.output(), x, y);
        y += Math.max(20, Ui.wrapped(g, e.output().getHoverName(), x + 20, y + 4, w - 20, p.text()) + 6);
        Component tier = Component.translatable("tier.immersive_brewing." + e.tier());
        y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.tier_time", tier, e.seconds()), x, y, w, p.muted()) + 1;
        y += Ui.wrapped(g, Component.translatable("staging.immersive_brewing.bottles", quantity, plans.input().getHoverName()), x, y, w, p.text()) + 2;

        if (routeRemoved) y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.removed"), x, y, w, p.warn()) + 2;
        if (routeChanged) y += Ui.wrapped(g, Component.translatable("catalog.immersive_brewing.reloaded"), x, y, w, p.warn()) + 2;
        if (e.missing() != null) y += Ui.wrapped(g, e.missing(), x, y, w, p.bad()) + 2;
        if (preview != null && preview.problem() != null) y += Ui.wrapped(g, preview.problem(), x, y, w, p.bad()) + 2;

        g.drawString(font, Component.translatable("screen.immersive_brewing.plan.costs"), x, y, p.accent(), false);
        y += 10;
        for (PlanListS2C.Cost c : e.costs()) {
            boolean enough = c.loaded() + c.kitGroups() >= c.needed();
            Component line = Component.translatable(c.kitGroups() > 0 ? "screen.immersive_brewing.plan.cost_kits" : "screen.immersive_brewing.plan.cost",
                    c.needed(), new ItemStack(c.item()).getHoverName(), c.loaded(), c.kitGroups());
            y += Ui.wrapped(g, Component.literal(enough ? "✔ " : "✖ ").append(line), x, y, w, enough ? p.text() : p.bad());
            if (c.preparable() && c.kitGroups() == 0) {
                y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.preparable"), x + 8, y, w - 8, p.muted());
            }
        }
        boolean fuelOk = e.fuelAvailable() >= e.fuelNeeded();
        y += Ui.wrapped(g, Component.literal(fuelOk ? "✔ " : "✖ ").append(Component.translatable("screen.immersive_brewing.plan.fuel",
                e.fuelNeeded(), e.fuelAvailable())), x, y, w, fuelOk ? p.text() : p.bad());

        DisplayStacks.Summary returns = preview != null && preview.problem() == null ? preview.remainders() : e.remainders();
        for (DisplayStacks.Entry remainder : returns.entries()) {
            Component line = Component.translatable("screen.immersive_brewing.plan.returns", remainder.total(), remainder.icon().getHoverName());
            if (remainder.shortened()) {
                line = line.copy().append(" (").append(Component.translatable("screen.immersive_brewing.details_shortened")).append(")");
            }
            y += Ui.wrapped(g, line, x, y, w, p.muted());
        }
        if (returns.omittedKinds() > 0) {
            y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.omitted",
                    returns.omittedKinds(), returns.omittedUnits()), x, y, w, p.warn());
        }
        y += 4;
        for (int i = 0; i < e.steps().size(); i++) {
            PlanListS2C.Step step = e.steps().get(i);
            ItemStack reagent = new ItemStack(step.reagent());
            g.renderItem(reagent, x, y + 2);
            int used = Ui.wrapped(g, Component.literal((i + 1) + ". ").append(reagent.getHoverName()), x + 22, y, w - 22, p.text());
            used += Ui.wrapped(g, Component.translatable("phase.immersive_brewing." + step.phase().serialized()), x + 22, y + used, w - 22, p.muted());
            y += Math.max(22, used) + 4;
        }
        y += 2;
        y += Ui.wrapped(g, Component.translatable(e.qualityAffectsEffects() ? "screen.immersive_brewing.plan.quality_effects"
                : "screen.immersive_brewing.plan.quality_recorded"), x, y, w, p.muted());
        if (preview != null && preview.problem() == null) {
            y += Ui.wrapped(g, Component.translatable("staging.immersive_brewing.preview",
                    preview.extraction(), preview.paddleUses() < 0 ? "—" : preview.paddleUses()), x, y, w, p.good());
        }
        if (expanded) {
            y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.extraction",
                    preview != null && preview.problem() == null ? preview.extraction() : e.expectedExtraction()), x, y, w, p.muted());
            if (ClientConfig.get(ClientConfig.REQUEST_ASSIST)) {
                EffectivePolicy pol = EffectivePolicy.clientReady() ? EffectivePolicy.client() : EffectivePolicy.DEFAULT;
                boolean allowed = EffectivePolicy.clientReady()
                        ? pol.allowAssistedControls()
                        : ServerConfig.get(ServerConfig.ALLOW_ASSISTED_CONTROLS);
                double maxTime = EffectivePolicy.clientReady()
                        ? pol.maxAssistTimeMultiplier()
                        : ServerConfig.get(ServerConfig.MAX_ASSIST_TIME_MULTIPLIER);
                double maxBand = EffectivePolicy.clientReady()
                        ? pol.maxAssistBandMultiplier()
                        : ServerConfig.get(ServerConfig.MAX_ASSIST_BAND_MULTIPLIER);
                double time = allowed ? Math.min(ClientConfig.get(ClientConfig.ASSIST_TIME), maxTime) : 1.0;
                double band = allowed ? Math.min(ClientConfig.get(ClientConfig.ASSIST_BAND), maxBand) : 1.0;
                y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.assistance_policy", time, band), x, y, w, p.muted());
            }
            y += Ui.wrapped(g, Component.translatable("staging.immersive_brewing.breakpoint"), x, y, w, p.muted());
            if (plans.omitted() > 0) y += Ui.wrapped(g, Component.translatable("catalog.immersive_brewing.omitted", plans.omitted()), x, y, w, p.warn());
            y += Ui.wrapped(g, Component.translatable("catalog.immersive_brewing.contextual_unknown"), x, y, w, p.muted());
        }
        if (e.contextual()) y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.contextual"), x, y, w, p.warn());
        if (e.finishingSeconds() > 0) y += Ui.wrapped(g, Component.translatable("finishing.immersive_brewing.explain", e.finishingSeconds()), x, y, w, p.muted());
        return y + 4;
    }
}
