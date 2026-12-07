package com.otectus.immersivebrewing.potion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.otectus.immersivebrewing.registry.ModDataComponents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * This mod's bookkeeping on a finished potion (spec 12.1, item 2): craftsmanship scores, provenance, purification count,
 * label and lineage. Stored on {@link ModDataComponents#BREWING_METADATA} beside untouched canonical {@code DataComponents.POTION_CONTENTS}.
 * Immutable; {@code with*} returns a copy.
 *
 * <p>Version {@link #SCHEMA}. A payload written by a newer schema is preserved and treated as baseline quality until a
 * migrator understands it (spec 20.3).
 */
public record BrewingMetadata(int schema, int extraction, int control, int quality, long lineage, int purifications,
                              @Nullable UUID brewerId, @Nullable String brewerName, @Nullable String refinerName,
                              @Nullable String label, @Nullable String note) {
    public static final String ROOT = "immersive_brewing";
    public static final int SCHEMA = 1;
    public static final int MAX_LABEL = 48;
    public static final int MAX_NOTE = 120;
    public static final int MAX_NAME = 32;

    public static final Codec<BrewingMetadata> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.optionalFieldOf("schema", SCHEMA).forGetter(BrewingMetadata::schema),
            Codec.INT.fieldOf("extraction").forGetter(BrewingMetadata::extraction),
            Codec.INT.fieldOf("control").forGetter(BrewingMetadata::control),
            Codec.INT.fieldOf("quality").forGetter(BrewingMetadata::quality),
            Codec.LONG.optionalFieldOf("lineage", 0L).forGetter(BrewingMetadata::lineage),
            Codec.INT.optionalFieldOf("purifications", 0).forGetter(BrewingMetadata::purifications),
            UUIDUtil.CODEC.optionalFieldOf("brewer").forGetter(m -> Optional.ofNullable(m.brewerId)),
            Codec.STRING.optionalFieldOf("brewer_name").forGetter(m -> Optional.ofNullable(m.brewerName)),
            Codec.STRING.optionalFieldOf("refiner").forGetter(m -> Optional.ofNullable(m.refinerName)),
            Codec.STRING.optionalFieldOf("label").forGetter(m -> Optional.ofNullable(m.label)),
            Codec.STRING.optionalFieldOf("note").forGetter(m -> Optional.ofNullable(m.note))
    ).apply(instance, (schema, e, c, q, lin, pur, brewer, bName, rName, lbl, note) ->
            new BrewingMetadata(schema, e, c, q, lin, pur, brewer.orElse(null), bName.orElse(null), rName.orElse(null), lbl.orElse(null), note.orElse(null))));

    public static final StreamCodec<RegistryFriendlyByteBuf, BrewingMetadata> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public BrewingMetadata decode(RegistryFriendlyByteBuf buf) {
            int schema = buf.readVarInt();
            int e = buf.readByte();
            int c = buf.readByte();
            int q = buf.readByte();
            long lin = buf.readLong();
            int pur = buf.readVarInt();
            UUID brewer = buf.readBoolean() ? buf.readUUID() : null;
            String bName = buf.readBoolean() ? buf.readUtf(MAX_NAME) : null;
            String rName = buf.readBoolean() ? buf.readUtf(MAX_NAME) : null;
            String lbl = buf.readBoolean() ? buf.readUtf(MAX_LABEL) : null;
            String note = buf.readBoolean() ? buf.readUtf(MAX_NOTE) : null;
            return new BrewingMetadata(schema, e, c, q, lin, pur, brewer, bName, rName, lbl, note);
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, BrewingMetadata m) {
            buf.writeVarInt(m.schema);
            buf.writeByte(m.extraction);
            buf.writeByte(m.control);
            buf.writeByte(m.quality);
            buf.writeLong(m.lineage);
            buf.writeVarInt(m.purifications);
            buf.writeBoolean(m.brewerId != null);
            if (m.brewerId != null) buf.writeUUID(m.brewerId);
            buf.writeBoolean(m.brewerName != null);
            if (m.brewerName != null) buf.writeUtf(m.brewerName, MAX_NAME);
            buf.writeBoolean(m.refinerName != null);
            if (m.refinerName != null) buf.writeUtf(m.refinerName, MAX_NAME);
            buf.writeBoolean(m.label != null);
            if (m.label != null) buf.writeUtf(m.label, MAX_LABEL);
            buf.writeBoolean(m.note != null);
            if (m.note != null) buf.writeUtf(m.note, MAX_NOTE);
        }
    };

    public BrewingMetadata(int extraction, int control, int quality, long lineage, int purifications,
                           @Nullable UUID brewerId, @Nullable String brewerName, @Nullable String refinerName,
                           @Nullable String label, @Nullable String note) {
        this(SCHEMA, extraction, control, quality, lineage, purifications, brewerId, brewerName, refinerName, label, note);
    }

    public BrewingMetadata {
        extraction = QualityMath.clampScore(extraction);
        control = QualityMath.clampScore(control);
        quality = QualityMath.clampScore(quality);
        purifications = Math.max(0, Math.min(16, purifications));
        brewerName = Text.limit(brewerName, MAX_NAME);
        refinerName = Text.limit(refinerName, MAX_NAME);
        label = Text.limit(label, MAX_LABEL);
        note = Text.limit(note, MAX_NOTE);
    }

    /** A freshly brewed batch. */
    public static BrewingMetadata brewed(int extraction, int control, int quality, long lineage, @Nullable UUID brewer, @Nullable String brewerName) {
        return new BrewingMetadata(SCHEMA, extraction, control, quality, lineage, 0, brewer, brewerName, null, null, null);
    }

    public Grade grade() {
        return Grade.of(quality);
    }

    public boolean purified() {
        return purifications > 0;
    }

    public BrewingMetadata withScores(int extraction, int control, int quality) {
        return new BrewingMetadata(SCHEMA, extraction, control, quality, lineage, purifications, brewerId, brewerName, refinerName, label, note);
    }

    public BrewingMetadata withPurification(int quality, @Nullable String refiner) {
        return new BrewingMetadata(SCHEMA, extraction, control, quality, lineage, purifications + 1, brewerId, brewerName, refiner, label, note);
    }

    public BrewingMetadata withLabel(@Nullable String label, @Nullable String note) {
        return new BrewingMetadata(SCHEMA, extraction, control, quality, lineage, purifications, brewerId, brewerName, refinerName, label, note);
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("schema", schema);
        tag.putByte("E", (byte) extraction);
        tag.putByte("C", (byte) control);
        tag.putByte("Q", (byte) quality);
        if (lineage != 0) tag.putLong("lineage", lineage);
        if (purifications > 0) tag.putByte("purified", (byte) purifications);
        if (brewerId != null) tag.putUUID("brewer", brewerId);
        if (brewerName != null) tag.putString("brewerName", brewerName);
        if (refinerName != null) tag.putString("refiner", refinerName);
        if (label != null) tag.putString("label", label);
        if (note != null) tag.putString("note", note);
        return tag;
    }

    /** Parses a compound written by this schema; anything else (missing, newer, malformed) is empty. */
    public static Optional<BrewingMetadata> fromTag(@Nullable CompoundTag tag) {
        if (tag == null || !tag.contains("schema", Tag.TAG_ANY_NUMERIC)) return Optional.empty();
        int schema = tag.getInt("schema");
        if (schema < 1 || schema > SCHEMA) return Optional.empty();
        if (!tag.contains("Q", Tag.TAG_ANY_NUMERIC)) return Optional.empty();
        UUID brewer = tag.hasUUID("brewer") ? tag.getUUID("brewer") : null;
        return Optional.of(new BrewingMetadata(schema, tag.getByte("E"), tag.getByte("C"), tag.getByte("Q"), tag.getLong("lineage"),
                tag.getByte("purified"), brewer, optString(tag, "brewerName"), optString(tag, "refiner"),
                optString(tag, "label"), optString(tag, "note")));
    }

    public static Optional<BrewingMetadata> read(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        BrewingMetadata meta = stack.get(ModDataComponents.BREWING_METADATA.get());
        if (meta != null) {
            return meta.schema() >= 1 && meta.schema() <= SCHEMA ? Optional.of(meta) : Optional.empty();
        }
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null) {
            CompoundTag raw = custom.copyTag();
            if (raw.contains(ROOT, Tag.TAG_COMPOUND)) {
                return fromTag(raw.getCompound(ROOT));
            }
        }
        return Optional.empty();
    }

    /** True when the stack carries metadata in a schema this version cannot read (preserved, never rewritten). */
    public static boolean hasUnreadableCompound(ItemStack stack) {
        if (stack.isEmpty()) return false;
        BrewingMetadata meta = stack.get(ModDataComponents.BREWING_METADATA.get());
        if (meta != null) return meta.schema() < 1 || meta.schema() > SCHEMA;
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom == null) return false;
        CompoundTag raw = custom.copyTag();
        return raw.contains(ROOT, Tag.TAG_COMPOUND) && fromTag(raw.getCompound(ROOT)).isEmpty();
    }

    /** Writes the metadata component onto the stack. */
    public static void write(ItemStack stack, BrewingMetadata metadata) {
        stack.set(ModDataComponents.BREWING_METADATA.get(), metadata);
    }

    /** Removes this mod's metadata component/compound so canonical comparison matches untouched vanilla stacks. */
    public static void strip(ItemStack stack) {
        if (stack.isEmpty()) return;
        stack.remove(ModDataComponents.BREWING_METADATA.get());
        CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        if (custom != null && custom.contains(ROOT)) {
            CompoundTag copy = custom.copyTag();
            copy.remove(ROOT);
            if (copy.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
            else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(copy));
        }
    }

    @Nullable
    private static String optString(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_STRING) ? tag.getString(key) : null;
    }

    /** Literal-text helpers shared by labels, notes and names. */
    public static final class Text {
        @Nullable
        public static String limit(@Nullable String value, int maxCodePoints) {
            if (value == null) return null;
            StringBuilder out = new StringBuilder();
            int count = 0;
            for (int i = 0; i < value.length() && count < maxCodePoints; ) {
                int cp = value.codePointAt(i);
                i += Character.charCount(cp);
                if (!allowed(cp)) continue;
                out.appendCodePoint(cp);
                count++;
            }
            String s = out.toString().strip();
            return s.isEmpty() ? null : s;
        }

        public static boolean valid(@Nullable String value, int maxCodePoints) {
            if (value == null || value.isEmpty()) return true;
            if (value.codePointCount(0, value.length()) > maxCodePoints) return false;
            return value.codePoints().allMatch(Text::allowed);
        }

        private static boolean allowed(int cp) {
            if (Character.isISOControl(cp)) return false;
            if (cp == '§') return false;
            int type = Character.getType(cp);
            return type != Character.FORMAT && type != Character.PRIVATE_USE && type != Character.SURROGATE
                    && type != Character.UNASSIGNED;
        }

        private Text() {}
    }
}
