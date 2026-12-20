package com.otectus.immersivebrewing.client.screen;

import com.otectus.immersivebrewing.client.ClientGuide;
import com.otectus.immersivebrewing.config.ClientConfig;
import com.otectus.immersivebrewing.minigame.brewing.KettleSetup;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.NotebookPrefsC2S;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import com.otectus.immersivebrewing.network.packet.StartBrewC2S;
import com.otectus.immersivebrewing.network.packet.CatalogQueryC2S;
import com.otectus.immersivebrewing.network.packet.BatchActionC2S;
import com.otectus.immersivebrewing.network.packet.BatchPreviewS2C;
import com.otectus.immersivebrewing.blockentity.BatchStaging;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Choosing a plan (spec 13): every path the server validated from the bottles in the rack, searchable, with each step,
 * the exact reagents (raw and prepared), fuel charges, returned containers, the expected time and what is missing.
 * Alternatives that reach the same potion are listed separately so a rare reagent is never spent silently.
 */
public class KettlePlanScreen extends Screen {
    private static final int ROW = 20;
    /** The planner on screen, or the one another screen (a recipe page) stands over. */
    private static WeakReference<KettlePlanScreen> open = new WeakReference<>(null);
    @Nullable
    private final Screen parent;
    private PlanListS2C plans;
    private final List<PlanListS2C.Entry> filtered = new ArrayList<>();
    private final Map<String, Integer> outputCounts = new HashMap<>();
    private EditBox search;
    private Button brew, filterButton, alternativesButton;
    private Button favorite, togglePage, backButton;
    private Button prepare, finish, previous, next, servingsButton, carrierButton, kitsButton;
    private BatchPreviewS2C preview;
    private BatchStaging.Kits kits=BatchStaging.Kits.RAW;
    private int flags, page, request, debounce=-1, quantity, carrier=-1, queriedGeneration=-1;
    private boolean compact, detailPage;
    private boolean expanded;
    private boolean routeChanged;
    private boolean alternatives;
    private final List<Button> rowButtons=new ArrayList<>();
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
        try { flags = Integer.parseInt(ClientGuide.catalogFilter().replace("catalog:", "")); }
        catch (NumberFormatException ignored) { flags = 0; }
        if (flags != 0 && flags != 1 && flags != 2 && flags != 4 && flags != 8 && flags != 16) flags = 0;
        if (plans.request() == PlanListS2C.SELECTED_ROUTE) flags = 0;
        quantity=plans.servings()>0?plans.servings():ClientGuide.preferredServings();
        for (PlanListS2C.Entry e : plans.entries()) outputCounts.merge(e.output().getDescriptionId() + e.output().getHoverName().getString(), 1, Integer::sum);
    }

    /** Recreate bounded widgets after changing the compact page, retaining query and selection state. */
    @Override
    protected void rebuildWidgets() {
        clearWidgets();
        init();
    }

    @Override
    protected void init() {
        open = new WeakReference<>(this);
        pw = Math.min(width - 12, 420);
        ph = Math.min(height - 12, 260);
        compact = width < 480 || height < 300;
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        listW = compact ? pw - 12 : Math.max(130, pw * 2 / 5);
        rows = compact ? Math.max(1, (ph - 142) / ROW) : Math.max(2, (ph - 110) / ROW);
        List<Integer> availableCarriers = availableCarrierSlots();
        if (!availableCarriers.contains(carrier)) carrier = BatchStaging.NO_CARRIER;
        String query = search == null ? (plans.request() == PlanListS2C.SELECTED_ROUTE ? ""
                : plans.query().isEmpty() ? ClientGuide.search() : plans.query()) : search.getValue();
        search = new EditBox(font, px + 6, py + 20, listW - 6, 14, Component.translatable("screen.immersive_brewing.search"));
        Ui.hint(search, Component.translatable("screen.immersive_brewing.search_hint"));
        search.setValue(query);
        search.setMaxLength(128);
        search.setResponder(s -> { page=0;debounce=6; });
        addRenderableWidget(search);
        filterButton=addRenderableWidget(Button.builder(Component.translatable("catalog.immersive_brewing.filter."+flags), b->{
            flags=switch(flags){case 0->1;case 1->2;case 2->4;case 4->8;case 8->16;default->0;};
            b.setMessage(Component.translatable("catalog.immersive_brewing.filter."+flags));page=0;
            ModNetwork.sendToServer(new NotebookPrefsC2S(NotebookPrefsC2S.Action.SET_FILTER,"catalog:"+flags,ItemStack.EMPTY,0));query();
        }).bounds(px+6,py+38,listW-42,18).build());
        alternativesButton=addRenderableWidget(Button.builder(Component.literal("≋"),b->{alternatives=!alternatives;page=0;query();})
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("catalog.immersive_brewing.alternatives")))
                .bounds(px+listW-32,py+38,26,18).build());
        int compactListSplit = (listW - 16) / 2;
        int compactDetailPair = pw - 12 - 18 - 8;
        int compactDetailHalf = compactDetailPair / 2;
        if (compact) {
            togglePage = addRenderableWidget(Button.builder(Component.translatable(detailPage
                    ? "screen.immersive_brewing.plan.show_results" : "screen.immersive_brewing.plan.show_route"), b -> {
                detailPage = !detailPage; rebuildWidgets();
            }).bounds(detailPage ? px + 6 : px + 6 + compactListSplit + 4,
                    detailPage ? py + ph - 88 : py + ph - 24,
                    detailPage ? pw - 12 : listW - 12 - compactListSplit - 4, 18).build());
        } else {
            togglePage = null;
        }
        int actionW = (pw - listW - 40) / 2;
        brew = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.brew"), b -> start())
                .bounds(compact ? px + 6 + compactDetailHalf + 4 : px + pw - actionW - 6, py + ph - 24,
                        compact ? compactDetailPair - compactDetailHalf : actionW, 18).build());
        favorite = addRenderableWidget(Button.builder(Component.literal("☆"), b -> toggleFavorite())
                .bounds(compact ? px + pw - 24 : px + listW + actionW + 10, py + ph - 24, 18, 18).build());
        backButton = addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
                .bounds(px + (compact ? 6 : listW + 8), py + ph - 24,
                        compact ? (detailPage ? compactDetailHalf : compactListSplit) : actionW, 18).build());
        prepare=addRenderableWidget(Button.builder(Component.translatable("staging.immersive_brewing.prepare"),b->batch(BatchActionC2S.Action.PREPARE))
                .bounds(compact ? px + 6 : px+listW+8, compact ? py+ph-67 : py+ph-66, compact ? (pw-16)/2 : (pw-listW-18)/2, 18).build());
        finish=addRenderableWidget(Button.builder(Component.translatable("finishing.immersive_brewing.finish"),b->batch(BatchActionC2S.Action.FINISH))
                .bounds(compact ? px + pw/2 + 2 : px+listW+10+(pw-listW-18)/2, compact ? py+ph-67 : py+ph-66, compact ? (pw-16)/2 : (pw-listW-18)/2, 18).build());
        kitsButton=addRenderableWidget(Button.builder(Component.translatable("staging.immersive_brewing.kits."+kits.name().toLowerCase(Locale.ROOT)),b->{
            kits=BatchStaging.Kits.values()[(kits.ordinal()+1)%BatchStaging.Kits.values().length];
            b.setMessage(Component.translatable("staging.immersive_brewing.kits."+kits.name().toLowerCase(Locale.ROOT)));preview=null;batch(BatchActionC2S.Action.PREVIEW);
        }).bounds(compact ? px+6 : px+listW+8,py+ph-46,compact ? pw-12 : pw-listW-16,18).build());
        previous=addRenderableWidget(Button.builder(Component.literal("<"),b->{page=Math.max(0,page-1);query();})
                .bounds(px+6, compact ? py+ph-45 : py+ph-24, 22, 18).build());
        next=addRenderableWidget(Button.builder(Component.literal(">"),b->{page++;query();})
                .bounds(px+listW-30, compact ? py+ph-45 : py+ph-24, 22, 18).build());
        servingsButton = addRenderableWidget(Button.builder(Component.translatable("notebook.immersive_brewing.servings",quantity),b->{
            // Within the server's own limit (its config is synced here): the server would clamp anything above it back, and the
            // cycle would never reach one again.
            quantity=quantity%com.otectus.immersivebrewing.config.ServerConfig.maxBatchServings()+1;
            b.setMessage(Component.translatable("notebook.immersive_brewing.servings",quantity));
            ModNetwork.sendToServer(new NotebookPrefsC2S(NotebookPrefsC2S.Action.SET_SERVINGS,"",ItemStack.EMPTY,quantity));query();
        }).bounds(px+30, compact ? py+ph-45 : py+ph-24, listW-62, 18).build());
        carrierButton=addRenderableWidget(Button.builder(carrierButtonLabel(carrier), b -> {
            carrier = nextCarrierSlot(carrier);
            b.setMessage(carrierButtonLabel(carrier));
            preview=null;batch(BatchActionC2S.Action.PREVIEW);
        }).bounds(px+6, compact ? py+ph-66 : py+ph-46, listW-12, 18).build());
        detail.bounds(compact ? px + 6 : px + listW + 6, py + 20,
                compact ? pw - 12 : pw - listW - 12, compact ? ph - 112 : ph - 90);
        rowButtons.clear();
        for(int i=0;i<rows;i++) { final int row=i;
            rowButtons.add(addRenderableWidget(Button.builder(Component.empty(),b->{if(scroll+row<filtered.size()) { select(scroll+row); if(compact) { detailPage=true; rebuildWidgets(); } }})
                    .bounds(px+6,py+60+i*ROW,listW-12,ROW-2).build()));
        }
        addRenderableWidget(Button.builder(Component.literal("i"),b->{expanded=!expanded;detail.reset();})
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.immersive_brewing.details")))
                .bounds(px+pw-23,py+4,17,12).build());
        refilter();
        if (!query.isEmpty() || flags != 0) debounce = 0;
        if (!filtered.isEmpty()) select(Math.max(0,selected));
        if (plans.problem() != null) {
            // Nothing to choose from: only the explanation and Back.
            search.visible = false;
            favorite.visible = false;
            brew.visible = false;
            for(var child:children()) if(child instanceof net.minecraft.client.gui.components.AbstractWidget widget)
                widget.visible=widget instanceof Button button&&button.getMessage().getString().equals(Component.translatable("gui.back").getString());
        }
    }

    private void refilter() {
        PlanListS2C.Entry previousSelection=current();
        filtered.clear();
        List<PlanListS2C.Entry> favorites = new ArrayList<>();
        for (PlanListS2C.Entry e : plans.entries()) {
            if (ClientGuide.isFavorite(e.key().serialize())) favorites.add(e);
            else filtered.add(e);
        }
        filtered.addAll(0, favorites);
        selected = filtered.isEmpty() ? -1 : 0;
        if(previousSelection!=null) for(int i=0;i<filtered.size();i++)
            if(filtered.get(i).key().serialize().equals(previousSelection.key().serialize())) { selected=i;break; }
        scroll=Math.max(0,Math.min(scroll,Math.max(0,filtered.size()-rows)));
        if(selected>=0) scroll=Math.max(Math.min(scroll,selected),selected-rows+1);
        detail.reset();
        updateButtons();
    }

    private static boolean matches(PlanListS2C.Entry e, String q) {
        if (e.output().getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)) return true;
        for (PlanListS2C.Step s : e.steps()) {
            if (new ItemStack(s.reagent()).getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)) return true;
        }
        return false;
    }

    private void select(int index) {
        selected = index;
        if(selected>=0) scroll=Math.max(Math.min(scroll,selected),selected-rows+1);
        detail.reset();
        updateButtons();
        preview=null;
        batch(BatchActionC2S.Action.PREVIEW);
    }

    @Nullable
    private PlanListS2C.Entry current() {
        return selected >= 0 && selected < filtered.size() ? filtered.get(selected) : null;
    }

    private void updateButtons() {
        if (brew == null) return;
        PlanListS2C.Entry e = current();
        brew.active = e != null && e.available();
        boolean tooLong=e!=null&&e.key().serialize().length()>com.otectus.immersivebrewing.guide.PlayerGuide.MAX_KEY;
        favorite.active = e != null && !e.contextual() && !tooLong;
        favorite.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(tooLong
                ?"notebook.immersive_brewing.favorite.too_long":"notebook.immersive_brewing.tab.favorites")));
        favorite.setMessage(Component.literal(e != null && ClientGuide.isFavorite(e.key().serialize()) ? "★" : "☆"));
        if(prepare!=null) prepare.active=e!=null&&preview!=null&&preview.problem()==null;
        if(finish!=null) finish.active=e!=null&&preview!=null&&e.finishReady();
        if(previous!=null) previous.active=page>0;
        if(next!=null) next.active=(page+1)*com.otectus.immersivebrewing.recipe.CatalogSearch.PAGE_SIZE<plans.total();
        if (compact) {
            boolean listPage = !detailPage;
            previous.visible = next.visible = servingsButton.visible = carrierButton.visible = listPage;
            kitsButton.visible = prepare.visible = finish.visible = detailPage;
            search.visible = filterButton.visible = alternativesButton.visible = listPage;
            // The primary brew action is meaningful only after route review.
            brew.visible = favorite.visible = detailPage;
        }
        if(prepare!=null&&finish!=null&&(!compact||detailPage)) {
            boolean finishing=e!=null&&e.finishReady();
            prepare.visible=!finishing;finish.visible=finishing;
            Button operation=finishing?finish:prepare;
            operation.setX(compact?px+6:px+listW+8);
            operation.setWidth(compact?pw-12:pw-listW-16);
        }
        for(int i=0;i<rowButtons.size();i++) {
            Button b=rowButtons.get(i);int index=scroll+i;b.visible=!compact || !detailPage;b.visible &= index<filtered.size();
            if(b.visible) { var entry=filtered.get(index);b.setMessage(Component.literal(index==selected?"> ":"").append(entry.output().getHoverName())); }
        }
    }

    private List<Integer> availableCarrierSlots() {
        List<Integer> slots = new ArrayList<>();
        if (minecraft == null || minecraft.player == null) return slots;
        for (int i = 0; i < 36; i++) {
            if (minecraft.player.getInventory().getItem(i).getItem() instanceof com.otectus.immersivebrewing.item.BatchCarrierItem) {
                slots.add(i);
            }
        }
        if (minecraft.player.getOffhandItem().getItem() instanceof com.otectus.immersivebrewing.item.BatchCarrierItem) {
            slots.add(BatchStaging.OFFHAND_CARRIER);
        }
        if (com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat.findEquippedCarrier(minecraft.player) != null) {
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

    private static Component carrierButtonLabel(int slot) {
        if (slot == BatchStaging.OFFHAND_CARRIER) return Component.translatable("staging.immersive_brewing.carrier_offhand");
        if (slot == BatchStaging.CURIOS_CARRIER) return Component.translatable("staging.immersive_brewing.carrier_curios");
        if (slot < 0) return Component.translatable("staging.immersive_brewing.carrier");
        return Component.translatable("staging.immersive_brewing.carrier_selected", slot + 1);
    }

    private void start() {
        PlanListS2C.Entry e = current();
        if (e == null || !e.available()) return;
        boolean assist = ClientConfig.get(ClientConfig.REQUEST_ASSIST);
        float time = assist ? (float) (double) ClientConfig.get(ClientConfig.ASSIST_TIME) : 1F;
        float band = assist ? (float) (double) ClientConfig.get(ClientConfig.ASSIST_BAND) : 1F;
        ModNetwork.sendToServer(new StartBrewC2S(plans.pos(), e.key(), time, band));
    }

    private void toggleFavorite() {
        PlanListS2C.Entry e = current();
        if (e == null || e.contextual()) return;
        String key = e.key().serialize();
        if(key.length()>com.otectus.immersivebrewing.guide.PlayerGuide.MAX_KEY) return;
        NotebookPrefsC2S.Action action = ClientGuide.isFavorite(key) ? NotebookPrefsC2S.Action.REMOVE_FAVORITE : NotebookPrefsC2S.Action.ADD_FAVORITE;
        ModNetwork.sendToServer(new NotebookPrefsC2S(action, key, e.output(), 0));
    }

    @Override
    public void tick() {
        if(debounce>=0&&--debounce<0) query();
        if(com.otectus.immersivebrewing.client.ServerCatalog.ready()&&plans.generation()!=0
                &&plans.generation()!=com.otectus.immersivebrewing.client.ServerCatalog.generation()
                &&queriedGeneration!=com.otectus.immersivebrewing.client.ServerCatalog.generation()) { preview=null;routeChanged=true;query(); }
        updateButtons();
    }

    private void query() {
        String text=search==null?"":search.getValue(); request++;preview=null;
        queriedGeneration=com.otectus.immersivebrewing.client.ServerCatalog.generation();
        List<String> aliases=new ArrayList<>(); String lower=text.toLowerCase(Locale.ROOT).trim();
        if (!lower.isEmpty()) {
            net.minecraft.core.registries.BuiltInRegistries.POTION.holders().forEach(holder -> {
                ItemStack s = net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION, holder);
                if (s.getHoverName().getString().toLowerCase(Locale.ROOT).contains(lower)) aliases.add(String.valueOf(holder.key().location()));
            });
            for (var effect : net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT) {
                if (effect.getDisplayName().getString().toLowerCase(Locale.ROOT).contains(lower)) aliases.add(String.valueOf(net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(effect)));
            }
            for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
                if (new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT).contains(lower)) aliases.add(String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item)));
            }
        }
        ModNetwork.sendToServer(new NotebookPrefsC2S(NotebookPrefsC2S.Action.SET_SEARCH,text,ItemStack.EMPTY,0));
        ModNetwork.sendToServer(new CatalogQueryC2S(plans.pos(),request,text,aliases.stream().distinct().limit(256).toList(),flags,page,alternatives,quantity));
    }

    public void accept(PlanListS2C message) {
        if(!message.pos().equals(plans.pos())||message.request()>0&&message.request()<request) return;
        String selectedKey=current()==null?"":current().key().serialize();
        plans=message;page=message.page();preview=null;refilter();
        // A rack with a problem answers with no servings; the next search still asks for a number of them. The server's answer is
        // the number it really uses (clamped to its limit and the rack), and the button says so.
        if(message.servings()>0) {
            quantity=message.servings();
            if(servingsButton!=null) servingsButton.setMessage(Component.translatable("notebook.immersive_brewing.servings",quantity));
        }
        if (message.request() == PlanListS2C.SELECTED_ROUTE) {
            debounce = -1; flags = 0; search = null; rebuildWidgets(); return;
        }
        for(int i=0;i<filtered.size();i++) if(filtered.get(i).key().serialize().equals(selectedKey)){selected=i;break;}
        if(current()!=null) batch(BatchActionC2S.Action.PREVIEW);
    }

    public void preview(BatchPreviewS2C message) {
        if(current()!=null&&message.pos().equals(plans.pos())&&message.plan().equals(current().key().serialize())) preview=message;
    }

    private void batch(BatchActionC2S.Action action) {
        var entry=current();if(entry==null)return;
        ModNetwork.sendToServer(new BatchActionC2S(plans.pos(),action,entry.key().serialize(),quantity,kits,carrier,preview==null?0:preview.revision()));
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
        if (detail.click(mx, my, button)) return true;
        int ly = py + 60;
        if (!compact || !detailPage) {
            for (int i = 0; button == 0 && plans.problem() == null && i < rows; i++) {
                int index = scroll + i;
                if (index >= filtered.size()) break;
                if (Ui.inside(mx, my, px + 6, ly + i * ROW, listW - 12, ROW - 2)) {
                    select(index);
                    if (compact) { detailPage = true; rebuildWidgets(); }
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (detail.wheel(mx, my, scrollY)) return true;
        if ((compact && detailPage) || !Ui.inside(mx, my, px + 5, py + 60, listW - 10, rows * ROW)) {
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
        if (!search.isFocused() && detail.key(keyCode)) return true;
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN && !filtered.isEmpty()) {
            select(Math.min(filtered.size() - 1, selected + 1));
            if (selected >= scroll + rows) scroll = selected - rows + 1;
            return true;
        }
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_UP && !filtered.isEmpty()) {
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
        Component title = plans.input().isEmpty() || plans.servings() <= 0 ? Component.translatable("screen.immersive_brewing.plans")
                : Component.translatable("screen.immersive_brewing.plans_for", plans.servings(), plans.input().getHoverName());
        Ui.fit(g, title, px + 6, py + 6, pw - 36, p.text());
        if (plans.problem() != null) {
            detail.bounds(px + 6, py + 30, pw - 12, ph - 62);
            detail.begin(g);
            int bottom = detail.top() + Ui.wrapped(g, plans.problem(), px + 6, detail.top(), detail.width(), p.bad());
            detail.end(g, bottom);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
        // Compact layout is a real two-page list/route flow, not two squeezed columns.
        int ly = py + 60;
        if (!compact || !detailPage) {
        Ui.inset(g, px + 5, ly - 2, listW - 10, rows * ROW + 2);
        if (filtered.isEmpty()) Ui.wrapped(g, Component.translatable("screen.immersive_brewing.no_plans"), px + 10, ly + 4, listW - 20, p.insetMuted());
        if (filtered.size() > rows) {
            int barH = rows * ROW;
            int knob = Math.max(10, barH * rows / filtered.size());
            int ky = ly + (barH - knob) * scroll / Math.max(1, filtered.size() - rows);
            g.fill(px + listW - 6, ky, px + listW - 4, ky + knob, p.muted());
        }
        }
        if (!compact || detailPage) { detail.begin(g); int bottom = details(g, current()); detail.end(g, bottom); }
        int pageLabelY = compact ? py + ph - 78 : py + ph - 60;
        if(!compact||!detailPage) Ui.fit(g,plans.incomplete() ? Component.translatable("catalog.immersive_brewing.incomplete_short",plans.total())
                : Component.translatable("catalog.immersive_brewing.page",page+1,plans.total()),
                px+6,pageLabelY,listW-12,p.muted());
        super.render(g, mouseX, mouseY, partialTick);
        if((!compact||!detailPage)&&plans.incomplete()&&Ui.inside(mouseX,mouseY,px+6,pageLabelY,listW-12,10))
            g.renderTooltip(font,font.split(Component.translatable("catalog.immersive_brewing.incomplete",plans.total()),Math.min(240,width-24)),mouseX,mouseY);
        if (Ui.inside(mouseX, mouseY, px + 6, py + 6, pw - 12, 10) && font.width(title) > pw - 12) {
            g.renderTooltip(font, font.split(title, 240), mouseX, mouseY);
        }
        for (int i = 0; (!compact || !detailPage) && i < rows && scroll + i < filtered.size(); i++) {
            if (Ui.inside(mouseX, mouseY, px + 6, ly + i * ROW, listW - 12, ROW - 2)) {
                g.renderTooltip(font, filtered.get(scroll + i).output(), mouseX, mouseY);
                break;
            }
        }
    }

    private static Component via(PlanListS2C.Entry e) {
        for (PlanListS2C.Step s : e.steps()) {
            if (s.role() == KettleSetup.Role.EFFECT || s.role() == KettleSetup.Role.CORRUPTION) {
                return Component.translatable("screen.immersive_brewing.via", new ItemStack(s.reagent()).getHoverName());
            }
        }
        return Component.translatable("screen.immersive_brewing.via", new ItemStack(e.steps().get(0).reagent()).getHoverName());
    }

    private int details(GuiGraphics g, @Nullable PlanListS2C.Entry e) {
        if (e == null) return detail.top();
        Ui.Palette p = Ui.palette();
        int x = compact ? px + 6 : px + listW + 6;
        int w = detail.width();
        int y = detail.top();
        g.renderItem(e.output(), x, y);
        y += Math.max(20, Ui.wrapped(g, e.output().getHoverName(), x + 20, y + 4, w - 20, p.text()) + 6);
        Component tier = Component.translatable("tier.immersive_brewing." + e.tier());
        y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.tier_time", tier, e.seconds()), x, y, w, p.muted()) + 1;
        y+=4;
        for(int i=0;i<e.steps().size();i++) {
            PlanListS2C.Step step=e.steps().get(i);
            ItemStack reagent=new ItemStack(step.reagent());
            g.renderItem(reagent,x,y+2);
            int used=Ui.wrapped(g,Component.literal((i+1)+". ").append(reagent.getHoverName()),x+22,y,w-22,p.text());
            used+=Ui.wrapped(g,Component.translatable("phase.immersive_brewing."+step.phase().serialized()),x+22,y+used,w-22,p.muted());
            y+=Math.max(22,used)+4;
        }
        y += Ui.wrapped(g,Component.translatable("staging.immersive_brewing.bottles",quantity,plans.input().getHoverName()),x,y,w,p.text());
        y += 3;
        g.drawString(font, Component.translatable("screen.immersive_brewing.plan.costs"), x, y, p.accent(), false);
        y += 10;
        for (PlanListS2C.Cost c : e.costs()) {
            boolean enough = c.loaded() + c.kitGroups() >= c.needed();
            Component line = Component.translatable(c.kitGroups() > 0 ? "screen.immersive_brewing.plan.cost_kits" : "screen.immersive_brewing.plan.cost",
                    c.needed(), new ItemStack(c.item()).getHoverName(), c.loaded(), c.kitGroups());
            y += Ui.wrapped(g, Component.literal(enough ? "✔ " : "✖ ").append(line), x, y, w, enough ? p.text() : p.bad());
            if (c.preparable() && c.kitGroups() == 0) y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.preparable"), x + 8, y, w - 8, p.muted());
        }
        boolean fuelOk = e.fuelAvailable() >= e.fuelNeeded();
        y += Ui.wrapped(g, Component.literal(fuelOk ? "✔ " : "✖ ").append(Component.translatable("screen.immersive_brewing.plan.fuel",
                e.fuelNeeded(), e.fuelAvailable())), x, y, w, fuelOk ? p.text() : p.bad());
        List<ItemStack> returns = preview != null && preview.problem() == null ? preview.remainders() : e.remainders();
        for (ItemStack remainder : returns) {
            y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.returns", remainder.getCount(), remainder.getHoverName()), x, y, w, p.muted());
        }
        y += 2;
        y += Ui.wrapped(g, Component.translatable(e.qualityAffectsEffects() ? "screen.immersive_brewing.plan.quality_effects"
                : "screen.immersive_brewing.plan.quality_recorded"), x, y, w, p.muted());
        if(expanded) {
        y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.extraction",
                preview != null && preview.problem() == null ? preview.extraction() : e.expectedExtraction()), x, y, w, p.muted());
        if (ClientConfig.get(ClientConfig.REQUEST_ASSIST)) {
            var allow = com.otectus.immersivebrewing.config.ServerConfig.ALLOW_ASSISTED_CONTROLS;
            double time = com.otectus.immersivebrewing.config.ServerConfig.get(allow)
                    ? Math.min(ClientConfig.get(ClientConfig.ASSIST_TIME), com.otectus.immersivebrewing.config.ServerConfig.get(com.otectus.immersivebrewing.config.ServerConfig.MAX_ASSIST_TIME_MULTIPLIER)) : 1;
            double band = com.otectus.immersivebrewing.config.ServerConfig.get(allow)
                    ? Math.min(ClientConfig.get(ClientConfig.ASSIST_BAND), com.otectus.immersivebrewing.config.ServerConfig.get(com.otectus.immersivebrewing.config.ServerConfig.MAX_ASSIST_BAND_MULTIPLIER)) : 1;
            y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.assistance_policy", time, band), x, y, w, p.muted());
        }
        }
        if (e.contextual()) y += Ui.wrapped(g, Component.translatable("screen.immersive_brewing.plan.contextual"), x, y, w, p.warn());
        if (e.missing() != null) y += 2 + Ui.wrapped(g, e.missing(), x, y + 2, w, p.bad());
        if(routeChanged) y+=Ui.wrapped(g,Component.translatable("catalog.immersive_brewing.reloaded"),x,y,w,p.warn());
        if(expanded) {
        y+=Ui.wrapped(g,Component.translatable("staging.immersive_brewing.breakpoint"),x,y,w,p.muted());
        if(plans.omitted()>0) y+=Ui.wrapped(g,Component.translatable("catalog.immersive_brewing.omitted",plans.omitted()),x,y,w,p.warn());
        y+=Ui.wrapped(g,Component.translatable("catalog.immersive_brewing.contextual_unknown"),x,y,w,p.muted());
        }
        if(preview!=null) y+=Ui.wrapped(g,preview.problem()!=null?preview.problem():Component.translatable("staging.immersive_brewing.preview",preview.extraction(),preview.paddleUses()<0?"—":preview.paddleUses()),x,y,w,preview.problem()!=null?p.bad():p.good());
        if(e.finishingSeconds()>0) y+=Ui.wrapped(g,Component.translatable("finishing.immersive_brewing.explain",e.finishingSeconds()),x,y,w,p.muted());
        return y + 4;
    }
}
