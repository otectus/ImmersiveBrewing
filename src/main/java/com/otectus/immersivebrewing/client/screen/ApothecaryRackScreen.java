package com.otectus.immersivebrewing.client.screen;

import com.otectus.immersivebrewing.blockentity.ApothecaryRackBlockEntity;
import com.otectus.immersivebrewing.blockentity.BatchStaging;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat;
import com.otectus.immersivebrewing.item.BatchCarrierItem;
import com.otectus.immersivebrewing.item.CarrierContents;
import com.otectus.immersivebrewing.menu.ApothecaryRackMenu;
import com.otectus.immersivebrewing.network.ModNetwork;
import com.otectus.immersivebrewing.network.packet.RackLabelC2S;
import com.otectus.immersivebrewing.network.packet.RackPreviewS2C;
import com.otectus.immersivebrewing.network.packet.RackTransferC2S;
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
 * Six real slots, exact reservation ghosts, short labels and explicit server-previewed carrier Pack/Restock
 * (Protocol 10 §3.6, §6.2).
 */
public class ApothecaryRackScreen extends AbstractContainerScreen<ApothecaryRackMenu> {
    private EditBox shelfLabel;
    private int selectedShelf;
    private final String[] shelfDrafts = new String[ApothecaryRackBlockEntity.SLOTS];
    private final String[] serverLabelsSeen = new String[ApothecaryRackBlockEntity.SLOTS];
    private boolean remoteConflict;

    private Button targetButton;
    private Button filterButton;
    private Button packButton;
    private Button restockButton;

    private int selectedCarrier = BatchStaging.NO_CARRIER;
    private RackTransferC2S.Direction activeDirection = RackTransferC2S.Direction.PACK;
    private int lastRequestId;
    @Nullable
    private RackPreviewS2C preview;
    private long lastSlotFingerprint = Long.MIN_VALUE;

    public ApothecaryRackScreen(ApothecaryRackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = ApothecaryRackMenu.WIDTH;
        imageHeight = ApothecaryRackMenu.HEIGHT;
        inventoryLabelX = 43;
        inventoryLabelY = 138;
    }

