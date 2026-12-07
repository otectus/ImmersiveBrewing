package com.otectus.immersivebrewing.recipe;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.otectus.immersivebrewing.data.Json;
import com.otectus.immersivebrewing.potion.PotionContentsService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which finished potions an Alembic recipe accepts: container items, then potion ids or potion namespaces, minus
 * excluded potions; {@code requires_effects} skips base brews whose quality changes nothing.
 */
public record PotionMatcher(Set<Item> items, Set<ResourceLocation> potions, Set<String> namespaces, Set<ResourceLocation> excluded,
                            boolean requiresEffects) {

    public static final StreamCodec<RegistryFriendlyByteBuf, PotionMatcher> STREAM_CODEC = StreamCodec.of(
            (buf, m) -> m.write(buf), PotionMatcher::read);

    public static PotionMatcher parse(JsonObject json, String field) {
        Set<Item> items = new LinkedHashSet<>();
        for (ResourceLocation id : Json.ids(json, "items")) {
            Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            if (item == null || item == Items.AIR) throw new JsonParseException(field + ".items: unknown item " + id);
            items.add(item);
        }
        if (items.isEmpty()) throw new JsonParseException(field + ".items: at least one container item is required");
        Set<String> namespaces = new LinkedHashSet<>(Json.strings(json, "potion_namespaces"));
        return new PotionMatcher(Set.copyOf(items), Set.copyOf(Json.ids(json, "potions")), Set.copyOf(namespaces),
                Set.copyOf(Json.ids(json, "exclude_potions")), Json.bool(json, "requires_effects", true));
    }

    public boolean matches(ItemStack stack) {
        if (stack.isEmpty() || !items.contains(stack.getItem())) return false;
        ResourceLocation potion = PotionContentsService.potionKey(stack);
        if (potion == null || excluded.contains(potion)) return false;
        if (requiresEffects && !PotionContentsService.hasEffects(stack)) return false;
        if (!potions.isEmpty() || !namespaces.isEmpty()) {
            return potions.contains(potion) || namespaces.contains(potion.getNamespace());
        }
        return true;
    }

    public List<Item> itemList() {
        return List.copyOf(items);
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(items.size());
        for (Item i : items) ByteBufCodecs.registry(Registries.ITEM).encode(buf, i);
        writeIds(buf, potions);
        buf.writeVarInt(namespaces.size());
        for (String n : namespaces) buf.writeUtf(n, 128);
        writeIds(buf, excluded);
        buf.writeBoolean(requiresEffects);
    }

    public static PotionMatcher read(RegistryFriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 64);
        Set<Item> items = new LinkedHashSet<>();
        for (int i = 0; i < n; i++) items.add(ByteBufCodecs.registry(Registries.ITEM).decode(buf));
        Set<ResourceLocation> potions = readIds(buf);
        int m = Math.min(buf.readVarInt(), 64);
        Set<String> namespaces = new LinkedHashSet<>();
        for (int i = 0; i < m; i++) namespaces.add(buf.readUtf(128));
        Set<ResourceLocation> excluded = readIds(buf);
        return new PotionMatcher(Set.copyOf(items), potions, Set.copyOf(namespaces), excluded, buf.readBoolean());
    }

    private static void writeIds(RegistryFriendlyByteBuf buf, Set<ResourceLocation> ids) {
        buf.writeVarInt(ids.size());
        for (ResourceLocation id : ids) buf.writeResourceLocation(id);
    }

    private static Set<ResourceLocation> readIds(RegistryFriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 512);
        Set<ResourceLocation> out = new LinkedHashSet<>();
        for (int i = 0; i < n; i++) out.add(buf.readResourceLocation());
        return Set.copyOf(out);
    }
}
