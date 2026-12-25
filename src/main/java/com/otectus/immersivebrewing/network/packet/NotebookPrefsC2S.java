package com.otectus.immersivebrewing.network.packet;

import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.guide.PlayerGuide;
import com.otectus.immersivebrewing.network.DisplayStacks;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Bounded Notebook preferences, journal and practice requests (Protocol 10 §3.6). Carries an optional nonnegative
 * request ID and bounded assist offsets (time 0..50, band 0..25 hundredths above 1.00).
 */
public record NotebookPrefsC2S(Action action, String key, ItemStack display, int value, int request,
                               int assistTimeHundredths, int assistBandHundredths) implements CustomPacketPayload {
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

    public NotebookPrefsC2S {
        if (key == null || key.length() > PlayerGuide.MAX_KEY) throw new IllegalArgumentException("notebook key bounds");
        if (request < 0) throw new IllegalArgumentException("notebook request < 0");
        if (assistTimeHundredths < 0 || assistTimeHundredths > WorkshopIntentC2S.MAX_ASSIST_TIME
                || assistBandHundredths < 0 || assistBandHundredths > WorkshopIntentC2S.MAX_ASSIST_BAND) {
            throw new IllegalArgumentException("notebook assist bounds");
        }
        display = DisplayStacks.boundDisplayStack(display);
    }

    public NotebookPrefsC2S(Action action, String key, ItemStack display, int value) {
        this(action, key, display, value, 0, 0, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public double requestedAssistTime() {
        return 1.0 + assistTimeHundredths / 100.0;
    }

    public double requestedAssistBand() {
        return 1.0 + assistBandHundredths / 100.0;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(action);
        buf.writeUtf(key, PlayerGuide.MAX_KEY);
        DisplayStacks.writeDisplay(buf, display);
        buf.writeVarInt(value);
        buf.writeVarInt(request);
        buf.writeByte(assistTimeHundredths);
        buf.writeByte(assistBandHundredths);
    }

    public static NotebookPrefsC2S decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        String key = buf.readUtf(PlayerGuide.MAX_KEY);
        int start = buf.readerIndex();
        ItemStack display = DisplayStacks.readDisplay(buf);
        if (buf.readerIndex() - start > DisplayStacks.MAX_STACK_BYTES) {
            throw new IllegalArgumentException("notebook display stack exceeds 4 KiB");
        }
        return new NotebookPrefsC2S(action, key, display, buf.readVarInt(), buf.readVarInt(),
                buf.readUnsignedByte(), buf.readUnsignedByte());
    }

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) PlayerGuide.apply(player, this);
    }
}
