package com.otectus.immersivebrewing.blockentity;

import com.otectus.immersivebrewing.batch.LedgerCodec;
import com.otectus.immersivebrewing.config.ServerConfig;
import com.otectus.immersivebrewing.integration.curios.CuriosCarrierCompat;
import com.otectus.immersivebrewing.item.*;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import com.otectus.immersivebrewing.recipe.BrewPlan;
import com.otectus.immersivebrewing.registry.ModTags;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

/**
 * Copy/validate/commit transaction shared by the plan screen, JEI and carrier equip (1.5.0 §3.4, §3.6).
 *
 * <p>No external inventory or capability is mutated during preview. On commit, a per-player reentrancy lock prevents
 * concurrent mutations, every touched slot is verified, any optional external Curios slot is committed FIRST via
 * checked read-compare-write-readback on the originally bound slot (never retrying against a newly discovered carrier),
 * and local changes apply with rollback copies on synchronous failure before one broadcast.
 */
public final class BatchStaging {
    public static final int NO_CARRIER = -1;
    public static final int OFFHAND_CARRIER = Inventory.SLOT_OFFHAND;
    public static final int CURIOS_CARRIER = -2;
    public static final int PREVIEW_TTL_TICKS = 200;

    private static final Set<UUID> ACTIVE_TRANSACTIONS = new HashSet<>();

    public static boolean tryBeginTransaction(UUID playerId) {
        return playerId != null && ACTIVE_TRANSACTIONS.add(playerId);
    }

    public static void endTransaction(UUID playerId) {
        if (playerId != null) ACTIVE_TRANSACTIONS.remove(playerId);
    }

    public static boolean validCarrierSlot(int carrier) {
        return carrier == NO_CARRIER || carrier == CURIOS_CARRIER || carrier == OFFHAND_CARRIER
                || (carrier >= 0 && carrier < 36);
    }

    public enum Kits { RAW, PRESERVE_BEST, SELECTED }

    public record Preview(long revision, Component problem, int extraction, int paddleUses, List<ItemStack> remainders) {
        public Preview { remainders = remainders.stream().map(ItemStack::copy).toList(); }
        public boolean ready() { return problem == null; }
    }

    private record Source(ItemStack stack, boolean station, boolean carrier) {}

    private record Draft(
            List<ItemStack> station,
            List<ItemStack> player,
            ItemStack offhand,
            List<ItemStack> carrier,
            @Nullable CuriosCarrierCompat.EquippedCarrier curioHandle,
            ItemStack curioOriginal,
            List<ItemStack> stationBefore,
            List<ItemStack> playerBefore,
            ItemStack offhandBefore,
            Preview preview) {}

    private record BoundPreview(
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,
            net.minecraft.core.BlockPos pos,
            UUID incarnation,
            int menuId,
            int focusEpoch,
            int request,
            long syncEpoch,
            String plan,
            int count,
            Kits kits,
            int carrier,
            long revision,
            int fuelCharges,
            List<ItemStack> stationSlots,
            List<ItemStack> playerSlots,
            ItemStack offhand,
            @Nullable CuriosCarrierCompat.EquippedCarrier curioHandle,
            ItemStack curioStack,
            long expiresTick) {}

    private static final Map<UUID, BoundPreview> BOUND = new HashMap<>();

    public static void forget(UUID playerId) {
        BOUND.remove(playerId);
        ACTIVE_TRANSACTIONS.remove(playerId);
    }

    public static void clear() {
        BOUND.clear();
        ACTIVE_TRANSACTIONS.clear();
    }