    @Override
    protected void init() {
        super.init();
        for (int i = 0; i < ApothecaryRackBlockEntity.SLOTS; i++) {
            final int index = i;
            addRenderableWidget(Button.builder(Component.literal(Integer.toString(i + 1)), b -> {
                saveCurrentDraft();
                selectedShelf = index;
                refreshLabel();
                if (minecraft != null) {
                    minecraft.getNarrator().sayNow(Component.translatable("screen.immersive_brewing.rack.slot", index + 1,
                            menu.slots.get(index).getItem().getHoverName(), menu.rack() == null ? "" : menu.rack().label(index)));
                }
            }).createNarration(ignored -> Component.translatable("screen.immersive_brewing.rack.slot", index + 1,
                    menu.slots.get(index).getItem().getHoverName(), menu.rack() == null ? "" : menu.rack().label(index)))
                    .tooltip(Tooltip.create(Component.translatable("screen.immersive_brewing.rack.select", i + 1)))
                    .bounds(leftPos + menu.slots.get(i).x - 1, topPos + 56, 17, 12).build());
        }

        // Target carrier selector at (120, 17, 120, 16) above the slots at y=36 (§3.6).
        List<Integer> carriers = availableCarriers();
        if (!carriers.contains(selectedCarrier)) {
            selectedCarrier = carriers.isEmpty() ? BatchStaging.NO_CARRIER : carriers.get(0);
            activeDirection = hasRackStock() ? RackTransferC2S.Direction.PACK : RackTransferC2S.Direction.RESTOCK;
            preview = null;
        }
        targetButton = addRenderableWidget(Button.builder(targetLabel(), b -> {
            List<Integer> avail = availableCarriers();
            if (avail.isEmpty()) {
                selectedCarrier = BatchStaging.NO_CARRIER;
                preview = null;
            } else {
                int idx = avail.indexOf(selectedCarrier);
                selectedCarrier = avail.get((idx + 1) % avail.size());
                activeDirection = hasRackStock() ? RackTransferC2S.Direction.PACK : RackTransferC2S.Direction.RESTOCK;
                requestPreview(activeDirection);
            }
            updateTransferWidgets();
        }).bounds(leftPos + 120, topPos + 17, 120, 16).build());

        shelfLabel = new EditBox(font, leftPos + 8, topPos + 86, 168, 18, Component.translatable("screen.immersive_brewing.rack.label"));
        shelfLabel.setMaxLength(ApothecaryRackBlockEntity.MAX_LABEL);
        shelfLabel.setResponder(v -> {
            shelfDrafts[selectedShelf] = v;
            remoteConflict = false;
        });
        refreshLabel();
        addRenderableWidget(shelfLabel);

        addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.rack.save_label"), b -> {
            String value = shelfLabel.getValue();
            shelfDrafts[selectedShelf] = value;
            serverLabelsSeen[selectedShelf] = value.isBlank() ? "" : value.strip();
            remoteConflict = false;
            ModNetwork.sendToServer(new RackLabelC2S(menu.pos(), menu.containerId, selectedShelf, value));
        }).bounds(leftPos + 182, topPos + 86, 58, 18).build());

        // Nonoverlapping 74x20 buttons at x=8, 87, 166 on y=112 (§3.6).
        filterButton = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.rack.filter"), b -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, selectedShelf);
                invalidatePreview();
            }
        }).tooltip(Tooltip.create(Component.translatable("screen.immersive_brewing.rack.filter_tip")))
                .bounds(leftPos + 8, topPos + 112, 74, 20).build());

        packButton = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.rack.pack"),
                b -> onDirectionClick(RackTransferC2S.Direction.PACK))
                .bounds(leftPos + 87, topPos + 112, 74, 20).build());

        restockButton = addRenderableWidget(Button.builder(Component.translatable("screen.immersive_brewing.rack.restock"),
                b -> onDirectionClick(RackTransferC2S.Direction.RESTOCK))
                .bounds(leftPos + 166, topPos + 112, 74, 20).build());

        lastSlotFingerprint = slotFingerprint();
        if (selectedCarrier != BatchStaging.NO_CARRIER && preview == null) {
            requestPreview(activeDirection);
        }
        updateTransferWidgets();
    }

    private void saveCurrentDraft() {
        if (shelfLabel != null) shelfDrafts[selectedShelf] = shelfLabel.getValue();
    }

    private void refreshLabel() {
        ApothecaryRackBlockEntity rack = menu.rack();
        String server = rack == null ? "" : rack.label(selectedShelf);
        serverLabelsSeen[selectedShelf] = server;
        remoteConflict = false;
        String value = shelfDrafts[selectedShelf] != null ? shelfDrafts[selectedShelf] : server;
        if (shelfLabel != null) shelfLabel.setValue(value);
    }

    private void onDirectionClick(RackTransferC2S.Direction dir) {
        if (selectedCarrier == BatchStaging.NO_CARRIER) return;
        if (previewMatches(dir) && preview.movable() > 0) {
            ModNetwork.sendToServer(new RackTransferC2S(menu.pos(), menu.containerId, preview.request(), dir, selectedCarrier, true));
            preview = null;
            updateTransferWidgets();
        } else {
            activeDirection = dir;
            requestPreview(dir);
            updateTransferWidgets();
        }
    }

    private void requestPreview(RackTransferC2S.Direction dir) {
        if (selectedCarrier == BatchStaging.NO_CARRIER) return;
        preview = null;
        lastRequestId = ClientPacketHandler.nextClientRequestId();
        ModNetwork.sendToServer(new RackTransferC2S(menu.pos(), menu.containerId, lastRequestId, dir, selectedCarrier, false));
    }

    private void invalidatePreview() {
        preview = null;
        if (selectedCarrier != BatchStaging.NO_CARRIER) {
            requestPreview(activeDirection);
        }
        updateTransferWidgets();
    }

    public void acceptPreview(RackPreviewS2C msg) {
        if (!msg.pos().equals(menu.pos()) || msg.menuId() != menu.containerId) return;
        if (msg.carrierSlot() != selectedCarrier || msg.request() < lastRequestId) return;
        activeDirection = msg.direction();
        preview = msg;
        updateTransferWidgets();
    }

    private boolean previewMatches(RackTransferC2S.Direction dir) {
        return preview != null && preview.direction() == dir && preview.carrierSlot() == selectedCarrier
                && preview.request() == lastRequestId;
    }

    private boolean hasRackStock() {
        for (int i = 0; i < ApothecaryRackBlockEntity.SLOTS; i++) {
            if (!menu.slots.get(i).getItem().isEmpty()) return true;
        }
        return false;
    }

    private List<Integer> availableCarriers() {
        List<Integer> out = new ArrayList<>();
        if (minecraft == null || minecraft.player == null) return out;
        for (int i = 0; i < 36; i++) {
            if (minecraft.player.getInventory().getItem(i).getItem() instanceof BatchCarrierItem) out.add(i);
        }
        if (minecraft.player.getOffhandItem().getItem() instanceof BatchCarrierItem) {
            out.add(BatchStaging.OFFHAND_CARRIER);
        }
        if ((!com.otectus.immersivebrewing.config.EffectivePolicy.clientReady()
                || com.otectus.immersivebrewing.config.EffectivePolicy.client().curiosAvailable())
                && CuriosCarrierCompat.findEquippedCarrier(minecraft.player) != null) {
            out.add(BatchStaging.CURIOS_CARRIER);
        }
        return out;
    }

    private ItemStack carrierStack(int slot) {
        if (minecraft == null || minecraft.player == null) return ItemStack.EMPTY;
        if (slot >= 0 && slot < 36) return minecraft.player.getInventory().getItem(slot);
        if (slot == BatchStaging.OFFHAND_CARRIER) return minecraft.player.getOffhandItem();
        if (slot == BatchStaging.CURIOS_CARRIER) {
            var curio = CuriosCarrierCompat.findEquippedCarrier(minecraft.player);
            return curio == null ? ItemStack.EMPTY : curio.stack();
        }
        return ItemStack.EMPTY;
    }

    private Component targetLabel() {
        if (selectedCarrier == BatchStaging.NO_CARRIER) {
            return Component.translatable("screen.immersive_brewing.rack.target_none");
        }
        ItemStack stack = carrierStack(selectedCarrier);
        String loadout = stack.isEmpty() ? null : CarrierContents.meta(stack).loadoutName();
        Component slotName = selectedCarrier == BatchStaging.OFFHAND_CARRIER
                ? Component.translatable("staging.immersive_brewing.carrier_offhand")
                : selectedCarrier == BatchStaging.CURIOS_CARRIER
                ? Component.translatable("staging.immersive_brewing.carrier_curios")
                : Component.translatable("staging.immersive_brewing.carrier_selected", selectedCarrier + 1);
        if (loadout != null && !loadout.isEmpty()) {
            return Component.translatable("screen.immersive_brewing.rack.destination", slotName, loadout);
        }
        return slotName;
    }

    private Component transferTooltip(RackTransferC2S.Direction dir) {
        if (selectedCarrier == BatchStaging.NO_CARRIER) {
            return Component.translatable("staging.immersive_brewing.carrier_missing");
        }
        if (previewMatches(dir)) {
            if (preview.movable() > 0) {
                return Component.translatable(dir == RackTransferC2S.Direction.PACK
                                ? "screen.immersive_brewing.rack.preview.pack_ready"
                                : "screen.immersive_brewing.rack.preview.restock_ready",
                        preview.movable(), preview.remaining());
            }
            if (!preview.reasonKey().isEmpty()) {
                return Component.translatable(preview.reasonKey());
            }
        }
        return Component.translatable(dir == RackTransferC2S.Direction.PACK
                ? "screen.immersive_brewing.rack.pack_tip"
                : "screen.immersive_brewing.rack.restock_tip");
    }

    private void updateTransferWidgets() {
        if (targetButton == null || packButton == null || restockButton == null) return;
        targetButton.setMessage(targetLabel());
        targetButton.setTooltip(Tooltip.create(targetLabel()));
        boolean hasCarrier = selectedCarrier != BatchStaging.NO_CARRIER;
        boolean packReady = previewMatches(RackTransferC2S.Direction.PACK) && preview.movable() > 0;
        boolean restockReady = previewMatches(RackTransferC2S.Direction.RESTOCK) && preview.movable() > 0;
        packButton.active = hasCarrier && (!previewMatches(RackTransferC2S.Direction.PACK) || preview.movable() > 0);
        restockButton.active = hasCarrier && (!previewMatches(RackTransferC2S.Direction.RESTOCK) || preview.movable() > 0);
        packButton.setMessage(packReady
                ? Component.translatable("screen.immersive_brewing.rack.confirm_pack", preview.movable())
                : Component.translatable("screen.immersive_brewing.rack.pack"));
        restockButton.setMessage(restockReady
                ? Component.translatable("screen.immersive_brewing.rack.confirm_restock", preview.movable())
                : Component.translatable("screen.immersive_brewing.rack.restock"));
        packButton.setTooltip(Tooltip.create(transferTooltip(RackTransferC2S.Direction.PACK)));
        restockButton.setTooltip(Tooltip.create(transferTooltip(RackTransferC2S.Direction.RESTOCK)));
    }

    private long slotFingerprint() {
        long h = 17L;
        for (int i = 0; i < menu.slots.size(); i++) {
            ItemStack s = menu.slots.get(i).getItem();
            h = 31L * h + s.getItem().hashCode() + 7L * s.getCount() + (s.hasTag() ? s.getTag().hashCode() : 0);
        }
        ApothecaryRackBlockEntity rack = menu.rack();
        if (rack != null) h = 31L * h + rack.displayRevision();
        return h;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ApothecaryRackBlockEntity rack = menu.rack();
        if (rack != null) {
            String live = rack.label(selectedShelf);
            String seen = serverLabelsSeen[selectedShelf];
            if (seen != null && !seen.equals(live)) {
                serverLabelsSeen[selectedShelf] = live;
                if (shelfLabel != null && !shelfLabel.getValue().equals(live)) {
                    remoteConflict = true;
                }
            }
        }
        List<Integer> carriers = availableCarriers();
        if (!carriers.contains(selectedCarrier)) {
            selectedCarrier = carriers.isEmpty() ? BatchStaging.NO_CARRIER : carriers.get(0);
            invalidatePreview();
        }
        long fp = slotFingerprint();
        if (fp != lastSlotFingerprint) {
            lastSlotFingerprint = fp;
            invalidatePreview();
        }
        updateTransferWidgets();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        ApothecaryRackBlockEntity rack = menu.rack();
        if (rack != null && Ui.inside(mouseX - leftPos, mouseY - topPos, 8, 18, 108, 10)) {
            Component full = Component.translatable("screen.immersive_brewing.rack.selected", selectedShelf + 1, rack.label(selectedShelf));
            if (remoteConflict) {
                full = full.copy().append(" — ").append(Component.translatable("screen.immersive_brewing.rack.conflict"));
            }
            g.renderTooltip(font, font.split(full, 220), mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        Ui.panel(g, leftPos, topPos, imageWidth, imageHeight);
        ApothecaryRackBlockEntity rack = menu.rack();
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            Ui.slot(g, leftPos + slot.x - 1, topPos + slot.y - 1);
            if (i >= ApothecaryRackBlockEntity.SLOTS || rack == null) continue;
            ItemStack filter = rack.filter(i);
            if (slot.getItem().isEmpty() && !filter.isEmpty()) {
                int x = leftPos + slot.x, y = topPos + slot.y;
                g.renderItem(filter, x, y);
                g.fill(x, y, x + 16, y + 16, 0x88606060);
                int c = Ui.palette().accent();
                g.fill(x, y, x + 16, y + 1, c);
                g.fill(x, y + 15, x + 16, y + 16, c);
                g.fill(x, y, x + 1, y + 16, c);
                g.fill(x + 15, y, x + 16, y + 16, c);
            }
            boolean blocked = preview != null && preview.firstBlockingShelf() == i && preview.remaining() > 0;
            int marker = blocked ? Ui.palette().warn()
                    : i == selectedShelf ? Ui.palette().accent()
                    : filter.isEmpty() ? Ui.palette().muted() : Ui.palette().good();
            g.fill(leftPos + slot.x - 1, topPos + slot.y + 16, leftPos + slot.x + 17, topPos + slot.y + 18, marker);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        Ui.fit(g, title, titleLabelX, titleLabelY, imageWidth - 16, Ui.palette().text());
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, Ui.palette().text(), false);
        Component labelHeading = remoteConflict
                ? Component.translatable("screen.immersive_brewing.rack.conflict")
                : Component.translatable("screen.immersive_brewing.rack.label");
        Ui.fit(g, labelHeading, 8, 74, imageWidth - 16, remoteConflict ? Ui.palette().warn() : Ui.palette().muted());
        ApothecaryRackBlockEntity rack = menu.rack();
        if (rack != null) {
            // Selected shelf line retained at (8, 18) with width 108 (§3.6).
            Ui.fit(g, Component.translatable("screen.immersive_brewing.rack.selected", selectedShelf + 1, rack.label(selectedShelf)),
                    8, 18, 108, Ui.palette().muted());
        }
    }
}
