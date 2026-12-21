package com.otectus.immersivebrewing.workshop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.otectus.immersivebrewing.ImmersiveBrewing;
import com.otectus.immersivebrewing.data.Json;
import com.otectus.immersivebrewing.minigame.Credit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * First-class server-data reaction family definition ({@code data/<ns>/immersive_brewing/reaction_families/<name>.json}).
 *
 * <p>Built-in families {@code immersive_brewing:<preset>} delegate directly to {@link ReactionFamily} when their tuning
 * blocks are absent so legacy v1/v2 batches retain identical curves. Custom families tune dose disturbance, agitation
 * response/paddle posture, heat trouble growth/decay, settling decay/timing, and readable fallback presentation cues
 * without requiring client resource packs. Every valid definition guarantees a strictly positive settling path at rest.
 */
public record ReactionFamilyDefinition(
        ResourceLocation id,
        ReactionFamily preset,
        ReactionFamily visualPreset,
        @Nullable Integer accentColor,
        @Nullable String displayName,
        @Nullable String cue,
        double idealLow,
        double idealHigh,
        boolean explicitTemperature,
        double doseKick,
        @Nullable Agitation agitation,
        @Nullable HeatResponse heatResponse,
        @Nullable Settling settling,
        boolean explicitRestSeconds,
        boolean builtInDefault) {

    public static final int SCHEMA = 1;
    public static final int MAX_NAME_LEN = 80;
    public static final int MAX_CUE_LEN = 180;

    private static final Set<String> KNOWN_TOP = Set.of(
            "schema_version", "conditions", "preset", "visual_preset", "accent", "display_name", "cue",
            "temperature", "dose_kick", "agitation", "heat_response", "settling");
    private static final Set<String> KNOWN_TEMP = Set.of("ideal");
    private static final Set<String> KNOWN_AGITATION = Set.of(
            "calm_ceiling", "overstir_gain", "minimum_circulation", "still_gain", "incorporation_rate", "posture", "posture_weight");
    private static final Set<String> KNOWN_HEAT = Set.of("onset", "growth", "decay");
    private static final Set<String> KNOWN_SETTLING = Set.of("rest_decay", "rest_seconds");

    public record Agitation(double calmCeiling, double overstirGain, double minimumCirculation, double stillGain,
                            double incorporationRate, int posture, double postureWeight) {
        public Agitation {
            calmCeiling = Credit.clamp(calmCeiling, 0.15, 0.85);
            overstirGain = Credit.clamp(overstirGain, 0.0, 2.0);
            minimumCirculation = Credit.clamp(minimumCirculation, 0.0, Math.min(0.45, calmCeiling - 0.08));
            stillGain = Credit.clamp(stillGain, 0.0, 0.40);
            incorporationRate = Credit.clamp(incorporationRate, 0.08, 1.5);
            posture = Math.max(-1, Math.min(1, posture));
            postureWeight = Credit.clamp(postureWeight, 0.0, 0.85);
        }
    }

    public record HeatResponse(double onset, double growth, double decay) {
        public HeatResponse {
            onset = Credit.clamp(onset, 0.55, 0.95);
            growth = Credit.clamp(growth, 0.05, 1.5);
            decay = Credit.clamp(decay, 0.15, 1.0);
        }
    }

    public record Settling(double restDecay, double restSeconds) {
        public Settling {
            restDecay = Credit.clamp(restDecay, 0.08, 1.0);
            restSeconds = Credit.clamp(restSeconds, 1.0, 10.0);
        }
    }

    public static final Map<ResourceLocation, ReactionFamilyDefinition> BUILT_INS = createBuiltIns();
    public static final ReactionFamilyDefinition GENERIC = BUILT_INS.get(ReactionFamily.GENERIC.id());

    private static Map<ResourceLocation, ReactionFamilyDefinition> createBuiltIns() {
        Map<ResourceLocation, ReactionFamilyDefinition> map = new LinkedHashMap<>();
        for (ReactionFamily f : ReactionFamily.values()) {
            map.put(f.id(), ofPreset(f));
        }
        return Collections.unmodifiableMap(map);
    }

    public static ReactionFamilyDefinition ofPreset(ReactionFamily family) {
        return new ReactionFamilyDefinition(
                family.id(), family, family, null, null, null,
                family.idealLow, family.idealHigh, false, family.kick,
                null, null, null, false, true);
    }

    public static Map<ResourceLocation, ReactionFamilyDefinition> builtIns() {
        return BUILT_INS;
    }

    @Nullable
    public static ReactionFamilyDefinition builtIn(ResourceLocation id) {
        return BUILT_INS.get(id);
    }

    /** True only when this definition keeps the exact legacy curves & text of one of the 9 built-in enum families. */
    public boolean isUnmodifiedBuiltIn() {
        if (builtInDefault) return true;
        ReactionFamilyDefinition base = BUILT_INS.get(id);
        return base != null
                && preset == base.preset
                && visualPreset == base.visualPreset
                && Objects.equals(accentColor, base.accentColor)
                && Objects.equals(displayName, base.displayName)
                && Objects.equals(cue, base.cue)
                && !explicitTemperature
                && Math.abs(idealLow - base.idealLow) < 1e-9
                && Math.abs(idealHigh - base.idealHigh) < 1e-9
                && Math.abs(doseKick - base.doseKick) < 1e-9
                && agitation == null
                && heatResponse == null
                && settling == null
                && !explicitRestSeconds;
    }

    public double defaultRestSeconds() {
        return settling != null ? settling.restSeconds() : preset.defaultRestSeconds();
    }

    public int posture() {
        return agitation != null ? agitation.posture() : preset.posture();
    }

    public double comfortableSpeed() {
        if (agitation == null) return preset.comfortableSpeed();
        double minTarget = Math.max(KettleProcess.CALM + 0.04, agitation.minimumCirculation() + 0.05);
        double maxTarget = Math.max(minTarget, agitation.calmCeiling() - 0.06);
        double mid = Credit.clamp((minTarget + maxTarget) * 0.5, 0.16, 0.55);
        return mid * KettleProcess.REF_SPEED_PX;
    }

    public double comfortableCirculation() {
        return comfortableSpeed() / KettleProcess.REF_SPEED_PX;
    }

    public String serializedOrId() {
        return isUnmodifiedBuiltIn() ? preset.serialized() : id.toString();
    }

    public String troubleKey() {
        return isUnmodifiedBuiltIn() ? preset.troubleKey() : WorkshopText.autoKey("cue.immersive_brewing.trouble", id);
    }

    public String titleKey() {
        if (displayName != null && WorkshopText.looksLikeTranslationKey(displayName)) return displayName;
        if (isUnmodifiedBuiltIn()) return "book.immersive_brewing.reaction." + preset.serialized() + ".name";
        return WorkshopText.autoKey("family", id);
    }

    public String titleFallback() {
        if (displayName != null && !WorkshopText.looksLikeTranslationKey(displayName)) return displayName;
        return WorkshopText.humanize(id.getPath());
    }

    public Component titleComponent() {
        return WorkshopText.translatable(titleKey(), titleFallback());
    }

    public String cueKey() {
        if (cue != null && WorkshopText.looksLikeTranslationKey(cue)) return cue;
        return troubleKey();
    }

    public String cueFallback() {
        if (cue != null && !WorkshopText.looksLikeTranslationKey(cue)) return cue;
        int p = posture();
        String base = switch (p) {
            case 1 -> "Sweep gently along the bottom to clear the cloud.";
            case -1 -> "Fold lightly across the surface without churning.";
            default -> "Stir smoothly and evenly, then let the surface settle.";
        };
        if (agitation != null && agitation.minimumCirculation() > 0.05 && agitation.calmCeiling() < 0.42) {
            return p > 0 ? "Keep slow, steady bottom sweeps moving without thrashing."
                    : p < 0 ? "Keep light surface strokes moving gently so it neither settles nor froths."
                    : "Keep gentle, steady motion without fast thrashing.";
        }
        return base;
    }

    public Component cueComponent() {
        return WorkshopText.translatable(cueKey(), cueFallback());
    }

    public double restDecay() {
        return settling != null ? settling.restDecay() : 0.30;
    }

    public double mixRate(double v, double t, double u, double broad, double mix, boolean reacting) {
        return mixRate(v, t, u, broad, mix, reacting, 0.5, false, KettleProcess.CALM);
    }

    public double mixRate(double v, double t, double u, double broad, double mix, boolean reacting, double depth) {
        return mixRate(v, t, u, broad, mix, reacting, depth, true, KettleProcess.CALM);
    }

    public double mixRate(double v, double t, double u, double broad, double mix, boolean reacting, double depth, double calmLimit) {
        return mixRate(v, t, u, broad, mix, reacting, depth, true, calmLimit);
    }

    private double mixRate(double v, double t, double u, double broad, double mix, boolean reacting,
                           double depth, boolean version2, double calmLimit) {
        if (!reacting && v <= calmLimit && (agitation != null || settling != null)) {
            // Guaranteed positive settling path at rest, honoring custom rest_decay even without an agitation block.
            return -restDecay() * mix;
        }
        if (agitation == null) {
            return version2
                    ? preset.mixRate(v, t, u, broad, mix, reacting, depth)
                    : preset.mixRate(v, t, u, broad, mix, reacting);
        }
        return customMixRate(v, broad, mix, reacting, depth, version2, calmLimit);
    }

    private double customMixRate(double v, double broad, double mix, boolean reacting, double depth, boolean version2, double calmLimit) {
        double d = Credit.clamp01(depth);
        double align;
        if (!version2 || agitation.posture() == 0) {
            align = 0.5;
        } else if (agitation.posture() > 0) {
            align = d;
        } else {
            align = 1.0 - d;
        }

        if (!reacting && v <= calmLimit) {
            // Guaranteed positive settling path at rest so no batch can ever deadlock.
            return -restDecay() * mix;
        }

        double pw = agitation.postureWeight();
        double effCeiling = Math.max(0.12, agitation.calmCeiling() - 0.16 * pw * (1.0 - align));
        double build = 0.0;
        if (v > effCeiling) {
            build += agitation.overstirGain() * (v - effCeiling) * (1.0 + 0.40 * pw * (1.0 - align));
        }
        if (reacting && agitation.minimumCirculation() > 0.0 && v < agitation.minimumCirculation()) {
            build += agitation.stillGain() * (agitation.minimumCirculation() - v) / Math.max(0.05, agitation.minimumCirculation());
        }

        double clear = 0.0;
        if (v > KettleProcess.CALM) {
            double speedBand = 0.35 + 0.65 * Math.min(v, effCeiling);
            double postureScale = (1.0 - 0.72 * pw) + 1.44 * pw * align;
            clear = agitation.incorporationRate() * speedBand * postureScale * (0.75 + 0.25 * broad) * mix;
            if (v > effCeiling) clear *= 0.25;
        }
        if (!reacting && v > KettleProcess.CALM && v <= effCeiling) {
            clear = Math.max(clear, 0.35 * agitation.incorporationRate() * mix);
        }
        return build - clear;
    }

    public double heatRate(double t, double heat) {
        if (heatResponse == null) {
            return preset.heatRate(t, heat);
        }
        return t > heatResponse.onset()
                ? heatResponse.growth() * (t - heatResponse.onset())
                : -heatResponse.decay() * heat;
    }

    // ---- parsing ----

    public static ReactionFamilyDefinition parse(ResourceLocation id, JsonObject json, List<String> warnings) {
        int schema = Json.integer(json, "schema_version", SCHEMA, 1, 1000);
        if (schema > SCHEMA) {
            throw new JsonParseException("schema_version: " + schema + " is newer than this version understands (" + SCHEMA + ")");
        }
        String presetName = Json.optString(json, "preset", "generic");
        ReactionFamily preset = ReactionFamily.parse(presetName);
        if (preset == null) {
            throw new JsonParseException("preset: '" + presetName + "' is not one of the 9 built-in reaction presets");
        }
        String visualName = Json.optString(json, "visual_preset", preset.serialized());
        ReactionFamily visualPreset = ReactionFamily.parse(visualName);
        if (visualPreset == null) {
            throw new JsonParseException("visual_preset: '" + visualName + "' is not one of the 9 built-in visual presets");
        }
        Integer accent = json.has("accent") ? parseColor(Json.string(json, "accent"), "accent") : null;
        String displayName = json.has("display_name") ? boundedText(Json.string(json, "display_name"), MAX_NAME_LEN, "display_name") : null;
        String cue = json.has("cue") ? boundedText(Json.string(json, "cue"), MAX_CUE_LEN, "cue") : null;

        double idealLow = preset.idealLow;
        double idealHigh = preset.idealHigh;
        boolean explicitTemp = false;
        if (json.has("temperature")) {
            JsonObject temp = Json.object(json, "temperature");
            if (temp.has("ideal")) {
                double[] ideal = Json.range(temp, "ideal", 0.20, 0.95);
                if (ideal[1] - ideal[0] < 0.06) {
                    throw new JsonParseException("temperature.ideal: narrower than 0.06 is not readable");
                }
                idealLow = ideal[0];
                idealHigh = ideal[1];
                explicitTemp = true;
            }
            for (String f : Json.unknown(temp, KNOWN_TEMP)) warnings.add("temperature." + f + ": unknown field ignored");
        }

        double doseKick = Json.number(json, "dose_kick", preset.kick, 0.0, 0.85);

        Agitation agitation = null;
        if (json.has("agitation")) {
            JsonObject ag = Json.object(json, "agitation");
            double calmCeiling = Json.number(ag, "calm_ceiling", 0.50, 0.15, 0.85);
            double overstirGain = Json.number(ag, "overstir_gain", 0.85, 0.0, 2.0);
            double minCirc = Json.number(ag, "minimum_circulation", 0.0, 0.0, 0.45);
            if (minCirc > calmCeiling - 0.08) {
                throw new JsonParseException("agitation.minimum_circulation: must be at least 0.08 below agitation.calm_ceiling (" + calmCeiling + ")");
            }
            double stillGain = Json.number(ag, "still_gain", minCirc > 0.0 ? 0.14 : 0.0, 0.0, 0.40);
            double incorporationRate = Json.number(ag, "incorporation_rate", 0.55, 0.08, 1.5);
            int posture = preset.posture();
            if (ag.has("posture")) {
                String postureName = Json.string(ag, "posture");
                posture = switch (postureName) {
                    case "either" -> 0;
                    case "bottom" -> 1;
                    case "surface" -> -1;
                    default -> throw new JsonParseException("agitation.posture: '" + postureName + "' is not one of either, bottom, surface");
                };
            }
            double postureWeight = Json.number(ag, "posture_weight", posture != 0 ? 0.65 : 0.0, 0.0, 0.85);
            for (String f : Json.unknown(ag, KNOWN_AGITATION)) warnings.add("agitation." + f + ": unknown field ignored");
            agitation = new Agitation(calmCeiling, overstirGain, minCirc, stillGain, incorporationRate, posture, postureWeight);
        }

        HeatResponse heatResponse = null;
        if (json.has("heat_response")) {
            JsonObject hr = Json.object(json, "heat_response");
            double onset = Json.number(hr, "onset", preset.defaultHeatOnset(), 0.55, 0.95);
            double growth = Json.number(hr, "growth", preset.defaultHeatGrowth(), 0.05, 1.5);
            double decay = Json.number(hr, "decay", preset.defaultHeatDecay(), 0.15, 1.0);
            for (String f : Json.unknown(hr, KNOWN_HEAT)) warnings.add("heat_response." + f + ": unknown field ignored");
            heatResponse = new HeatResponse(onset, growth, decay);
        }

        Settling settling = null;
        boolean explicitRest = false;
        if (json.has("settling")) {
            JsonObject st = Json.object(json, "settling");
            double restDecay = Json.number(st, "rest_decay", 0.30, 0.08, 1.0);
            explicitRest = st.has("rest_seconds");
            double restSeconds = Json.number(st, "rest_seconds", preset.defaultRestSeconds(), 1.0, 10.0);
            for (String f : Json.unknown(st, KNOWN_SETTLING)) warnings.add("settling." + f + ": unknown field ignored");
            settling = new Settling(restDecay, restSeconds);
        }

        for (String f : Json.unknown(json, KNOWN_TOP)) warnings.add(f + ": unknown field ignored");
        boolean isBuiltInDefault = id.equals(preset.id())
                && visualPreset == preset
                && accent == null
                && displayName == null
                && cue == null
                && !explicitTemp
                && Math.abs(doseKick - preset.kick) < 1e-9
                && agitation == null
                && heatResponse == null
                && settling == null;
        return new ReactionFamilyDefinition(id, preset, visualPreset, accent, displayName, cue,
                idealLow, idealHigh, explicitTemp, doseKick, agitation, heatResponse, settling, explicitRest, isBuiltInDefault);
    }

    private static int parseColor(String value, String field) {
        String v = value.startsWith("#") ? value.substring(1) : value;
        try {
            if (v.length() != 6) throw new NumberFormatException();
            return Integer.parseInt(v, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            throw new JsonParseException(field + ": '" + value + "' is not a #RRGGBB colour");
        }
    }

    private static String boundedText(String raw, int max, String field) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) throw new JsonParseException(field + ": must not be empty");
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    // ---- network serialization ----

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeEnum(preset);
        buf.writeEnum(visualPreset);
        buf.writeBoolean(accentColor != null);
        if (accentColor != null) buf.writeInt(accentColor);
        buf.writeBoolean(displayName != null);
        if (displayName != null) buf.writeUtf(displayName, MAX_NAME_LEN);
        buf.writeBoolean(cue != null);
        if (cue != null) buf.writeUtf(cue, MAX_CUE_LEN);
        buf.writeDouble(idealLow);
        buf.writeDouble(idealHigh);
        buf.writeBoolean(explicitTemperature);
        buf.writeDouble(doseKick);
        buf.writeBoolean(agitation != null);
        if (agitation != null) {
            buf.writeDouble(agitation.calmCeiling());
            buf.writeDouble(agitation.overstirGain());
            buf.writeDouble(agitation.minimumCirculation());
            buf.writeDouble(agitation.stillGain());
            buf.writeDouble(agitation.incorporationRate());
            buf.writeByte(agitation.posture());
            buf.writeDouble(agitation.postureWeight());
        }
        buf.writeBoolean(heatResponse != null);
        if (heatResponse != null) {
            buf.writeDouble(heatResponse.onset());
            buf.writeDouble(heatResponse.growth());
            buf.writeDouble(heatResponse.decay());
        }
        buf.writeBoolean(settling != null);
        if (settling != null) {
            buf.writeDouble(settling.restDecay());
            buf.writeDouble(settling.restSeconds());
        }
        buf.writeBoolean(explicitRestSeconds);
        buf.writeBoolean(builtInDefault);
    }

    public static ReactionFamilyDefinition read(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        ReactionFamily preset = buf.readEnum(ReactionFamily.class);
        ReactionFamily visualPreset = buf.readEnum(ReactionFamily.class);
        Integer accent = buf.readBoolean() ? (buf.readInt() & 0xFFFFFF) : null;
        String displayName = buf.readBoolean() ? validateOptionalText(buf.readUtf(MAX_NAME_LEN), MAX_NAME_LEN, id + ": display_name") : null;
        String cue = buf.readBoolean() ? validateOptionalText(buf.readUtf(MAX_CUE_LEN), MAX_CUE_LEN, id + ": cue") : null;
        double idealLow = Json.check(buf.readDouble(), id + ": temperature.ideal[0]", 0.20, 0.95);
        double idealHigh = Json.check(buf.readDouble(), id + ": temperature.ideal[1]", idealLow, 0.95);
        if (idealHigh - idealLow < 0.06 - 1e-9) {
            throw new IllegalArgumentException(id + ": temperature.ideal narrower than 0.06");
        }
        boolean explicitTemp = buf.readBoolean();
        double doseKick = Json.check(buf.readDouble(), id + ": dose_kick", 0.0, 0.85);
        Agitation agitation = null;
        if (buf.readBoolean()) {
            double calmCeiling = Json.check(buf.readDouble(), id + ": agitation.calm_ceiling", 0.15, 0.85);
            double overstirGain = Json.check(buf.readDouble(), id + ": agitation.overstir_gain", 0.0, 2.0);
            double minCirc = Json.check(buf.readDouble(), id + ": agitation.minimum_circulation", 0.0, 0.45);
            if (minCirc > calmCeiling - 0.08 + 1e-9) {
                throw new IllegalArgumentException(id + ": agitation.minimum_circulation must be at least 0.08 below calm_ceiling");
            }
            double stillGain = Json.check(buf.readDouble(), id + ": agitation.still_gain", 0.0, 0.40);
            double incRate = Json.check(buf.readDouble(), id + ": agitation.incorporation_rate", 0.08, 1.5);
            int posture = buf.readByte();
            if (posture < -1 || posture > 1) {
                throw new IllegalArgumentException(id + ": agitation.posture out of range: " + posture);
            }
            double postureWeight = Json.check(buf.readDouble(), id + ": agitation.posture_weight", 0.0, 0.85);
            agitation = new Agitation(calmCeiling, overstirGain, minCirc, stillGain, incRate, posture, postureWeight);
        }
        HeatResponse heatResponse = null;
        if (buf.readBoolean()) {
            heatResponse = new HeatResponse(
                    Json.check(buf.readDouble(), id + ": heat_response.onset", 0.55, 0.95),
                    Json.check(buf.readDouble(), id + ": heat_response.growth", 0.05, 1.5),
                    Json.check(buf.readDouble(), id + ": heat_response.decay", 0.15, 1.0));
        }
        Settling settling = null;
        if (buf.readBoolean()) {
            settling = new Settling(
                    Json.check(buf.readDouble(), id + ": settling.rest_decay", 0.08, 1.0),
                    Json.check(buf.readDouble(), id + ": settling.rest_seconds", 1.0, 10.0));
        }
        boolean explicitRest = buf.readBoolean();
        boolean builtIn = buf.readBoolean();
        return new ReactionFamilyDefinition(id, preset, visualPreset, accent, displayName, cue,
                idealLow, idealHigh, explicitTemp, doseKick, agitation, heatResponse, settling, explicitRest, builtIn);
    }

    private static String validateOptionalText(String raw, int max, String field) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > max) {
            throw new IllegalArgumentException(field + ": must be 1.." + max + " non-blank characters");
        }
        return trimmed;
    }

    // ---- ledger / process snapshotting ----

    public CompoundTag saveSpec() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id.toString());
        t.putString("preset", preset.serialized());
        t.putString("visualPreset", visualPreset.serialized());
        if (accentColor != null) t.putInt("accent", accentColor);
        if (displayName != null) t.putString("displayName", displayName);
        if (cue != null) t.putString("cue", cue);
        t.putDouble("idealLow", idealLow);
        t.putDouble("idealHigh", idealHigh);
        t.putBoolean("explicitTemp", explicitTemperature);
        t.putDouble("doseKick", doseKick);
        if (agitation != null) {
            CompoundTag a = new CompoundTag();
            a.putDouble("calmCeiling", agitation.calmCeiling());
            a.putDouble("overstirGain", agitation.overstirGain());
            a.putDouble("minCirc", agitation.minimumCirculation());
            a.putDouble("stillGain", agitation.stillGain());
            a.putDouble("incRate", agitation.incorporationRate());
            a.putInt("posture", agitation.posture());
            a.putDouble("postureWeight", agitation.postureWeight());
            t.put("agitation", a);
        }
        if (heatResponse != null) {
            CompoundTag h = new CompoundTag();
            h.putDouble("onset", heatResponse.onset());
            h.putDouble("growth", heatResponse.growth());
            h.putDouble("decay", heatResponse.decay());
            t.put("heat", h);
        }
        if (settling != null) {
            CompoundTag s = new CompoundTag();
            s.putDouble("restDecay", settling.restDecay());
            s.putDouble("restSeconds", settling.restSeconds());
            t.put("settling", s);
        }
        t.putBoolean("explicitRest", explicitRestSeconds);
        return t;
    }

    public static ReactionFamilyDefinition loadSpec(CompoundTag t) {
        ResourceLocation id = ResourceLocation.tryParse(t.getString("id"));
        if (id == null) id = ReactionFamily.GENERIC.id();
        ReactionFamily preset = ReactionFamily.parse(t.getString("preset"));
        if (preset == null) preset = ReactionFamily.GENERIC;
        ReactionFamily visualPreset = ReactionFamily.parse(t.getString("visualPreset"));
        if (visualPreset == null) visualPreset = preset;
        Integer accent = t.contains("accent", Tag.TAG_ANY_NUMERIC) ? (t.getInt("accent") & 0xFFFFFF) : null;
        String displayName = t.contains("displayName", Tag.TAG_STRING) ? t.getString("displayName") : null;
        String cue = t.contains("cue", Tag.TAG_STRING) ? t.getString("cue") : null;
        double idealLow = Credit.clamp(finiteOr(t, "idealLow", preset.idealLow), 0.20, 0.90);
        double idealHigh = Credit.clamp(finiteOr(t, "idealHigh", preset.idealHigh), idealLow + 0.04, 0.95);
        boolean explicitTemp = t.getBoolean("explicitTemp");
        double doseKick = Credit.clamp(finiteOr(t, "doseKick", preset.kick), 0.0, 0.85);
        Agitation agitation = null;
        if (t.contains("agitation", Tag.TAG_COMPOUND)) {
            CompoundTag a = t.getCompound("agitation");
            agitation = new Agitation(
                    finiteOr(a, "calmCeiling", 0.50),
                    finiteOr(a, "overstirGain", 0.85),
                    finiteOr(a, "minCirc", 0.0),
                    finiteOr(a, "stillGain", 0.0),
                    finiteOr(a, "incRate", 0.55),
                    a.getInt("posture"),
                    finiteOr(a, "postureWeight", 0.0));
        }
        HeatResponse heat = null;
        if (t.contains("heat", Tag.TAG_COMPOUND)) {
            CompoundTag h = t.getCompound("heat");
            heat = new HeatResponse(
                    finiteOr(h, "onset", preset.defaultHeatOnset()),
                    finiteOr(h, "growth", preset.defaultHeatGrowth()),
                    finiteOr(h, "decay", preset.defaultHeatDecay()));
        }
        Settling settling = null;
        if (t.contains("settling", Tag.TAG_COMPOUND)) {
            CompoundTag s = t.getCompound("settling");
            settling = new Settling(
                    finiteOr(s, "restDecay", 0.30),
                    finiteOr(s, "restSeconds", preset.defaultRestSeconds()));
        }
        boolean explicitRest = t.getBoolean("explicitRest");
        return new ReactionFamilyDefinition(id, preset, visualPreset, accent, displayName, cue,
                idealLow, idealHigh, explicitTemp, doseKick, agitation, heat, settling, explicitRest, false);
    }

    /**
     * Validates a snapshotted {@code familySpec} tag strictly on required fields while tolerating historically optional
     * sub-blocks. Throws {@link IllegalArgumentException} on malformed specs so callers can distinguish invalid
     * snapshots from absent ones without silently substituting {@code generic}.
     */
    public static ReactionFamilyDefinition loadSpecValidated(CompoundTag t) {
        if (t == null || t.isEmpty()) {
            throw new IllegalArgumentException("familySpec: empty compound");
        }
        ResourceLocation id = ResourceLocation.tryParse(t.getString("id"));
        if (id == null) {
            throw new IllegalArgumentException("familySpec: invalid id '" + t.getString("id") + "'");
        }
        ReactionFamily preset = ReactionFamily.parse(t.getString("preset"));
        if (preset == null) {
            throw new IllegalArgumentException(id + ": unknown preset '" + t.getString("preset") + "'");
        }
        ReactionFamily visualPreset = t.contains("visualPreset", Tag.TAG_STRING)
                ? ReactionFamily.parse(t.getString("visualPreset")) : preset;
        if (visualPreset == null) {
            throw new IllegalArgumentException(id + ": unknown visualPreset '" + t.getString("visualPreset") + "'");
        }
        Integer accent = t.contains("accent", Tag.TAG_ANY_NUMERIC) ? (t.getInt("accent") & 0xFFFFFF) : null;
        String displayName = t.contains("displayName", Tag.TAG_STRING)
                ? validateOptionalText(t.getString("displayName"), MAX_NAME_LEN, id + ": displayName") : null;
        String cue = t.contains("cue", Tag.TAG_STRING)
                ? validateOptionalText(t.getString("cue"), MAX_CUE_LEN, id + ": cue") : null;
        double idealLow = strictNumber(t, "idealLow", preset.idealLow, 0.20, 0.95, id + ": idealLow");
        double idealHigh = strictNumber(t, "idealHigh", preset.idealHigh, idealLow + 0.04, 0.95, id + ": idealHigh");
        boolean explicitTemp = t.getBoolean("explicitTemp");
        double doseKick = strictNumber(t, "doseKick", preset.kick, 0.0, 0.85, id + ": doseKick");
        Agitation agitation = null;
        if (t.contains("agitation", Tag.TAG_COMPOUND)) {
            CompoundTag a = t.getCompound("agitation");
            double calmCeiling = strictNumber(a, "calmCeiling", 0.50, 0.15, 0.85, id + ": agitation.calmCeiling");
            double overstirGain = strictNumber(a, "overstirGain", 0.85, 0.0, 2.0, id + ": agitation.overstirGain");
            double minCirc = strictNumber(a, "minCirc", 0.0, 0.0, 0.45, id + ": agitation.minCirc");
            if (minCirc > calmCeiling - 0.08 + 1e-9) {
                throw new IllegalArgumentException(id + ": agitation.minCirc must be at least 0.08 below calmCeiling");
            }
            double stillGain = strictNumber(a, "stillGain", 0.0, 0.0, 0.40, id + ": agitation.stillGain");
            double incRate = strictNumber(a, "incRate", 0.55, 0.08, 1.5, id + ": agitation.incRate");
            int posture = a.getInt("posture");
            if (posture < -1 || posture > 1) {
                throw new IllegalArgumentException(id + ": agitation.posture out of range: " + posture);
            }
            double postureWeight = strictNumber(a, "postureWeight", 0.0, 0.0, 0.85, id + ": agitation.postureWeight");
            agitation = new Agitation(calmCeiling, overstirGain, minCirc, stillGain, incRate, posture, postureWeight);
        }
        HeatResponse heat = null;
        if (t.contains("heat", Tag.TAG_COMPOUND)) {
            CompoundTag h = t.getCompound("heat");
            heat = new HeatResponse(
                    strictNumber(h, "onset", preset.defaultHeatOnset(), 0.55, 0.95, id + ": heat.onset"),
                    strictNumber(h, "growth", preset.defaultHeatGrowth(), 0.05, 1.5, id + ": heat.growth"),
                    strictNumber(h, "decay", preset.defaultHeatDecay(), 0.15, 1.0, id + ": heat.decay"));
        }
        Settling settling = null;
        if (t.contains("settling", Tag.TAG_COMPOUND)) {
            CompoundTag s = t.getCompound("settling");
            settling = new Settling(
                    strictNumber(s, "restDecay", 0.30, 0.08, 1.0, id + ": settling.restDecay"),
                    strictNumber(s, "restSeconds", preset.defaultRestSeconds(), 1.0, 10.0, id + ": settling.restSeconds"));
        }
        boolean explicitRest = t.getBoolean("explicitRest");
        return new ReactionFamilyDefinition(id, preset, visualPreset, accent, displayName, cue,
                idealLow, idealHigh, explicitTemp, doseKick, agitation, heat, settling, explicitRest, false);
    }

    private static double strictNumber(CompoundTag t, String key, double fallback, double min, double max, String field) {
        if (!t.contains(key)) return fallback;
        if (!t.contains(key, Tag.TAG_ANY_NUMERIC)) {
            throw new IllegalArgumentException(field + ": expected numeric value");
        }
        double v = t.getDouble(key);
        if (!Double.isFinite(v) || v < min - 1e-9 || v > max + 1e-9) {
            throw new IllegalArgumentException(field + ": " + v + " outside [" + min + ", " + max + "]");
        }
        return Credit.clamp(v, min, max);
    }

    private static double finiteOr(CompoundTag t, String key, double fallback) {
        if (!t.contains(key, Tag.TAG_ANY_NUMERIC)) return fallback;
        double v = t.getDouble(key);
        return Double.isFinite(v) ? v : fallback;
    }
}