    private static BoundPreview captureSnapshot(
            BrewersKettleBlockEntity kettle, ServerPlayer player, int menuId, int focusEpoch, int request, long syncEpoch,
            String plan, int count, Kits kits, int carrier, long revision) {
        List<ItemStack> station = new ArrayList<>(kettle.inventory().getSlots());
        for (int i = 0; i < kettle.inventory().getSlots(); i++) station.add(kettle.inventory().getStackInSlot(i).copy());
        List<ItemStack> inv = new ArrayList<>(36);
        for (int i = 0; i < 36; i++) inv.add(player.getInventory().getItem(i).copy());
        ItemStack offhand = player.getOffhandItem().copy();
        CuriosCarrierCompat.EquippedCarrier curio = carrier == CURIOS_CARRIER ? CuriosCarrierCompat.findEquippedCarrier(player) : null;
        ItemStack curioStack = curio == null ? ItemStack.EMPTY : curio.stack().copy();
        long now = player.server == null ? 0L : player.server.getTickCount();
        return new BoundPreview(
                player.level().dimension(), kettle.getBlockPos().immutable(), kettle.incarnation(),
                menuId, focusEpoch, request, syncEpoch, plan, count, kits, carrier, revision, kettle.fuelCharges(),
                List.copyOf(station), List.copyOf(inv), offhand, curio, curioStack, now + PREVIEW_TTL_TICKS);
    }

    private static boolean snapshotMatchesLive(BoundPreview bound, BrewersKettleBlockEntity kettle, ServerPlayer player) {
        if (!bound.dimension().equals(player.level().dimension())) return false;
        if (!bound.pos().equals(kettle.getBlockPos())) return false;
        if (!bound.incarnation().equals(kettle.incarnation())) return false;
        if (bound.fuelCharges() != kettle.fuelCharges()) return false;
        if (bound.stationSlots().size() != kettle.inventory().getSlots()) return false;
        for (int i = 0; i < bound.stationSlots().size(); i++) {
            if (!ItemStack.matches(bound.stationSlots().get(i), kettle.inventory().getStackInSlot(i))) return false;
        }
        for (int i = 0; i < 36; i++) {
            if (!ItemStack.matches(bound.playerSlots().get(i), player.getInventory().getItem(i))) return false;
        }
        if (!ItemStack.matches(bound.offhand(), player.getOffhandItem())) return false;
        if (bound.carrier() == CURIOS_CARRIER) {
            if (bound.curioHandle() == null) return false;
            CuriosCarrierCompat.EquippedCarrier live = CuriosCarrierCompat.findEquippedCarrier(player);
            if (live == null
                    || !bound.curioHandle().identifier().equals(live.identifier())
                    || bound.curioHandle().index() != live.index()
                    || !ItemStack.matches(bound.curioStack(), live.stack())) {
                return false;
            }
        }
        return true;
    }

    /** Computes a preview and binds one server-side 200-tick token to exact source stack copies (§3.6). */
    public static Preview previewAndBind(
            BrewersKettleBlockEntity kettle, ServerPlayer player, BrewPlan plan, int count, Kits mode, int carrier,
            int menuId, int focusEpoch, int request, long syncEpoch, String planKey) {
        Draft draft = draft(kettle, player, plan, count, mode, carrier, null);
        Preview p = draft.preview();
        BOUND.put(player.getUUID(), captureSnapshot(kettle, player, menuId, focusEpoch, request, syncEpoch,
                planKey, count, mode, carrier, p.revision()));
        return p;
    }

    /** Validates and consumes the bound preview token once, preserving the exact captured Curios slot handle. */
    @Nullable
    private static BoundPreview takeMatchingBoundToken(
            BrewersKettleBlockEntity kettle, ServerPlayer player, int menuId, int focusEpoch, int request, long syncEpoch,
            String planKey, int count, Kits mode, int carrier, long revision) {
        BoundPreview bound = BOUND.remove(player.getUUID());
        if (bound == null) return null;
        long now = player.server == null ? 0L : player.server.getTickCount();
        if (now > bound.expiresTick()) return null;
        if (bound.menuId() != menuId || bound.focusEpoch() != focusEpoch
                || bound.syncEpoch() != syncEpoch
                || !bound.plan().equals(planKey) || bound.count() != count
                || bound.kits() != mode || bound.carrier() != carrier
                || bound.revision() != revision) {
            return null;
        }
        return snapshotMatchesLive(bound, kettle, player) ? bound : null;
    }

