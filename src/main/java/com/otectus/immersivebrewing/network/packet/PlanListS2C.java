package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.menu.StationMenu;
import com.otectus.immersivebrewing.minigame.brewing.KettlePhase;
import com.otectus.immersivebrewing.minigame.brewing.KettleSetup;
import com.otectus.immersivebrewing.network.DisplayStacks;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Validated Kettle plans from the server (Protocol 10 §3.6): carries server sync epoch, open menu/focus ownership
 * context, nonnegative request ID (or {@link #SELECTED_ROUTE} paired with {@code originRequest}), ordered page
 * fragmentation (1..24 parts, ≤256 KiB per fragment, ≤1 MiB assembled), and {@link DisplayStacks.Summary} remainders.
 */
public record PlanListS2C(
        BlockPos pos,
        long syncEpoch,
        int menuId,
        int focusEpoch,
        int generation,
        int request,
        int originRequest,
        int partIndex,
        int partCount,
        ItemStack input,
        int servings,
        @Nullable Component problem,
        List<Entry> entries,
        int page,
        int total,
        boolean incomplete,
        int omitted,
        String query) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PlanListS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("plan_list_s2c"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlanListS2C> STREAM_CODEC =
            StreamCodec.ofMember(PlanListS2C::encode, PlanListS2C::decode);

    public static final int MAX_ENTRIES = 256;
    public static final int MAX_STEPS = 8;
    public static final int MAX_COSTS = 8;
    public static final int MAX_REMAINDERS = DisplayStacks.MAX_ROWS;
    public static final int MAX_PARTS = DisplayStacks.MAX_PLAN_PARTS;
    /** A deliberate favorite/JEI/staging selection must not be replaced by a remembered search on opening. */
    public static final int SELECTED_ROUTE = -1;

    public PlanListS2C {
        if (syncEpoch < 0 || menuId < StationMenu.FOCUS_MENU_ID || focusEpoch < 0) {
            throw new IllegalArgumentException("plan list context bounds");
        }
        if (request < SELECTED_ROUTE || originRequest < 0) {
            throw new IllegalArgumentException("plan list request correlation bounds");
        }
        if (partCount < 1 || partCount > MAX_PARTS || partIndex < 0 || partIndex >= partCount) {
            throw new IllegalArgumentException("plan list fragment bounds: " + partIndex + "/" + partCount);
        }
        if (entries.size() > MAX_ENTRIES) {
            throw new IllegalArgumentException("plan list entries exceed " + MAX_ENTRIES);
        }
        input = DisplayStacks.boundDisplayStack(input);
        entries = List.copyOf(entries);
        if (query == null) query = "";
    }

    /** Convenience single-part constructor preserving context defaults. */
    public PlanListS2C(BlockPos pos, ItemStack input, int servings, @Nullable Component problem, List<Entry> entries) {
        this(pos, 0L, 0, 0, 0, 0, 0, 0, 1, input, servings, problem, entries, 0, entries.size(), false, 0, "");
    }

    public PlanListS2C(BlockPos pos, long syncEpoch, int menuId, int focusEpoch, int generation, int request, int originRequest,
                       ItemStack input, int servings, @Nullable Component problem, List<Entry> entries,
                       int page, int total, boolean incomplete, int omitted, String query) {
        this(pos, syncEpoch, menuId, focusEpoch, generation, request, originRequest, 0, 1,
                input, servings, problem, entries, page, total, incomplete, omitted, query);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record Step(Item reagent, KettlePhase phase, KettleSetup.Role role, ItemStack after) {
        public Step {
            after = DisplayStacks.boundDisplayStack(after);
        }
    }

    /** One reagent line: needed for this batch, loaded raw, and serving groups covered by prepared kits. */
    public record Cost(Item item, int needed, int loaded, int kitGroups, boolean preparable) {}

    public record Entry(
            PlanKey key,
            ItemStack output,
            List<Step> steps,
            List<Cost> costs,
            int fuelNeeded,
            int fuelAvailable,
            DisplayStacks.Summary remainders,
            boolean available,
            @Nullable Component missing,
            boolean contextual,
            int tier,
            int seconds,
            boolean qualityAffectsEffects,
            int servingLimit,
            int expectedExtraction,
            int finishingSeconds,
            boolean finishReady) {

        public Entry {
            output = DisplayStacks.boundDisplayStack(output);
            steps = steps.size() <= MAX_STEPS ? List.copyOf(steps) : List.copyOf(steps.subList(0, MAX_STEPS));
            costs = costs.size() <= MAX_COSTS ? List.copyOf(costs) : List.copyOf(costs.subList(0, MAX_COSTS));
            remainders = remainders == null ? DisplayStacks.Summary.EMPTY : remainders;
        }

        public Entry(PlanKey key, ItemStack output, List<Step> steps, List<Cost> costs, int fuelNeeded, int fuelAvailable,
                     List<ItemStack> rawRemainders, boolean available, @Nullable Component missing, boolean contextual, int tier,
                     int seconds, boolean qualityAffectsEffects, int servingLimit, int expectedExtraction,
                     int finishingSeconds, boolean finishReady) {
            this(key, output, steps, costs, fuelNeeded, fuelAvailable, DisplayStacks.summarize(rawRemainders),
                    available, missing, contextual, tier, seconds, qualityAffectsEffects, servingLimit,
                    expectedExtraction, finishingSeconds, finishReady);
        }

        public Entry(PlanKey key, ItemStack output, List<Step> steps, List<Cost> costs, int fuelNeeded, int fuelAvailable,
                     List<ItemStack> rawRemainders, boolean available, @Nullable Component missing, boolean contextual, int tier,
                     int seconds, boolean qualityAffectsEffects, int servingLimit, int expectedExtraction) {
            this(key, output, steps, costs, fuelNeeded, fuelAvailable, DisplayStacks.summarize(rawRemainders),
                    available, missing, contextual, tier, seconds, qualityAffectsEffects, servingLimit,
                    expectedExtraction, 0, false);
        }
    }

    private static void encodeEntry(FriendlyByteBuf buf, Entry e) {
        e.key().write(buf);
        DisplayStacks.writeDisplay(buf, e.output());
        int stepCount = Math.min(MAX_STEPS, e.steps().size());
        buf.writeByte(stepCount);
        for (int sIdx = 0; sIdx < stepCount; sIdx++) {
            Step s = e.steps().get(sIdx);
            DisplayStacks.writeItemId(buf, s.reagent());
            buf.writeEnum(s.phase());
            buf.writeEnum(s.role());
            DisplayStacks.writeDisplay(buf, s.after());
        }
        int costCount = Math.min(MAX_COSTS, e.costs().size());
        buf.writeByte(costCount);
        for (int cIdx = 0; cIdx < costCount; cIdx++) {
            Cost c = e.costs().get(cIdx);
            DisplayStacks.writeItemId(buf, c.item());
            buf.writeVarInt(c.needed());
            buf.writeVarInt(c.loaded());
            buf.writeVarInt(c.kitGroups());
            buf.writeBoolean(c.preparable());
        }
        buf.writeVarInt(e.fuelNeeded());
        buf.writeVarInt(e.fuelAvailable());
        e.remainders().write(buf);
        buf.writeBoolean(e.available());
        buf.writeBoolean(e.missing() != null);
        if (e.missing() != null) DisplayStacks.writeComponent(buf, e.missing());
        buf.writeBoolean(e.contextual());
        buf.writeByte(e.tier());
        buf.writeVarInt(e.seconds());
        buf.writeBoolean(e.qualityAffectsEffects());
        buf.writeByte(e.servingLimit());
        buf.writeByte(e.expectedExtraction());
        buf.writeByte(e.finishingSeconds());
        buf.writeBoolean(e.finishReady());
    }

    private static Entry decodeEntry(FriendlyByteBuf buf) {
        PlanKey key = PlanKey.read(buf);
        int outStart = buf.readerIndex();
        ItemStack output = DisplayStacks.readDisplay(buf);
        if (buf.readerIndex() - outStart > DisplayStacks.MAX_STACK_BYTES) {
            throw new IllegalArgumentException("plan entry output stack too large");
        }
        int stepCount = buf.readUnsignedByte();
        if (stepCount > MAX_STEPS) throw new IllegalArgumentException("plan stepCount bounds");
        List<Step> steps = new ArrayList<>(stepCount);
        for (int j = 0; j < stepCount; j++) {
            Item reagent = DisplayStacks.readItemId(buf);
            KettlePhase phase = buf.readEnum(KettlePhase.class);
            KettleSetup.Role role = buf.readEnum(KettleSetup.Role.class);
            int sStart = buf.readerIndex();
            ItemStack after = DisplayStacks.readDisplay(buf);
            if (buf.readerIndex() - sStart > DisplayStacks.MAX_STACK_BYTES) {
                throw new IllegalArgumentException("plan step stack too large");
            }
            steps.add(new Step(reagent, phase, role, after));
        }
        int costCount = buf.readUnsignedByte();
        if (costCount > MAX_COSTS) throw new IllegalArgumentException("plan costCount bounds");
        List<Cost> costs = new ArrayList<>(costCount);
        for (int j = 0; j < costCount; j++) {
            costs.add(new Cost(DisplayStacks.readItemId(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
        }
        int fuelNeeded = buf.readVarInt();
        int fuelAvailable = buf.readVarInt();
        DisplayStacks.Summary remainders = DisplayStacks.Summary.read(buf);
        boolean available = buf.readBoolean();
        Component missing = buf.readBoolean() ? DisplayStacks.readComponent(buf) : null;
        return new Entry(key, output, steps, costs, fuelNeeded, fuelAvailable, remainders, available, missing, buf.readBoolean(),
                buf.readByte(), buf.readVarInt(), buf.readBoolean(), buf.readByte(), buf.readByte(), buf.readUnsignedByte(), buf.readBoolean());
    }

    private void writeHeader(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarLong(syncEpoch);
        buf.writeVarInt(menuId);
        buf.writeVarInt(focusEpoch);
        buf.writeVarInt(generation);
        buf.writeVarInt(request);
        buf.writeVarInt(originRequest);
        buf.writeByte(partIndex);
        buf.writeByte(partCount);
        buf.writeVarInt(page);
        buf.writeVarInt(total);
        buf.writeBoolean(incomplete);
        buf.writeVarInt(omitted);
        buf.writeUtf(query, CatalogQueryC2S.MAX_TEXT);
        DisplayStacks.writeDisplay(buf, input);
        buf.writeByte(servings);
        buf.writeBoolean(problem != null);
        if (problem != null) DisplayStacks.writeComponent(buf, problem);
    }

    public void encode(FriendlyByteBuf buf) {
        int start = buf.writerIndex();
        writeHeader(buf);
        buf.writeVarInt(entries.size());
        for (Entry e : entries) {
            encodeEntry(buf, e);
        }
        int written = buf.writerIndex() - start;
        if (written > DisplayStacks.MAX_PAGE_BYTES) {
            throw new IllegalArgumentException("plan list fragment exceeds " + DisplayStacks.MAX_PAGE_BYTES + " bytes: " + written);
        }
    }

    public static PlanListS2C decode(FriendlyByteBuf buf) {
        int start = buf.readerIndex();
        BlockPos pos = buf.readBlockPos();
        long syncEpoch = buf.readVarLong();
        int menuId = buf.readVarInt();
        int focusEpoch = buf.readVarInt();
        int generation = buf.readVarInt();
        int request = buf.readVarInt();
        int originRequest = buf.readVarInt();
        int partIndex = buf.readUnsignedByte();
        int partCount = buf.readUnsignedByte();
        int page = buf.readVarInt();
        int total = buf.readVarInt();
        boolean incomplete = buf.readBoolean();
        int omitted = buf.readVarInt();
        String query = buf.readUtf(CatalogQueryC2S.MAX_TEXT);
        int inStart = buf.readerIndex();
        ItemStack input = DisplayStacks.readDisplay(buf);
        if (buf.readerIndex() - inStart > DisplayStacks.MAX_STACK_BYTES) {
            throw new IllegalArgumentException("plan list input stack too large");
        }
        int servings = buf.readByte();
        Component problem = buf.readBoolean() ? DisplayStacks.readComponent(buf) : null;
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("plan page length");
        List<Entry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            entries.add(decodeEntry(buf));
            if (buf.readerIndex() - start > DisplayStacks.MAX_PAGE_BYTES) {
                throw new IllegalArgumentException("plan list fragment exceeds " + DisplayStacks.MAX_PAGE_BYTES + " bytes");
            }
        }
        if (buf.readerIndex() - start > DisplayStacks.MAX_PAGE_BYTES) {
            throw new IllegalArgumentException("plan list fragment exceeds " + DisplayStacks.MAX_PAGE_BYTES + " bytes");
        }
        return new PlanListS2C(pos, syncEpoch, menuId, focusEpoch, generation, request, originRequest,
                partIndex, partCount, input, servings, problem, entries, page, total, incomplete, omitted, query);
    }

    /**
     * Splits a logical plan page across 1..{@link #MAX_PARTS} complete-entry fragments, each within
     * {@link DisplayStacks#MAX_PAGE_BYTES} (256 KiB) and total assembled payload within
     * {@link DisplayStacks#MAX_PLAN_ASSEMBLY_BYTES} (1 MiB). Never drops entries silently: if the bounds cannot be met,
     * returns a single refusal packet telling the player to narrow the search.
     */
    public static List<PlanListS2C> fragment(PlanListS2C full) {
        if (full.entries().isEmpty()) {
            int singleBytes = DisplayStacks.measuredByteSize(full::encode);
            if (singleBytes <= DisplayStacks.MAX_PAGE_BYTES) return List.of(full);
            return List.of(narrowSearchRefusal(full));
        }
        int headerBytes = DisplayStacks.measuredByteSize(b -> {
            full.writeHeader(b);
            b.writeVarInt(MAX_ENTRIES);
        });
        if (headerBytes >= DisplayStacks.MAX_PAGE_BYTES) {
            return List.of(narrowSearchRefusal(full));
        }
        List<List<Entry>> buckets = new ArrayList<>();
        List<Entry> current = new ArrayList<>();
        int currentBytes = headerBytes;
        int totalWireBytes = 0;
        for (Entry entry : full.entries()) {
            int entryBytes = DisplayStacks.measuredByteSize(b -> encodeEntry(b, entry));
            if (headerBytes + entryBytes > DisplayStacks.MAX_PAGE_BYTES) {
                return List.of(narrowSearchRefusal(full));
            }
            if (!current.isEmpty() && currentBytes + entryBytes > DisplayStacks.MAX_PAGE_BYTES) {
                buckets.add(List.copyOf(current));
                totalWireBytes += currentBytes;
                current = new ArrayList<>();
                currentBytes = headerBytes;
                if (buckets.size() >= MAX_PARTS || totalWireBytes > DisplayStacks.MAX_PLAN_ASSEMBLY_BYTES) {
                    return List.of(narrowSearchRefusal(full));
                }
            }
            current.add(entry);
            currentBytes += entryBytes;
        }
        if (!current.isEmpty()) {
            buckets.add(List.copyOf(current));
            totalWireBytes += currentBytes;
        }
        if (buckets.size() > MAX_PARTS || totalWireBytes > DisplayStacks.MAX_PLAN_ASSEMBLY_BYTES) {
            return List.of(narrowSearchRefusal(full));
        }
        List<PlanListS2C> out = new ArrayList<>(buckets.size());
        int count = buckets.size();
        for (int i = 0; i < count; i++) {
            out.add(new PlanListS2C(full.pos(), full.syncEpoch(), full.menuId(), full.focusEpoch(),
                    full.generation(), full.request(), full.originRequest(), i, count,
                    full.input(), full.servings(), full.problem(), buckets.get(i),
                    full.page(), full.total(), full.incomplete(), full.omitted(), full.query()));
        }
        return List.copyOf(out);
    }

    public static PlanListS2C narrowSearchRefusal(PlanListS2C full) {
        return new PlanListS2C(full.pos(), full.syncEpoch(), full.menuId(), full.focusEpoch(),
                full.generation(), full.request(), full.originRequest(), 0, 1,
                full.input(), full.servings(), Component.translatable("catalog.immersive_brewing.narrow_search"),
                List.of(), full.page(), 0, false, 0, full.query());
    }

    /** Pure client-side reassembler enforcing strict adjacent part order 0..partCount-1 and a 1 MiB assembly budget. */
    public static final class FragmentAssembler {
        @Nullable private BlockPos pos;
        private long syncEpoch;
        private int menuId;
        private int focusEpoch;
        private int generation;
        private int request;
        private int originRequest;
        private int expectedParts;
        private int nextPart;
        private int assembledBytes;
        private final List<Entry> entries = new ArrayList<>();

        public void reset() {
            pos = null;
            expectedParts = 0;
            nextPart = 0;
            assembledBytes = 0;
            entries.clear();
        }

        /** Accepts one fragment. Returns the complete reassembled {@link PlanListS2C} once the last part arrives, else null. */
        @Nullable
        public PlanListS2C accept(PlanListS2C part) {
            if (part.partCount() == 1 && part.partIndex() == 0) {
                reset();
                return part;
            }
            int partBytes = DisplayStacks.measuredByteSize(part::encode);
            if (part.partIndex() == 0) {
                reset();
                pos = part.pos();
                syncEpoch = part.syncEpoch();
                menuId = part.menuId();
                focusEpoch = part.focusEpoch();
                generation = part.generation();
                request = part.request();
                originRequest = part.originRequest();
                expectedParts = part.partCount();
                nextPart = 0;
            } else {
                if (pos == null
                        || !pos.equals(part.pos())
                        || syncEpoch != part.syncEpoch()
                        || menuId != part.menuId()
                        || focusEpoch != part.focusEpoch()
                        || generation != part.generation()
                        || request != part.request()
                        || originRequest != part.originRequest()
                        || expectedParts != part.partCount()
                        || part.partIndex() != nextPart) {
                    reset();
                    return null;
                }
            }
            assembledBytes += partBytes;
            if (assembledBytes > DisplayStacks.MAX_PLAN_ASSEMBLY_BYTES || entries.size() + part.entries().size() > MAX_ENTRIES) {
                reset();
                return null;
            }
            entries.addAll(part.entries());
            nextPart++;
            if (nextPart < expectedParts) return null;
            List<Entry> combined = List.copyOf(entries);
            reset();
            return new PlanListS2C(part.pos(), part.syncEpoch(), part.menuId(), part.focusEpoch(),
                    part.generation(), part.request(), part.originRequest(), 0, 1,
                    part.input(), part.servings(), part.problem(), combined,
                    part.page(), part.total(), part.incomplete(), part.omitted(), part.query());
        }
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.planList(this);
    }
}
