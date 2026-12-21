package com.otectus.immersivebrewing.smoketest;

import com.otectus.immersivebrewing.client.screen.KettlePlanScreen;
import com.otectus.immersivebrewing.client.screen.Ui;
import com.otectus.immersivebrewing.network.packet.PlanListS2C;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import com.otectus.immersivebrewing.block.StationBlock;
import com.otectus.immersivebrewing.blockentity.StationBlockEntity;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

/** Client-only acceptance checks for overflow, real mouse controls and resize persistence. Never shipped. */
final class VisualChecks {
    /** Gallery invariant: each directional model is a real station with a synced presentation, not a screenshot prop. */
    static boolean fourFacings(Minecraft mc, net.minecraft.core.BlockPos[] positions) {
        java.util.EnumSet<Direction> found = java.util.EnumSet.noneOf(Direction.class);
        for (var pos : positions) {
            if (!(mc.level.getBlockEntity(pos) instanceof StationBlockEntity station)) return false;
            found.add(station.getBlockState().getValue(StationBlock.FACING));
            if (station.visual() == null) return false;
        }
        return found.containsAll(java.util.EnumSet.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST));
    }
    /** Measure complete status strings with the loaded Minecraft font, including the longest phase and numeric mode. */
    static void statusText(Screen screen, Map<String, Object> checks, String name) {
        int available = (Integer) field(screen, "pw") - 40;
        int widest = 0;
        for (String key : List.of("count_in", "resuming")) {
            widest = Math.max(widest, Ui.font().width(Component.translatable("screen.immersive_brewing." + key, 2)));
        }
        if (screen instanceof com.otectus.immersivebrewing.client.screen.KettleBrewScreen) {
            for (String phase : List.of("bloom", "infuse", "settle")) for (String trend : List.of("rising", "falling", "steady")) {
                Component text = Component.translatable("screen.immersive_brewing.kettle.phase_time",
                        Component.translatable("phase.immersive_brewing." + phase), 999).append(" · C 100 · ")
                        .append(Component.translatable("screen.immersive_brewing.heat_trend." + trend));
                widest = Math.max(widest, Ui.font().width(text));
            }
        }
        checks.put("status_text_width_" + name, widest + "/" + available);
        checks.put("status_text_unabridged_" + name, widest <= available);
    }

    /** Deterministic thermal states in a paused, local practice session; screenshots still use the real renderer. */
    static void heatTrend(com.otectus.immersivebrewing.client.ClientSession session, String trend) {
        if (!session.practice || !session.paused()) throw new IllegalStateException("Expected paused local practice");
        var sim = ((com.otectus.immersivebrewing.session.SimHandles.Brewing) session.sim()).sim();
        try {
            Field heat = sim.getClass().getDeclaredField("heat"), burner = sim.getClass().getDeclaredField("burner");
            heat.setAccessible(true);
            burner.setAccessible(true);
            heat.setDouble(sim, .5);
            burner.setDouble(sim, switch (trend) { case "rising" -> .7; case "falling" -> .3; default -> .5; });
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void widgets(Screen screen, Map<String, Object> checks, String name) {
        if (screen == null || !screen.getClass().getPackageName().endsWith("client.screen")) return;
        List<AbstractWidget> widgets = screen.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).filter(w -> w.visible).toList();
        if (screen instanceof com.otectus.immersivebrewing.client.screen.NotebookScreen) {
            for (AbstractWidget widget : widgets) if (widget instanceof EditBox) {
                checks.put("notebook_search_clear_" + name, widget.getY() + widget.getHeight() < (Integer) field(screen, "clipTop"));
            }
        }
        boolean contained = widgets.stream().allMatch(w -> w.getX() >= 0 && w.getY() >= 0
                && w.getX() + w.getWidth() <= screen.width && w.getY() + w.getHeight() <= screen.height);
        boolean separate = true;
        for (int i = 0; i < widgets.size(); i++) for (int j = i + 1; j < widgets.size(); j++) {
            AbstractWidget a = widgets.get(i), b = widgets.get(j);
            if (a.getX() < b.getX() + b.getWidth() && b.getX() < a.getX() + a.getWidth()
                    && a.getY() < b.getY() + b.getHeight() && b.getY() < a.getY() + a.getHeight()) separate = false;
        }
        checks.put("widgets_contained_" + name, contained);
        checks.put("widgets_separate_" + name, separate);
        if(screen instanceof KettlePlanScreen&&(!(Boolean)field(screen,"compact")||(Boolean)field(screen,"detailPage"))) {
            Ui.ScrollArea area=(Ui.ScrollArea)field(screen,"detail");
            int ax=(Integer)field(area,"x"),ay=(Integer)field(area,"y"),aw=(Integer)field(area,"w"),ah=(Integer)field(area,"h");
            checks.put("route_clear_of_controls_"+name,widgets.stream().noneMatch(widget->overlap(ax,ay,aw,ah,
                    widget.getX(),widget.getY(),widget.getWidth(),widget.getHeight())));
        }
        if(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> container) {
            int left=(Integer)inherited(screen,"leftPos"),top=(Integer)inherited(screen,"topPos");
            int width=(Integer)inherited(screen,"imageWidth"),height=(Integer)inherited(screen,"imageHeight");
            boolean panel=widgets.stream().allMatch(widget->widget.getX()>=left&&widget.getY()>=top
                    &&widget.getX()+widget.getWidth()<=left+width&&widget.getY()+widget.getHeight()<=top+height);
            boolean clear=true;
            boolean slotsMasked = screen instanceof com.otectus.immersivebrewing.client.screen.AlembicScreen
                    && Boolean.TRUE.equals(field(screen, "comparePage"));
            int titleX=(Integer)inherited(screen,"titleLabelX"),titleY=(Integer)inherited(screen,"titleLabelY");
            int inventoryX=(Integer)inherited(screen,"inventoryLabelX"),inventoryY=(Integer)inherited(screen,"inventoryLabelY");
            if (!slotsMasked) {
                for(var slot:container.getMenu().slots) {
                    for(var widget:widgets) if(overlap(left+slot.x,top+slot.y,16,16,widget.getX(),widget.getY(),widget.getWidth(),widget.getHeight())) clear=false;
                    if(overlap(slot.x,slot.y,16,16,titleX,titleY,Math.min(Ui.font().width(screen.getTitle()),width-16),9)) clear=false;
                    if(overlap(slot.x,slot.y,16,16,inventoryX,inventoryY,Ui.font().width(Component.translatable("container.inventory")),9)) clear=false;
                }
            }
            checks.put("widgets_inside_inventory_"+name,panel);
            checks.put("inventory_slots_clear_"+name,clear);
            if(container.getMenu() instanceof com.otectus.immersivebrewing.menu.KettleMenu) {
                checks.put("sixth_reagent_hint_"+name,"reagent".equals(com.otectus.immersivebrewing.menu.KettleMenu.slotRole(11)));
                checks.put("fuel_and_tool_hints_"+name,"fuel".equals(com.otectus.immersivebrewing.menu.KettleMenu.slotRole(12))
                        &&"paddle".equals(com.otectus.immersivebrewing.menu.KettleMenu.slotRole(13)));
            }
        }
    }

    private static boolean overlap(int x,int y,int w,int h,int ox,int oy,int ow,int oh) {
        return x<ox+ow&&ox<x+w&&y<oy+oh&&oy<y+h;
    }

    /** AbstractContainerScreen's protected layout fields, by SRG name so the agent also runs in a production client. */
    private static final java.util.Map<String, String> SRG = java.util.Map.of("imageWidth", "f_97726_", "imageHeight", "f_97727_",
            "titleLabelX", "f_97728_", "titleLabelY", "f_97729_", "inventoryLabelX", "f_97730_", "inventoryLabelY", "f_97731_",
            "leftPos", "f_97735_", "topPos", "f_97736_");

    private static Object inherited(Object owner,String name) {
        String srg = SRG.get(name);
        if (srg == null) throw new IllegalStateException("No SRG name recorded for "+name);
        try {
            Field field = net.minecraftforge.fml.util.ObfuscationReflectionHelper.findField(
                    net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class, srg);
            return field.get(owner);
        } catch(ReflectiveOperationException | RuntimeException error) { throw new IllegalStateException("Missing field "+name, error); }
    }

    static boolean click(Screen screen, String key, Object... args) {
        String label = Component.translatable(key, args).getString();
        for (var child : screen.children()) if (child instanceof Button b && b.visible && b.active && b.getMessage().getString().equals(label)) {
            return screen.mouseClicked(b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0, 0);
        }
        return false;
    }

    static boolean notebookTab(Screen screen, String tab) {
        boolean compact = (Boolean) field(screen, "compact");
        for (int i = 0; i < 16 && !field(screen, "page").toString().equalsIgnoreCase(tab); i++) {
            // Compact layout (GUI narrower than 480 or lower than 300): one button names the current chapter and turns to
            // the next. A chapter's own widgets can share a label with another chapter (Favourites' Practice action), so
            // only that button is used there.
            String key = "notebook.immersive_brewing.tab." + (compact ? field(screen, "page").toString().toLowerCase(java.util.Locale.ROOT) : tab);
            if (!click(screen, key)) break;
        }
        return field(screen, "page").toString().equalsIgnoreCase(tab);
    }

    /** Selects the listed plan with the most steps and returns its step count. */
    @SuppressWarnings("unchecked")
    static int longestPlan(KettlePlanScreen screen) {
        try {
            List<PlanListS2C.Entry> entries = (List<PlanListS2C.Entry>) field(screen, "filtered");
            int best = 0;
            for (int i = 1; i < entries.size(); i++) if (entries.get(i).steps().size() > entries.get(best).steps().size()) best = i;
            var select = KettlePlanScreen.class.getDeclaredMethod("select", int.class);
            select.setAccessible(true);
            select.invoke(screen, best);
            return entries.isEmpty() ? 0 : entries.get(best).steps().size();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    static void selectedLongestPlan(KettlePlanScreen screen,Map<String,Object> checks,String name) {
        List<PlanListS2C.Entry> entries=(List<PlanListS2C.Entry>)field(screen,"filtered");
        int selected=(Integer)field(screen,"selected");
        int longest=entries.stream().mapToInt(entry->entry.steps().size()).max().orElse(0);
        checks.put("long_route_still_selected_"+name,selected>=0&&entries.get(selected).steps().size()==longest);
    }

    static void scrollEnd(Screen screen, String field, Map<String, Object> checks, String name, boolean mustOverflow) {
        Ui.ScrollArea area = (Ui.ScrollArea) field(screen, field);
        screen.setFocused(null);
        boolean handled = screen.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
        checks.put("scroll_reaches_end_" + name, handled && area.offset() == area.max() && (!mustOverflow || area.max() > 0));
    }

    static void resizeEdits(Screen screen, Map<String, Object> checks, String name) {
        List<EditBox> boxes = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
        if (boxes.size() != 2) throw new IllegalStateException("expected label and note");
        boxes.get(0).setValue("A brewer's long label");
        boxes.get(1).setValue("Notes survive resizing the window.");
        screen.resize(Minecraft.getInstance(), screen.width, screen.height);
        List<EditBox> resized = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
        checks.put("edits_survive_resize_" + name, resized.size() == 2 && resized.get(0).getValue().equals(boxes.get(0).getValue())
                && resized.get(1).getValue().equals(boxes.get(1).getValue()));
    }

    /** Verifies 1.5.0 narrow AlembicScreen (<312 px) toggle opens comparison page and masks slot interactions cleanly. */
    static void alembicNarrowCheck(Minecraft mc, com.otectus.immersivebrewing.client.screen.AlembicScreen screen, Map<String, Object> checks) {
        int prevW = screen.width, prevH = screen.height;
        screen.resize(mc, 300, 220);
        widgets(screen, checks, "alembic_narrow_base");
        boolean togglePresent = click(screen, "screen.immersive_brewing.alembic.preview");
        boolean open = (Boolean) field(screen, "comparePage");
        widgets(screen, checks, "alembic_narrow_open");
        boolean closedBack = click(screen, "gui.back");
        boolean closed = !(Boolean) field(screen, "comparePage");
        screen.resize(mc, prevW, prevH);
        checks.put("alembic_narrow_toggle_works", togglePresent && open && closedBack && closed);
    }

    /** Verifies 1.5.0 PlanLayout breakpoint (479x299 compact vs 480x300 wide) and resize persistence without overlap. */
    static void planBoundaryResize(Minecraft mc, KettlePlanScreen screen, Map<String, Object> checks) {
        int prevW = screen.width, prevH = screen.height;
        screen.resize(mc, 479, 299);
        boolean compact479 = (Boolean) field(screen, "compact");
        widgets(screen, checks, "plans_479x299");
        screen.resize(mc, 480, 300);
        boolean wide480 = !(Boolean) field(screen, "compact");
        widgets(screen, checks, "plans_480x300");
        screen.resize(mc, 179, 120);
        widgets(screen, checks, "plans_179x120_resize");
        screen.resize(mc, prevW, prevH);
        checks.put("plan_breakpoint_479_480", compact479 && wide480);
    }

    /** Verifies 1.5.0 BatchCarrierScreen moves advance state into label and caps inventory title before x=184. */
    static void carrierControls(com.otectus.immersivebrewing.client.screen.BatchCarrierScreen screen, Map<String, Object> checks, String name) {
        String on = Component.translatable("screen.immersive_brewing.carrier.advance_on").getString();
        String off = Component.translatable("screen.immersive_brewing.carrier.advance_off").getString();
        boolean hasAdvanceLabel = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .anyMatch(b -> b.visible && (b.getMessage().getString().equals(on) || b.getMessage().getString().equals(off)));
        int invX = (Integer) inherited(screen, "inventoryLabelX");
        checks.put("carrier_advance_label_" + name, hasAdvanceLabel);
        checks.put("carrier_inv_title_bounds_" + name, invX < 184);
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private VisualChecks() {}
}