    /** Consumes a matching server-bound token once after verifying exact copied stacks (never trusts a hash alone). */
    public static boolean consumeBoundToken(
            BrewersKettleBlockEntity kettle, ServerPlayer player, int menuId, int focusEpoch, int request, long syncEpoch,
            String planKey, int count, Kits mode, int carrier, long revision) {
        return takeMatchingBoundToken(kettle, player, menuId, focusEpoch, request, syncEpoch,
                planKey, count, mode, carrier, revision) != null;
    }

    /** Validates and consumes the bound preview token once, recomputes, compares and commits atomically. */
    public static Preview prepareBound(
            BrewersKettleBlockEntity kettle, ServerPlayer player, BrewPlan plan, int count, Kits mode, int carrier,
            long expectedRevision, int menuId, int focusEpoch, int request, long syncEpoch, String planKey) {
        if (!tryBeginTransaction(player.getUUID())) {
            return fail(revision(kettle, player), "notice.immersive_brewing.busy").preview();
        }
        try {
            BoundPreview bound = takeMatchingBoundToken(kettle, player, menuId, focusEpoch, request, syncEpoch,
                    planKey, count, mode, carrier, expectedRevision);
            if (bound == null) {
                return fail(revision(kettle, player), "staging.immersive_brewing.changed").preview();
            }
            Draft draft = draft(kettle, player, plan, count, mode, carrier, bound.curioHandle());
            if (!draft.preview().ready()) return draft.preview();
            if (expectedRevision != draft.preview().revision()) {
                return fail(draft.preview().revision(), "staging.immersive_brewing.changed").preview();
            }
            if (!commit(kettle, player, draft, carrier)) {
                return fail(revision(kettle, player), "staging.immersive_brewing.changed").preview();
            }
            return draft.preview();
        } finally {
            endTransaction(player.getUUID());
        }
    }

    public static long revision(BrewersKettleBlockEntity kettle, ServerPlayer player) {
        long h = 17;
        for (int i = 0; i < kettle.inventory().getSlots(); i++) {
            h = 31 * h + LedgerCodec.saveStack(kettle.inventory().getStackInSlot(i), player.registryAccess()).hashCode();
        }
        for (int i = 0; i < 36; i++) {
            h = 31 * h + LedgerCodec.saveStack(player.getInventory().getItem(i), player.registryAccess()).hashCode();
        }
        h = 31 * h + LedgerCodec.saveStack(player.getOffhandItem(), player.registryAccess()).hashCode();
        CuriosCarrierCompat.EquippedCarrier curio = CuriosCarrierCompat.findEquippedCarrier(player);
        h = 31 * h + (curio == null ? 0 : LedgerCodec.saveStack(curio.stack(), player.registryAccess()).hashCode());
        return 31 * h + kettle.fuelCharges();
    }

    public static Preview preview(BrewersKettleBlockEntity kettle, ServerPlayer player, BrewPlan plan, int count, Kits mode, int carrier) {
        return draft(kettle, player, plan, count, mode, carrier, null).preview();
    }

    public static boolean canPrepare(BrewersKettleBlockEntity kettle, ServerPlayer player, BrewPlan plan, int count) {
        return preview(kettle, player, plan, count, Kits.RAW, NO_CARRIER).ready();
    }

    public static Preview prepare(BrewersKettleBlockEntity kettle, ServerPlayer player, BrewPlan plan, int count, Kits mode, int carrier, long expected) {
        if (!tryBeginTransaction(player.getUUID())) {
            return fail(revision(kettle, player), "notice.immersive_brewing.busy").preview();
        }
        try {
            Draft draft = draft(kettle, player, plan, count, mode, carrier, null);
            if (!draft.preview().ready()) return draft.preview();
            if (expected != draft.preview().revision()) return fail(draft.preview().revision(), "staging.immersive_brewing.changed").preview();
            if (!commit(kettle, player, draft, carrier)) {
                return fail(revision(kettle, player), "staging.immersive_brewing.changed").preview();
            }
            return draft.preview();
        } finally {
            endTransaction(player.getUUID());
        }
    }

