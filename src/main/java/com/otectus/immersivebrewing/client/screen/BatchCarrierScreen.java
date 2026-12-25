package com.otectus.immersivebrewing.client.screen;

import com.otectus.immersivebrewing.client.StationNotices;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.menu.BatchCarrierMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.CarrierSettingsC2S;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The open Batch Carrier (§6.2): six potion slots, ghost comparison emitted in tooltip and narration with expected/actual
 * counts, advance state in the button label, swatch-independent emblem contrast, and bounded inventory title.
 */
public class BatchCarrierScreen extends AbstractContainerScreen<BatchCarrierMenu> {
    private EditBox loadoutName;
    private Button advanceButton;
    private final List<Button> selections = new ArrayList<>();
    private final @Nullable Component[] slotMismatches = new Component[CarrierContents.SLOTS];
    private boolean notifiedInvalid;

    public BatchCarrierScreen(BatchCarrierMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = BatchCarrierMenu.WIDTH;
        this.imageHeight = BatchCarrierMenu.HEIGHT;
        this.inventoryLabelY = 140;
        this.inventoryLabelX = 43;
    }

    @Override
    protected void init() {
        super.init();
        selections.clear();
        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            final int index = i;
            selections.add(addRenderableWidget(Button.builder(Component.literal(Integer.toString(i + 1)), b ->
                    send(CarrierSettingsC2S.Action.SELECT, index, ""))
                    .createNarration(ignored -> slotNarration(index).copy())
                    .bounds(leftPos + 69 + i * 18, topPos + 46, 17, 12).build()));
        }
        String draft = loadoutName == null ? null : loadoutName.getValue();
        loadoutName = new EditBox(font, leftPos + 8, topPos + 78, 154, 18, Component.translatable("screen.immersive_brewing.carrier.loadout"));
        loadoutName.setMaxLength(CarrierContents.MAX_LOADOUT_NAME);
        String name = CarrierContents.meta(menu.carrier()).loadoutName();
        loadoutName.setValue(draft != null ? draft : name == null ? "" : name);
        addRenderableWidget(loadoutName);
        addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.save_short"), b ->
                send(CarrierSettingsC2S.Action.SAVE_LOADOUT, 0, loadoutName.getValue()))
                .tooltip(Tooltip.create(Component.translatable("screen.immersive_brewing.carrier.save")))
                .bounds(leftPos + 168, topPos + 78, 72, 18).build());
        advanceButton = addRenderableWidget(Button.builder(advanceLabel(), b ->
                send(CarrierSettingsC2S.Action.SET_ADVANCE, menu.advanceOnEmpty() ? 0 : 1, ""))
                .bounds(leftPos + 8, topPos + 104, 112, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.carrier.color"), b ->
                send(CarrierSettingsC2S.Action.SET_COLOR, nextColor(menu.labelColor()), ""))
                .bounds(leftPos + 128, topPos + 104, 52, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.carrier.emblem"), b ->
                send(CarrierSettingsC2S.Action.SET_EMBLEM, (menu.emblem() + 1) % CarrierContents.EMBLEM_COUNT, ""))
                .bounds(leftPos + 184, topPos + 104, 56, 20).build());
        refreshComparisonAndControls();
    }

    private Component advanceLabel() {
        return Component.translatable(menu.advanceOnEmpty()
                ? "screen.immersive_brewing.carrier.advance_on"
                : "screen.immersive_brewing.carrier.advance_off");
    }

    private void send(CarrierSettingsC2S.Action action, int value, String text) {
        ModNetwork.sendToServer(new CarrierSettingsC2S(menu.containerId, action, value, text));
    }

    public static final int[] PRESET_COLORS = {0x8B5A2B, 0xA33B32, 0xC07A24, 0xD2B84B, 0x3B7A57, 0x315A91, 0x684A91, 0xE0E0E0};

    public static int nextColor(int current) {
        int masked = current & 0xFFFFFF;
        for (int i = 0; i < PRESET_COLORS.length; i++) if (PRESET_COLORS[i] == masked) return PRESET_COLORS[(i + 1) % PRESET_COLORS.length];
        return PRESET_COLORS[0];
    }

    /** High-contrast ink chosen from luminance so emblem legibility never depends on the 24-bit swatch color (§6.2). */
    public static int contrastInk(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int luminance = (r * 299 + g * 587 + b * 114) / 1000;
        return luminance >= 140 ? 0xFF1A1612 : 0xFFF8F4EC;
    }

    @Nullable
    private static Component compareTemplate(ItemStack ghost, ItemStack actual) {
        if (ghost.isEmpty()) return null;
        if (actual.isEmpty()) {
            return Component.translatable("screen.immersive_brewing.carrier.missing")
                    .append(Component.literal(" (" + actual.getCount() + "/" + ghost.getCount() + " "))
                    .append(ghost.getHoverName()).append(Component.literal(")"));
        }
        if (!ItemStack.isSameItemSameComponents(ghost, actual)) {
            return Component.translatable("screen.immersive_brewing.carrier.different")
                    .append(Component.literal(" (" + actual.getCount() + "/" + ghost.getCount() + " "))
                    .append(ghost.getHoverName()).append(Component.literal(")"));
        }
        if (actual.getCount() < ghost.getCount()) {
            return Component.translatable("screen.immersive_brewing.carrier.count_short")
                    .append(Component.literal(" (" + actual.getCount() + "/" + ghost.getCount() + ")"));
        }
        return null;
    }

    private Component slotNarration(int index) {
        ItemStack stack = menu.slots.get(index).getItem();
        Component base = Component.translatable("screen.immersive_brewing.carrier.slot", index + 1,
                stack.isEmpty() ? Component.translatable("screen.immersive_brewing.carrier.empty") : stack.getHoverName());
        Component mismatch = slotMismatches[index];
        return mismatch == null ? base : base.copy().append(" — ").append(mismatch);
    }

    private void refreshComparisonAndControls() {
        CarrierContents.Meta meta = CarrierContents.meta(menu.carrier());
        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            ItemStack ghost = meta.templates().get(i);
            ItemStack actual = menu.slots.get(i).getItem();
            slotMismatches[i] = compareTemplate(ghost, actual);
            if (i < selections.size()) {
                Button sel = selections.get(i);
                sel.setTooltip(Tooltip.create(slotNarration(i)));
                sel.setMessage(Component.literal((menu.selected() == i ? ">" : "") + (i + 1)));
            }
        }
        if (advanceButton != null) {
            Component label = advanceLabel();
            advanceButton.setMessage(label);
            advanceButton.setTooltip(Tooltip.create(label));
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (minecraft != null && minecraft.player != null && !menu.stillValid(minecraft.player)) {
            if (!notifiedInvalid) {
                notifiedInvalid = true;
                StationNotices.show(Component.translatable("screen.immersive_brewing.carrier.source_changed"), true);
            }
            onClose();
            return;
        }
        refreshComparisonAndControls();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (font.width(title) > imageWidth - 16 && Ui.inside(mouseX, mouseY, leftPos + 8, topPos + 6, imageWidth - 16, 10)) {
            g.renderTooltip(font, font.split(title, 240), mouseX, mouseY);
        }
        // When hovering an empty carrier slot that has a loadout ghost mismatch, surface the exact mismatch tooltip.
        if (hoveredSlot != null && hoveredSlot.index >= 0 && hoveredSlot.index < CarrierContents.SLOTS
                && hoveredSlot.getItem().isEmpty() && slotMismatches[hoveredSlot.index] != null) {
            g.renderTooltip(font, font.split(slotNarration(hoveredSlot.index), 220), mouseX, mouseY);
        }
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        if (hoveredSlot != null && hoveredSlot.index >= 0 && hoveredSlot.index < CarrierContents.SLOTS
                && slotMismatches[hoveredSlot.index] != null) {
            lines.add(slotMismatches[hoveredSlot.index].copy().withStyle(ChatFormatting.RED));
        }
        return lines;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        Ui.panel(g, leftPos, topPos, imageWidth, imageHeight);
        for (Slot slot : menu.slots) Ui.slot(g, leftPos + slot.x - 1, topPos + slot.y - 1);
        CarrierContents.Meta meta = CarrierContents.meta(menu.carrier());
        for (int i = 0; i < CarrierContents.SLOTS; i++) {
            Slot slot = menu.slots.get(i);
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            ItemStack ghost = meta.templates().get(i);
            if (slot.getItem().isEmpty() && !ghost.isEmpty()) {
                g.renderItem(ghost, x, y);
                g.fill(x, y, x + 16, y + 16, 0x88707070);
            }
            if (slotMismatches[i] != null) {
                g.drawString(font, "!", x + 11, y - 3, Ui.palette().bad(), true);
            }
            if (menu.selected() == i) {
                g.fill(x - 2, y - 2, x + 18, y, 0xFFFFFFFF);
                g.fill(x - 2, y, x, y + 18, 0xFFFFFFFF);
                g.fill(x, y + 16, x + 18, y + 18, 0xFFFFFFFF);
                g.fill(x + 16, y, x + 18, y + 16, 0xFFFFFFFF);
            }
        }
        // Saved carrier tag preview: solid swatch with luminance-chosen ink so contrast never fails (§6.2).
        int rgb = menu.labelColor() & 0xFFFFFF;
        int tag = 0xFF000000 | rgb;
        int border = contrastInk(rgb);
        g.fill(leftPos + 184, topPos + 130, leftPos + 240, topPos + 142, border);
        g.fill(leftPos + 185, topPos + 131, leftPos + 239, topPos + 141, tag);
        String emblem = Integer.toString(menu.emblem() + 1);
        Ui.centered(g, Component.literal(emblem), leftPos + 212, topPos + 132, border);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        Ui.fit(g, title, titleLabelX, titleLabelY, imageWidth - 16, Ui.palette().text());
        Ui.fit(g, Component.translatable("screen.immersive_brewing.carrier.loadout"), 8, 66, imageWidth - 16, Ui.palette().muted());
        // Cap inventory title before x=184 where the swatch preview sits (§6.2).
        Ui.fit(g, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Math.max(40, 184 - inventoryLabelX - 4), Ui.palette().text());
    }
}
