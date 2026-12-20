package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.client.ClientPacketHandler;
import com.otectus.immersivebrewing.minigame.brewing.KettlePhase;
import com.otectus.immersivebrewing.minigame.brewing.KettleSetup;
import com.otectus.immersivebrewing.recipe.PlanKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The plans a Kettle can brew from the bottles in its rack, validated by the server, with exact costs, fuel, returned
 * containers and what is missing (spec 13: show every step and let the player choose among alternatives). Plans whose
 * reagents are loaded come first; the list is bounded.
 */
public record PlanListS2C(BlockPos pos, ItemStack input, int servings, @Nullable Component problem, List<Entry> entries,
                          int generation, int request, int page, int total, boolean incomplete, int omitted, String query) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PlanListS2C> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("plan_list_s2c"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PlanListS2C> STREAM_CODEC =
            StreamCodec.ofMember(PlanListS2C::encode, PlanListS2C::decode);
    public static final int MAX_ENTRIES = 256;
    public static final int MAX_STEPS = 8;
    public static final int MAX_COSTS = 8;
    public static final int MAX_REMAINDERS = 32;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
    /** A deliberate favorite/JEI/staging selection must not be replaced by a remembered search on opening. */
    public static final int SELECTED_ROUTE = -1;
    public PlanListS2C(BlockPos pos, ItemStack input, int servings, Component problem, List<Entry> entries) {
        this(pos,input,servings,problem,entries,0,0,0,entries.size(),false,0,"");
    }

    /**
     * Collapses display-only remainder lines when non-stackable remainders exceed {@link #MAX_REMAINDERS}
     * (e.g., 6 servings across 6 steps), capping merged counts at 64 so the item stream codec
     * never overflows its signed byte count.
     */
    public static List<ItemStack> boundDisplayRemainders(List<ItemStack> remainders) {
        List<ItemStack> copies = new ArrayList<>();
        for (ItemStack r : remainders) {
            if (!r.isEmpty()) copies.add(r.copy());
        }
        if (copies.size() <= MAX_REMAINDERS) return List.copyOf(copies);
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack stack : copies) {
            int left = stack.getCount();
            for (ItemStack existing : merged) {
                if (left <= 0) break;
                if (!ItemStack.isSameItemSameComponents(existing, stack) || existing.getCount() >= 64) continue;
                int move = Math.min(left, 64 - existing.getCount());
                existing.grow(move);
                left -= move;
            }
            while (left > 0 && merged.size() < MAX_REMAINDERS) {
                int move = Math.min(left, 64);
                merged.add(stack.copyWithCount(move));
                left -= move;
            }
        }
        return List.copyOf(merged);
    }

    public record Step(Item reagent, KettlePhase phase, KettleSetup.Role role, ItemStack after) {}

    /** One reagent line: needed for this batch, loaded raw, and serving groups covered by prepared kits. */
    public record Cost(Item item, int needed, int loaded, int kitGroups, boolean preparable) {}

    public record Entry(PlanKey key, ItemStack output, List<Step> steps, List<Cost> costs, int fuelNeeded, int fuelAvailable,
                        List<ItemStack> remainders, boolean available, @Nullable Component missing, boolean contextual, int tier,
                        int seconds, boolean qualityAffectsEffects, int servingLimit, int expectedExtraction,
                        int finishingSeconds, boolean finishReady) {
        public Entry {
            steps = steps.size() <= MAX_STEPS ? List.copyOf(steps) : List.copyOf(steps.subList(0, MAX_STEPS));
            costs = costs.size() <= MAX_COSTS ? List.copyOf(costs) : List.copyOf(costs.subList(0, MAX_COSTS));
            remainders = boundDisplayRemainders(remainders);
        }

        public Entry(PlanKey key, ItemStack output, List<Step> steps, List<Cost> costs, int fuelNeeded, int fuelAvailable,
                     List<ItemStack> remainders, boolean available, Component missing, boolean contextual, int tier,
                     int seconds, boolean qualityAffectsEffects, int servingLimit, int expectedExtraction) {
            this(key, output, steps, costs, fuelNeeded, fuelAvailable, remainders, available, missing, contextual,
                    tier, seconds, qualityAffectsEffects, servingLimit, expectedExtraction, 0, false);
        }
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(generation); buf.writeVarInt(request); buf.writeVarInt(page); buf.writeVarInt(total);
        buf.writeBoolean(incomplete); buf.writeVarInt(omitted); buf.writeUtf(query,128);
        buf.writeBlockPos(pos);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, input);
        buf.writeByte(servings);
        buf.writeBoolean(problem != null);
        if (problem != null) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, problem);
        buf.writeVarInt(Math.min(entries.size(), MAX_ENTRIES));
        var itemCodec = ByteBufCodecs.registry(Registries.ITEM);
        for (int i = 0; i < Math.min(entries.size(), MAX_ENTRIES); i++) {
            Entry e = entries.get(i);
            e.key().write(buf);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, e.output());
            int stepCount = Math.min(MAX_STEPS, e.steps().size());
            buf.writeByte(stepCount);
            for (int sIdx = 0; sIdx < stepCount; sIdx++) {
                Step s = e.steps().get(sIdx);
                itemCodec.encode(buf, s.reagent());
                buf.writeEnum(s.phase());
                buf.writeEnum(s.role());
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s.after());
            }
            int costCount = Math.min(MAX_COSTS, e.costs().size());
            buf.writeByte(costCount);
            for (int cIdx = 0; cIdx < costCount; cIdx++) {
                Cost c = e.costs().get(cIdx);
                itemCodec.encode(buf, c.item());
                buf.writeVarInt(c.needed());
                buf.writeVarInt(c.loaded());
                buf.writeVarInt(c.kitGroups());
                buf.writeBoolean(c.preparable());
            }
            buf.writeVarInt(e.fuelNeeded());
            buf.writeVarInt(e.fuelAvailable());
            int remCount = Math.min(MAX_REMAINDERS, e.remainders().size());
            buf.writeByte(remCount);
            for (int rIdx = 0; rIdx < remCount; rIdx++) ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, e.remainders().get(rIdx));
            buf.writeBoolean(e.available());
            buf.writeBoolean(e.missing() != null);
            if (e.missing() != null) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, e.missing());
            buf.writeBoolean(e.contextual());
            buf.writeByte(e.tier());
            buf.writeVarInt(e.seconds());
            buf.writeBoolean(e.qualityAffectsEffects());
            buf.writeByte(e.servingLimit());
            buf.writeByte(e.expectedExtraction());
            buf.writeByte(e.finishingSeconds());
            buf.writeBoolean(e.finishReady());
        }
    }

    public static PlanListS2C decode(RegistryFriendlyByteBuf buf) {
        int generation=buf.readVarInt(), request=buf.readVarInt(), page=buf.readVarInt(), total=buf.readVarInt();
        boolean incomplete=buf.readBoolean(); int omitted=buf.readVarInt(); String query=buf.readUtf(128);
        BlockPos pos = buf.readBlockPos();
        ItemStack input = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
        int servings = buf.readByte();
        Component problem = buf.readBoolean() ? ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf) : null;
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("plan page length");
        var itemCodec = ByteBufCodecs.registry(Registries.ITEM);
        List<Entry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            PlanKey key = PlanKey.read(buf);
            ItemStack output = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
            int stepCount = buf.readUnsignedByte();
            if (stepCount > MAX_STEPS) throw new IllegalArgumentException("plan stepCount bounds");
            List<Step> steps = new ArrayList<>(stepCount);
            for (int j = 0; j < stepCount; j++) {
                steps.add(new Step(itemCodec.decode(buf), buf.readEnum(KettlePhase.class), buf.readEnum(KettleSetup.Role.class), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)));
            }
            int costCount = buf.readUnsignedByte();
            if (costCount > MAX_COSTS) throw new IllegalArgumentException("plan costCount bounds");
            List<Cost> costs = new ArrayList<>(costCount);
            for (int j = 0; j < costCount; j++) {
                costs.add(new Cost(itemCodec.decode(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
            }
            int fuelNeeded = buf.readVarInt();
            int fuelAvailable = buf.readVarInt();
            int remCount = buf.readUnsignedByte();
            if (remCount > MAX_REMAINDERS) throw new IllegalArgumentException("plan remCount bounds");
            List<ItemStack> remainders = new ArrayList<>(remCount);
            for (int j = 0; j < remCount; j++) remainders.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
            boolean available = buf.readBoolean();
            Component missing = buf.readBoolean() ? ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf) : null;
            entries.add(new Entry(key, output, steps, costs, fuelNeeded, fuelAvailable, remainders, available, missing, buf.readBoolean(),
                    buf.readByte(), buf.readVarInt(), buf.readBoolean(), buf.readByte(), buf.readByte(), buf.readUnsignedByte(), buf.readBoolean()));
        }
        return new PlanListS2C(pos, input, servings, problem, entries,generation,request,page,total,incomplete,omitted,query);
    }

    public void handle(IPayloadContext ctx) {
        ClientPacketHandler.planList(this);
    }
}