    private static Draft fail(long revision, String key, Object... args) {
        return new Draft(List.of(), List.of(), ItemStack.EMPTY, List.of(), null, ItemStack.EMPTY,
                List.of(), List.of(), ItemStack.EMPTY,
                new Preview(revision, Component.translatable(key, args), 50, 0, List.of()));
    }

    private static Draft fail(long revision, List<ItemStack> remainders, String key, Object... args) {
        return new Draft(List.of(), List.of(), ItemStack.EMPTY, List.of(), null, ItemStack.EMPTY,
                List.of(), List.of(), ItemStack.EMPTY,
                new Preview(revision, Component.translatable(key, args), 50, 0, remainders));
    }

    private static Draft draft(BrewersKettleBlockEntity kettle, ServerPlayer player, BrewPlan plan, int count, Kits mode, int carrierSlot,
                               @Nullable CuriosCarrierCompat.EquippedCarrier boundCurio) {
        long revision = revision(kettle, player);
        if (kettle.ledger() != null || com.otectus.immersivebrewing.session.SessionManager.stationBusy(kettle)) {
            return fail(revision, "notice.immersive_brewing.busy");
        }
        if (count < 1 || count > Math.min(plan.servingLimit(), ServerConfig.maxBatchServings())) {
            return fail(revision, "plan.immersive_brewing.missing.servings", plan.servingLimit());
        }
        List<ItemStack> station = new ArrayList<>(), inventory = new ArrayList<>();
        List<ItemStack> stationBefore = new ArrayList<>(), inventoryBefore = new ArrayList<>();
        for (int i = 0; i < kettle.inventory().getSlots(); i++) {
            ItemStack c = kettle.inventory().getStackInSlot(i).copy();
            station.add(c.copy());
            stationBefore.add(c);
        }
        for (int i = 0; i < 36; i++) {
            ItemStack c = player.getInventory().getItem(i).copy();
            inventory.add(c.copy());
            inventoryBefore.add(c);
        }
        boolean finishing = ServerConfig.get(ServerConfig.QUICK_FINISHING) && com.otectus.immersivebrewing.recipe.QuickFinishing.eligible(plan);
        for (int i = 0; i < 6; i++) {
            if (!finishing && kettle.finished[i] && !station.get(i).isEmpty()) return fail(revision, "plan.immersive_brewing.problem.collect");
        }
        ItemStack offhandBefore = player.getOffhandItem().copy();
        ItemStack offhand = offhandBefore.copy();
        boolean useMainCarrier = carrierSlot >= 0 && carrierSlot < 36 && inventory.get(carrierSlot).getItem() instanceof BatchCarrierItem;
        boolean useOffhandCarrier = carrierSlot == OFFHAND_CARRIER && offhand.getItem() instanceof BatchCarrierItem;
        CuriosCarrierCompat.EquippedCarrier curio = carrierSlot == CURIOS_CARRIER
                ? (boundCurio != null ? boundCurio : CuriosCarrierCompat.findEquippedCarrier(player))
                : null;
        boolean useCurioCarrier = carrierSlot == CURIOS_CARRIER && curio != null && curio.stack().getItem() instanceof BatchCarrierItem;
        if (carrierSlot != NO_CARRIER && !useMainCarrier && !useOffhandCarrier && !useCurioCarrier) {
            return fail(revision, "staging.immersive_brewing.carrier_missing");
        }
        ItemStack carrierItem = useMainCarrier ? inventory.get(carrierSlot)
                : useOffhandCarrier ? offhand
                : useCurioCarrier ? curio.stack()
                : ItemStack.EMPTY;
        if (carrierSlot != NO_CARRIER && !CarrierContents.isWritable(carrierItem)) {
            return fail(revision, "notice.immersive_brewing.carrier.equip.unreadable_data");
        }
        ItemStack curioOriginal = useCurioCarrier ? curio.stack().copy() : ItemStack.EMPTY;
        List<ItemStack> carrier = carrierSlot != NO_CARRIER ? CarrierContents.read(carrierItem) : new ArrayList<>();

        List<Source> pool = new ArrayList<>();
        for (int i = 0; i <= BrewersKettleBlockEntity.PADDLE; i++) {
            pool.add(new Source(station.get(i), true, false));
            station.set(i, ItemStack.EMPTY);
        }
        for (int i = 0; i < inventory.size(); i++) if (i != carrierSlot) pool.add(new Source(inventory.get(i), false, false));
        for (ItemStack stack : carrier) pool.add(new Source(stack, false, true));

        ItemStack group = ItemStack.EMPTY;
        for (Source src : pool) {
            ItemStack candidate = src.stack();
            if (candidate.isEmpty() || !PotionContentsService.sameCanonical(candidate, plan.input())) continue;
            int available = 0;
            for (Source s : pool) {
                if (!s.stack().isEmpty() && BrewersKettleBlockEntity.sameBottleGroup(candidate, s.stack())) {
                    available += s.stack().getCount();
                    if (available >= count) break;
                }
            }
            if (available >= count) {
                group = candidate.copyWithCount(1);
                break;
            }
        }
        if (group.isEmpty()) return fail(revision, "staging.immersive_brewing.bottles", count, plan.input().getHoverName());
        final ItemStack bottleGroup = group;
        for (int i = 0; i < count; i++) {
            ItemStack bottle = take(pool, s -> BrewersKettleBlockEntity.sameBottleGroup(bottleGroup, s), 1, true);
            if (bottle.isEmpty()) return fail(revision, "staging.immersive_brewing.bottles", count, plan.input().getHoverName());
            station.set(i, bottle);
        }
        int extraction = 0, units = 0;
        List<ItemStack> consumedReagents = new ArrayList<>();
        // Allocate each transformation independently, exactly like the Kettle's reservation pass.
        for (BrewPlan.Step step : plan.steps()) {
            int need = step.batch().reagentCost(count);
            boolean preparable = BrewersKettleBlockEntity.preparable(com.otectus.immersivebrewing.data.BrewingDefinitions.server(), step.reagent(), step.spec().preparationProfile());
            if (mode != Kits.RAW) {
                List<Source> kits = new ArrayList<>(pool);
                kits.sort(Comparator.comparingInt(s -> KitData.read(s.stack()).map(KitData::extraction).orElse(101)));
                for (Source src : kits) {
                    if (need <= 0) break;
                    var kit = KitData.read(src.stack());
                    if (kit.isEmpty() || !kit.get().source().is(step.reagent()) || mode == Kits.SELECTED && !src.station()) continue;
                    while (need > 0 && !src.stack().isEmpty()) {
                        ItemStack one = src.stack().split(1);
                        ItemStack consumed = one.copy();
                        if (!insert(station, one, 6, 12, 64)) return fail(revision, "staging.immersive_brewing.tray_space");
                        consumedReagents.add(consumed);
                        int used = kit.get().groups();
                        need -= used;
                        if (preparable) {
                            extraction += used * kit.get().extraction();
                            units += used;
                        }
                    }
                }
            }
            while (need > 0) {
                ItemStack raw = take(pool, s -> s.is(step.reagent()) && KitData.read(s).isEmpty(), need, false);
                if (raw.isEmpty()) return fail(revision, "plan.immersive_brewing.missing.reagent", need, new ItemStack(step.reagent()).getHoverName());
                ItemStack consumed = raw.copy();
                int used = raw.getCount();
                if (!insert(station, raw, 6, 12, 64)) return fail(revision, "staging.immersive_brewing.tray_space");
                consumedReagents.add(consumed);
                need -= used;
                if (preparable) {
                    extraction += 50 * used;
                    units += used;
                }
            }
        }
        int powder = Math.max(0, (plan.fuelCharges(count) - kettle.fuelCharges() + ServerConfig.fuelChargesPerBlazePowder() - 1) / ServerConfig.fuelChargesPerBlazePowder());
        while (powder > 0) {
            ItemStack fuel = take(pool, s -> s.is(ModTags.BURNER_FUEL), powder, false);
            if (fuel.isEmpty()) return fail(revision, "plan.immersive_brewing.missing.fuel", plan.fuelCharges(count), kettle.fuelCharges());
            powder -= fuel.getCount();
            if (!insert(station, fuel, 12, 13, 64)) return fail(revision, "staging.immersive_brewing.tray_space");
        }
        ItemStack paddle = take(pool, s -> s.is(ModTags.BREWING_PADDLES) && (!s.isDamageableItem() || s.getDamageValue() < s.getMaxDamage()), 1, false);
        if (paddle.isEmpty() && !finishing) return fail(revision, "plan.immersive_brewing.missing.paddle");
        station.set(13, paddle);
        List<ItemStack> remainders = BrewersKettleBlockEntity.owedRemainders(consumedReagents);
        List<ItemStack> shelf = new ArrayList<>();
        for (ItemStack s : station) shelf.add(s.copy());
        for (ItemStack remainder : remainders) {
            if (!insert(shelf, remainder.copy(), 14, 17, 64)) {
                return fail(revision, remainders, "plan.immersive_brewing.missing.byproduct_room");
            }
        }
        // Preserve every unused station stack. Player stacks were edited only in this private draft.
        for (Source source : pool) {
            if (source.station() && !source.stack().isEmpty()) {
                ItemStack rest = source.stack().copy();
                if (!insert(inventory, rest, 0, 36, 64)) return fail(revision, "staging.immersive_brewing.inventory_full");
            }
        }
        return new Draft(station, inventory, offhand, carrier, curio, curioOriginal, stationBefore, inventoryBefore, offhandBefore,
                new Preview(revision, null, units == 0 ? 50 : Math.round((float) extraction / units),
                        paddle.isDamageableItem() ? paddle.getMaxDamage() - paddle.getDamageValue() : -1, remainders));
    }

