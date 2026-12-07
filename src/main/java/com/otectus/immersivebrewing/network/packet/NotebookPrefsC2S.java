package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.guide.PlayerGuide;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Bounded Notebook preferences and journal actions. Recipe selections remain hints and are re-resolved by the server. */
public record NotebookPrefsC2S(Action action, String key, ItemStack display, int value) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<NotebookPrefsC2S> TYPE =
            new CustomPacketPayload.Type<>(ImmersiveBrewing.id("notebook_prefs_c2s"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotebookPrefsC2S> STREAM_CODEC =
            StreamCodec.ofMember(NotebookPrefsC2S::encode, NotebookPrefsC2S::decode);

    public enum Action {
        ADD_FAVORITE, REPLACE_FAVORITE, REMOVE_FAVORITE, SET_SERVINGS, TUTORIAL_STEP,
        CLEAR_HISTORY, SET_SEARCH, SET_FILTER, SET_TAB, SET_ONBOARDING, PIN_RECIPE, DISMISS_PIN, REPEAT_SETUP, PRACTICE_PLAN,
        /** Practice a station kind with its default setup (value: the kind's ordinal). */
        PRACTICE_KIND
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(action);
        buf.writeUtf(key, PlayerGuide.MAX_KEY);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, display);
        buf.writeVarInt(value);
    }

    public static NotebookPrefsC2S decode(RegistryFriendlyByteBuf buf) {
        return new NotebookPrefsC2S(buf.readEnum(Action.class), buf.readUtf(PlayerGuide.MAX_KEY),
                ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt());
    }

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) PlayerGuide.apply(player, this);
    }
}