    private static ItemStack take(List<Source> pool, Predicate<ItemStack> match, int count, boolean allowCarrier) {
        for (Source s : pool) if (!s.stack().isEmpty() && (allowCarrier || !s.carrier()) && match.test(s.stack())) return s.stack().split(count);
        return ItemStack.EMPTY;
    }

    private static boolean insert(List<ItemStack> slots, ItemStack stack, int from, int to, int limit) {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = from; i < to && !stack.isEmpty(); i++) {
                ItemStack existing = slots.get(i);
                if (pass == 0 && !existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, stack)) {
                    int n = Math.min(stack.getCount(), Math.max(0, Math.min(limit, existing.getMaxStackSize()) - existing.getCount()));
                    existing.grow(n);
                    stack.shrink(n);
                } else if (pass == 1 && existing.isEmpty()) {
                    int n = Math.min(stack.getCount(), Math.min(limit, stack.getMaxStackSize()));
                    slots.set(i, stack.split(n));
                }
            }
        }
        return stack.isEmpty();
    }

    /**
     * Checked commit (§3.4 P0-1): verifies every live slot against the staged baseline, commits the captured external
     * Curios slot FIRST (failing closed before touching player/station slots), then applies the prevalidated local diff
     * with rollback copies on synchronous failure and broadcasts once.
     */
    private static boolean commit(BrewersKettleBlockEntity kettle, ServerPlayer player, Draft draft, int carrierSlot) {
        // 1. Verify live baseline matches draft snapshots before mutating anything.
        if (draft.stationBefore().size() == kettle.inventory().getSlots()) {
            for (int i = 0; i < draft.stationBefore().size(); i++) {
                if (!ItemStack.matches(draft.stationBefore().get(i), kettle.inventory().getStackInSlot(i))) return false;
            }
        }
        if (draft.playerBefore().size() == 36) {
            for (int i = 0; i < 36; i++) {
                if (!ItemStack.matches(draft.playerBefore().get(i), player.getInventory().getItem(i))) return false;
            }
        }
        if (!draft.offhandBefore().isEmpty() || !player.getOffhandItem().isEmpty()) {
            if (!ItemStack.matches(draft.offhandBefore(), player.getOffhandItem())) return false;
        }

        // 2. Stage carrier write on copies first; commit external Curios slot BEFORE local mutations.
        ItemStack updatedCurio = ItemStack.EMPTY;
        if (carrierSlot == CURIOS_CARRIER) {
            if (draft.curioHandle() == null || draft.curioOriginal().isEmpty()) return false;
            updatedCurio = draft.curioOriginal().copy();
            if (!CarrierContents.tryWrite(updatedCurio, draft.carrier())) return false;
            CuriosCarrierCompat.CommitStatus status = draft.curioHandle().tryCommit(player, draft.curioOriginal(), updatedCurio);
            if (status != CuriosCarrierCompat.CommitStatus.COMMITTED) {
                return false;
            }
        } else if (carrierSlot >= 0 && carrierSlot < 36) {
            if (!CarrierContents.tryWrite(draft.player().get(carrierSlot), draft.carrier())) return false;
        } else if (carrierSlot == OFFHAND_CARRIER) {
            if (!CarrierContents.tryWrite(draft.offhand(), draft.carrier())) return false;
        }

        // 3. Apply local diffs with rollback copies on synchronous failure.
        try {
            if (carrierSlot == OFFHAND_CARRIER) {
                player.setItemInHand(InteractionHand.OFF_HAND, draft.offhand().copy());
            }
            for (int i = 0; i < 36; i++) player.getInventory().setItem(i, draft.player().get(i));
            for (int i = 0; i < draft.station().size(); i++) kettle.putDirect(i, draft.station().get(i));
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
            kettle.changed();
            return true;
        } catch (RuntimeException e) {
            // Roll back local slots and external Curios slot if anything threw mid-commit.
            if (draft.playerBefore().size() == 36) {
                for (int i = 0; i < 36; i++) player.getInventory().setItem(i, draft.playerBefore().get(i).copy());
            }
            player.setItemInHand(InteractionHand.OFF_HAND, draft.offhandBefore().copy());
            for (int i = 0; i < draft.stationBefore().size(); i++) kettle.putDirect(i, draft.stationBefore().get(i).copy());
            if (carrierSlot == CURIOS_CARRIER && draft.curioHandle() != null && !updatedCurio.isEmpty()) {
                draft.curioHandle().tryCommit(player, updatedCurio, draft.curioOriginal());
            }
            player.getInventory().setChanged();
            kettle.changed();
            throw e;
        }
    }

    /** Collection/returns have a fixed, visible destination: the player's ordinary inventory. Full means no move. */
    public static boolean collect(BrewersKettleBlockEntity kettle, ServerPlayer player, boolean unused) {
        if (kettle.ledger() != null) return false;
        if (!tryBeginTransaction(player.getUUID())) return false;
        try {
            List<ItemStack> slots = new ArrayList<>(), inventory = new ArrayList<>();
            List<ItemStack> slotsBefore = new ArrayList<>(), invBefore = new ArrayList<>();
            for (int i = 0; i < kettle.inventory().getSlots(); i++) {
                ItemStack c = kettle.inventory().getStackInSlot(i).copy();
                slots.add(c.copy());
                slotsBefore.add(c);
            }
            for (int i = 0; i < 36; i++) {
                ItemStack c = player.getInventory().getItem(i).copy();
                inventory.add(c.copy());
                invBefore.add(c);
            }
            for (int i = 0; i < slots.size(); i++) {
                boolean take = unused ? i < 14 && !kettle.finished[i] : kettle.finished[i] || i >= 14;
                if (take && !slots.get(i).isEmpty() && !insert(inventory, slots.get(i), 0, 36, 64)) return false;
            }
            ItemStack offhand = player.getOffhandItem().copy();
            return commit(kettle, player, new Draft(slots, inventory, offhand, List.of(), null, ItemStack.EMPTY,
                    slotsBefore, invBefore, offhand.copy(), new Preview(0, null, 50, 0, List.of())), NO_CARRIER);
        } finally {
            endTransaction(player.getUUID());
        }
    }

    private BatchStaging() {}
}
